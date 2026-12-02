/*
 * Copyright 2026 EPAM Systems.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.epam.digital.data.platform.search.indexer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.Conflicts;
import co.elastic.clients.elasticsearch._types.VersionType;
import co.elastic.clients.elasticsearch.core.DeleteRequest;
import co.elastic.clients.elasticsearch.core.DeleteResponse;
import co.elastic.clients.elasticsearch.core.IndexRequest;
import co.elastic.clients.elasticsearch.core.IndexResponse;
import co.elastic.clients.elasticsearch.core.UpdateByQueryRequest;
import co.elastic.clients.elasticsearch.core.UpdateByQueryResponse;
import com.epam.digital.data.platform.search.config.ElasticsearchProperties;
import com.epam.digital.data.platform.search.exception.ProxyException;
import com.epam.digital.data.platform.search.model.ContentEvent;
import com.epam.digital.data.platform.search.model.ContentDocument;
import com.epam.digital.data.platform.search.model.EventType;
import com.epam.digital.data.platform.search.model.TagEvent;
import com.epam.digital.data.platform.search.service.IndexerService;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class IndexerServiceTest {

  private static final String WRITE_INDEX = "content-write-idx";

  @Mock ElasticsearchClient elasticsearchClient;
  @Mock ElasticsearchProperties elasticsearchProperties;

  IndexerService service;

  @BeforeEach
  void setUp() {
    when(elasticsearchProperties.writeAlias()).thenReturn(WRITE_INDEX);
    service = new IndexerService(elasticsearchClient, elasticsearchProperties);
    ReflectionTestUtils.setField(service, "tagReindexRequestsPerSecond", 500f);
    ReflectionTestUtils.setField(service, "tagReindexScrollSize", 500L);
  }

  @Test
  void upsertSendsExternallyVersionedIndexRequestToWriteAlias() throws Exception {
    var captured = captureIndexRequests();
    ContentEvent event = upsert("nws-1-en", "news", "en", 1700_000_000_123L);

    service.upsert(event);

    assertThat(captured).hasSize(1);
    IndexRequest<ContentDocument> req = captured.getFirst();
    assertThat(req.index()).isEqualTo(WRITE_INDEX);
    assertThat(req.id()).isEqualTo("nws-1-en");
    assertThat(req.version()).isEqualTo(1700_000_000_123L);
    assertThat(req.versionType()).isEqualTo(VersionType.External);

    ContentDocument doc = req.document();
    assertThat(doc).isNotNull();
    assertThat(doc.getDocumentId()).isEqualTo("nws-1-en");
    assertThat(doc.getType()).isEqualTo("news");
    assertThat(doc.getLocale()).isEqualTo("en");
    assertThat(doc.getTitle()).isEqualTo("hello");
    assertThat(doc.getTags()).containsExactly("tag1", "tag2");
    assertThat(doc.getCategories()).containsExactly("Finance", "Social");
  }

  @Test
  void upsertSwallowsVersionConflictAsNoOp() throws Exception {
    doThrow(new RuntimeException("version_conflict_engine_exception: stale"))
        .when(elasticsearchClient).index(any(Function.class));

    service.upsert(upsert("nws-1-en", "news", "en", 1L));
    // No exception bubbles — stale replay is acked.
  }

  @Test
  void upsertSwallowsVersionConflictReportedAsIOException() throws Exception {
    // The real ES client raises org.elasticsearch.client.ResponseException
    // (an IOException) whose message carries the ES error body.
    doThrow(new IOException(
        "method [PUT], status line [HTTP/1.1 409 Conflict] "
            + "{\"error\":{\"type\":\"version_conflict_engine_exception\"}}"))
        .when(elasticsearchClient).index(any(Function.class));

    service.upsert(upsert("nws-1-en", "news", "en", 1L));
    // No exception bubbles — stale replay is acked.
  }

  @Test
  void upsertWrapsIOExceptionInProxyException() throws Exception {
    when(elasticsearchClient.index(any(Function.class)))
        .thenThrow(new IOException("ES unreachable"));

    assertThatThrownBy(() -> service.upsert(upsert("nws-1-en", "news", "en", 1L)))
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("nws-1-en");
  }

  @Test
  void upsertWrapsNonConflictRuntimeExceptionInProxyException() throws Exception {
    when(elasticsearchClient.index(any(Function.class)))
        .thenThrow(new RuntimeException("mapping_parser_exception: bad field"));

    assertThatThrownBy(() -> service.upsert(upsert("nws-1-en", "news", "en", 1L)))
        .isInstanceOf(ProxyException.class);
  }

  @Test
  void deleteIssuesDeleteByIdAgainstWriteAlias() throws Exception {
    var captured = captureDeleteRequests();
    ContentEvent event = delete("svc-9-az");

    service.delete(event);

    assertThat(captured).hasSize(1);
    DeleteRequest req = captured.get(0);
    assertThat(req.index()).isEqualTo(WRITE_INDEX);
    assertThat(req.id()).isEqualTo("svc-9-az");
  }

  @Test
  void deleteWrapsIOExceptionInProxyException() throws Exception {
    when(elasticsearchClient.delete(any(Function.class)))
        .thenThrow(new IOException("ES unreachable"));

    assertThatThrownBy(() -> service.delete(delete("svc-9-az")))
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("svc-9-az");
  }

  @Test
  void deleteWrapsRuntimeExceptionInProxyException() throws Exception {
    when(elasticsearchClient.delete(any(Function.class)))
        .thenThrow(new RuntimeException("index_not_found_exception"));

    assertThatThrownBy(() -> service.delete(delete("svc-9-az")))
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("svc-9-az");
  }

  @Test
  void upsertWithoutPayloadStillIndexesIdentityFields() throws Exception {
    var captured = captureIndexRequests();
    ContentEvent event = upsert("gd-2-en", "guide", "en", 5L);
    event.setPayload(null);

    service.upsert(event);

    ContentDocument doc = captured.get(0).document();
    assertThat(doc.getDocumentId()).isEqualTo("gd-2-en");
    assertThat(doc.getType()).isEqualTo("guide");
    assertThat(doc.getLocale()).isEqualTo("en");
    assertThat(doc.getTitle()).isNull();
    assertThat(doc.getTags()).isNull();
    assertThat(doc.getCategories()).isNull();
    assertThat(doc.getContent()).isNull();
  }

  @Test
  void deleteDoesNotCallIndex() throws Exception {
    captureDeleteRequests();

    service.delete(delete("nws-1-en"));

    verify(elasticsearchClient, never()).index(any(Function.class));
  }

  @Test
  void tagUpsertDispatchesThrottledAsyncUpdateByQuery() throws Exception {
    var captured = captureUpdateByQueryRequests();
    TagEvent event = tagEvent(EventType.UPSERT, "tag-1", "en", List.of("syn1", "syn2"));

    service.applyTagUpsert(event);

    assertThat(captured).hasSize(1);
    UpdateByQueryRequest req = captured.getFirst();
    assertThat(req.index()).containsExactly(WRITE_INDEX);
    assertThat(req.conflicts()).isEqualTo(Conflicts.Proceed);
    assertThat(req.waitForCompletion()).isFalse();
    assertThat(req.requestsPerSecond()).isEqualTo(500f);
    assertThat(req.scrollSize()).isEqualTo(500L);
    assertThat(req.script().params()).containsKeys("tagId", "synonyms");
  }

  @Test
  void tagDeleteDispatchesUpdateByQueryWithTagIdOnly() throws Exception {
    var captured = captureUpdateByQueryRequests();
    TagEvent event = tagEvent(EventType.DELETE, "tag-1", null, null);

    service.applyTagDelete(event);

    assertThat(captured).hasSize(1);
    UpdateByQueryRequest req = captured.getFirst();
    assertThat(req.script().params()).containsOnlyKeys("tagId");
  }

  @Test
  void tagUpsertWithNullSynonymsIsSentAsEmptyList() throws Exception {
    var captured = captureUpdateByQueryRequests();

    service.applyTagUpsert(tagEvent(EventType.UPSERT, "tag-1", "en", null));

    assertThat(captured.getFirst().script().params()).containsKeys("synonyms");
  }

  @Test
  void tagUpsertWrapsIOExceptionInProxyException() throws Exception {
    when(elasticsearchClient.updateByQuery(any(Function.class)))
        .thenThrow(new IOException("ES unreachable"));

    assertThatThrownBy(() -> service.applyTagUpsert(tagEvent(EventType.UPSERT, "tag-1", "en", List.of())))
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("tag-1");
  }

  // ---- helpers ----------------------------------------------------------

  @SuppressWarnings("unchecked")
  private List<IndexRequest<ContentDocument>> captureIndexRequests() throws IOException {
    List<IndexRequest<ContentDocument>> captured = new ArrayList<>();
    doAnswer(invocation -> {
      Function<IndexRequest.Builder<ContentDocument>, co.elastic.clients.util.ObjectBuilder<IndexRequest<ContentDocument>>> fn =
          invocation.getArgument(0);
      IndexRequest<ContentDocument> req =
          fn.apply(new IndexRequest.Builder<ContentDocument>()).build();
      captured.add(req);
      return mock(IndexResponse.class);
    }).when(elasticsearchClient).index(any(Function.class));
    return captured;
  }

  @SuppressWarnings("unchecked")
  private List<DeleteRequest> captureDeleteRequests() throws IOException {
    List<DeleteRequest> captured = new ArrayList<>();
    doAnswer(invocation -> {
      Function<DeleteRequest.Builder, co.elastic.clients.util.ObjectBuilder<DeleteRequest>> fn =
          invocation.getArgument(0);
      DeleteRequest req = fn.apply(new DeleteRequest.Builder()).build();
      captured.add(req);
      return mock(DeleteResponse.class);
    }).when(elasticsearchClient).delete(any(Function.class));
    return captured;
  }

  @SuppressWarnings("unchecked")
  private List<UpdateByQueryRequest> captureUpdateByQueryRequests() throws IOException {
    List<UpdateByQueryRequest> captured = new ArrayList<>();
    doAnswer(invocation -> {
      Function<UpdateByQueryRequest.Builder, co.elastic.clients.util.ObjectBuilder<UpdateByQueryRequest>> fn =
          invocation.getArgument(0);
      UpdateByQueryRequest req = fn.apply(new UpdateByQueryRequest.Builder()).build();
      captured.add(req);
      return mock(UpdateByQueryResponse.class);
    }).when(elasticsearchClient).updateByQuery(any(Function.class));
    return captured;
  }

  private static ContentEvent upsert(String documentId, String type, String locale, long version) {
    ContentEvent.Payload payload = new ContentEvent.Payload(
        "hello", "summary", "body", List.of("tag1", "tag2"),
        List.of(new ContentEvent.TagRef("tagA", List.of("tag1", "tag2"))),
        List.of("Finance", "Social"),
        "2026-01-01T00:00:00Z", "2026-05-13T00:00:00Z", "2026-05-13T00:00:00Z");
    return new ContentEvent(
        "evt-" + documentId,
        EventType.UPSERT,
        Instant.ofEpochMilli(version),
        version,
        1,
        type,
        documentId,
        locale,
        payload);
  }

  private static ContentEvent delete(String documentId) {
    return new ContentEvent(
        "evt-del-" + documentId,
        EventType.DELETE,
        Instant.now(),
        System.currentTimeMillis(),
        1,
        "service",
        documentId,
        "en",
        null);
  }

  private static TagEvent tagEvent(EventType eventType, String tagId, String locale, List<String> synonyms) {
    return new TagEvent(
        "evt-tag-" + tagId,
        eventType,
        Instant.now(),
        System.currentTimeMillis(),
        1,
        tagId,
        locale,
        synonyms);
  }
}
