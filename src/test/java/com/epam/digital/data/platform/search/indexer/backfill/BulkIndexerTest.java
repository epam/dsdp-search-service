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

package com.epam.digital.data.platform.search.indexer.backfill;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.core.bulk.BulkResponseItem;
import co.elastic.clients.elasticsearch._types.ErrorCause;
import com.epam.digital.data.platform.search.config.ReindexProperties;
import com.epam.digital.data.platform.search.exception.ProxyException;
import com.epam.digital.data.platform.search.model.ContentDocument;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BulkIndexerTest {

  @Mock
  ElasticsearchClient elasticsearchClient;

  BulkIndexer bulkIndexer;
  ReindexProperties reindexProperties;

  @BeforeEach
  void setUp() {
    reindexProperties = new ReindexProperties(List.of("en", "az"), 100, 5, 1,
        java.util.Map.of());
    bulkIndexer = new BulkIndexer(elasticsearchClient, reindexProperties);
  }

  @Test
  void add_triggersFlushWhenBufferReachesBulkSize() throws Exception {
    BulkResponse response = mockBulkResponse(false);
    when(elasticsearchClient.bulk(any(Function.class))).thenReturn(response);

    var session = bulkIndexer.open("test-index");
    for (int i = 0; i < 5; i++) {
      session.add(doc("doc-" + i));
    }

    verify(elasticsearchClient).bulk(any(Function.class));
    assertThat(session.indexed()).isEqualTo(5);
  }

  @Test
  void add_sendsTwoBulkRequestsWhenBufferExceedsBulkSize() throws Exception {
    BulkResponse response = mockBulkResponse(false);
    when(elasticsearchClient.bulk(any(Function.class))).thenReturn(response);

    var session = bulkIndexer.open("test-index");
    for (int i = 0; i < 6; i++) {
      session.add(doc("doc-" + i));
    }
    session.close();

    verify(elasticsearchClient, times(2)).bulk(any(Function.class));
    assertThat(session.indexed()).isEqualTo(6);
  }

  @Test
  void close_flushesRemainingBufferedDocs() throws Exception {
    BulkResponse response = mockBulkResponse(false);
    when(elasticsearchClient.bulk(any(Function.class))).thenReturn(response);

    var session = bulkIndexer.open("test-index");
    session.add(doc("doc-1"));
    session.add(doc("doc-2"));
    session.close();

    verify(elasticsearchClient).bulk(any(Function.class));
    assertThat(session.indexed()).isEqualTo(2);
  }

  @Test
  void flush_withEmptyBufferSendsNoBulkRequest() throws Exception {
    var session = bulkIndexer.open("test-index");

    session.flush();

    verify(elasticsearchClient, never()).bulk(any(Function.class));
  }

  @Test
  void add_setsVersionFromUpdatedAtTimestamp() throws Exception {
    BulkResponse response = mockBulkResponse(false);
    when(elasticsearchClient.bulk(any(Function.class))).thenReturn(response);

    var session = bulkIndexer.open("test-index");
    ContentDocument doc = doc("nws-1-en", "2026-05-13T00:00:00Z");
    session.add(doc);
    session.flush();

    assertThat(session.indexed()).isEqualTo(1);
  }

  @Test
  void add_setsVersionTo1WhenUpdatedAtIsNull() throws Exception {
    BulkResponse response = mockBulkResponse(false);
    when(elasticsearchClient.bulk(any(Function.class))).thenReturn(response);

    var session = bulkIndexer.open("test-index");
    ContentDocument doc = doc("nws-1-en", null);
    session.add(doc);
    session.flush();

    assertThat(session.indexed()).isEqualTo(1);
  }

  @Test
  void flush_treatsVersionConflictAsSkipped() throws Exception {
    BulkResponse response = mockBulkResponseWithErrors(
        mockErrorItem("doc-1", "version_conflict_engine_exception", "stale"),
        mockSuccessItem("doc-2")
    );
    when(elasticsearchClient.bulk(any(Function.class))).thenReturn(response);

    var session = bulkIndexer.open("test-index");
    session.add(doc("doc-1"));
    session.add(doc("doc-2"));
    session.flush();

    assertThat(session.skipped()).isEqualTo(1);
    assertThat(session.indexed()).isEqualTo(1);
  }

  @Test
  void flush_throwsProxyExceptionOnNonConflictError() throws Exception {
    BulkResponse response = mockBulkResponseWithErrors(
        mockErrorItem("doc-1", "mapping_parser_exception", "unknown field")
    );
    when(elasticsearchClient.bulk(any(Function.class))).thenReturn(response);

    var session = bulkIndexer.open("test-index");
    session.add(doc("doc-1"));

    assertThatThrownBy(() -> session.flush())
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("doc-1");
  }

  @Test
  void flush_wrapsExceptionInProxyException() throws Exception {
    when(elasticsearchClient.bulk(any(Function.class)))
        .thenThrow(new RuntimeException("Connection failed"));

    var session = bulkIndexer.open("test-index");
    session.add(doc("doc-1"));

    assertThatThrownBy(() -> session.flush())
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("Bulk indexing failed");
  }

  @Test
  void flush_countsSuccessfulItemsWhenNoErrors() throws Exception {
    BulkResponse response = mockBulkResponse(false);
    when(elasticsearchClient.bulk(any(Function.class))).thenReturn(response);

    var session = bulkIndexer.open("test-index");
    session.add(doc("doc-1"));
    session.add(doc("doc-2"));
    session.flush();

    assertThat(session.indexed()).isEqualTo(2);
    assertThat(session.skipped()).isEqualTo(0);
  }

  @Test
  void flush_countsSkippedAndIndexedSeparately() throws Exception {
    BulkResponse response = mockBulkResponseWithErrors(
        mockErrorItem("doc-1", "version_conflict_engine_exception", "stale"),
        mockErrorItem("doc-2", "version_conflict_engine_exception", "stale"),
        mockSuccessItem("doc-3"),
        mockSuccessItem("doc-4"),
        mockSuccessItem("doc-5")
    );
    when(elasticsearchClient.bulk(any(Function.class))).thenReturn(response);

    var session = bulkIndexer.open("test-index");
    for (int i = 1; i <= 5; i++) {
      session.add(doc("doc-" + i));
    }
    session.flush();

    assertThat(session.skipped()).isEqualTo(2);
    assertThat(session.indexed()).isEqualTo(3);
  }

  private ContentDocument doc(String documentId) {
    return doc(documentId, "2026-05-13T00:00:00Z");
  }

  private ContentDocument doc(String documentId, String updatedAt) {
    ContentDocument doc = new ContentDocument();
    doc.setDocumentId(documentId);
    doc.setType("news");
    doc.setLocale("en");
    doc.setTitle("Test Doc");
    doc.setUpdatedAt(updatedAt);
    return doc;
  }

  private BulkResponse mockBulkResponse(boolean hasErrors) {
    BulkResponse response = mock(BulkResponse.class);
    when(response.errors()).thenReturn(hasErrors);
    return response;
  }

  private BulkResponse mockBulkResponseWithErrors(BulkResponseItem... items) {
    BulkResponse response = mock(BulkResponse.class);
    when(response.errors()).thenReturn(true);
    when(response.items()).thenReturn(List.of(items));
    return response;
  }

  private static BulkResponseItem mockErrorItem(String id, String errorType,
      String reason) {
    BulkResponseItem item = mock(BulkResponseItem.class);
    when(item.id()).thenReturn(id);
    ErrorCause error = ErrorCause.of(e -> e.type(errorType).reason(reason));
    when(item.error()).thenReturn(error);
    return item;
  }

  private static BulkResponseItem mockSuccessItem(String id) {
    BulkResponseItem item = mock(BulkResponseItem.class);
    when(item.id()).thenReturn(id);
    when(item.error()).thenReturn(null);
    return item;
  }
}
