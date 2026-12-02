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

package com.epam.digital.data.platform.search.indexer.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.epam.digital.data.platform.search.controller.SearchIndexerController;
import com.epam.digital.data.platform.search.service.ReindexService;
import com.epam.digital.data.platform.search.model.ReindexSummary;
import com.epam.digital.data.platform.search.exception.ProxyException;
import com.epam.digital.data.platform.search.model.ContentEvent;
import com.epam.digital.data.platform.search.model.EventType;
import com.epam.digital.data.platform.search.model.TagEvent;
import com.epam.digital.data.platform.search.service.IndexerService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class SearchIndexerControllerTest {

  @Mock
  IndexerService indexerService;
  @Mock
  ReindexService reindexService;
  @InjectMocks
  SearchIndexerController controller;

  @BeforeEach
  void setUp() {
    controller = new SearchIndexerController(indexerService, reindexService);
  }

  @Test
  void upsertEventDispatchesToIndexerServiceUpsert() {
    ContentEvent event = upsert("nws-1-en", "news", 1L);

    var response = controller.onStrapiEvent(event);

    assert response.getStatusCode().value() == 202;
    verify(indexerService).upsert(event);
    verify(indexerService, never()).delete(event);
  }

  @Test
  void deleteEventDispatchesToIndexerServiceDelete() {
    ContentEvent event = delete("svc-9-az", "service");

    controller.onStrapiEvent(event);

    verify(indexerService).delete(event);
    verify(indexerService, never()).upsert(event);
  }

  @Test
  void unknownSchemaVersionIsRejected() {
    ContentEvent event = upsert("nws-1-en", "news", 1L);
    event.setSchemaVersion(99);

    assertThatThrownBy(() -> controller.onStrapiEvent(event))
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("schemaVersion");
    verify(indexerService, never()).upsert(event);
  }

  @Test
  void unknownContentTypeIsRejected() {
    ContentEvent event = upsert("xxx-1-en", "category", 1L);

    assertThatThrownBy(() -> controller.onStrapiEvent(event))
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("type");
    verify(indexerService, never()).upsert(event);
  }

  @Test
  void missingEventTypeIsRejected() {
    ContentEvent event = upsert("nws-1-en", "news", 1L);
    event.setEventType(null);

    assertThatThrownBy(() -> controller.onStrapiEvent(event))
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("eventType");
  }

  @Test
  void blankDocumentIdIsRejected() {
    ContentEvent event = upsert("", "news", 1L);

    assertThatThrownBy(() -> controller.onStrapiEvent(event))
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("documentId");
  }

  @Test
  void upsertWithoutPayloadIsRejected() {
    ContentEvent event = upsert("nws-1-en", "news", 1L);
    event.setPayload(null);

    assertThatThrownBy(() -> controller.onStrapiEvent(event))
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("payload");
  }

  @Test
  void deleteWithoutPayloadIsAllowed() {
    ContentEvent event = delete("svc-9-az", "service");

    controller.onStrapiEvent(event);

    verify(indexerService).delete(event);
  }

  @Test
  void tagUpsertEventDispatchesToApplyTagUpsert() {
    TagEvent event = tagEvent(EventType.UPSERT, "tag-1");

    var response = controller.onStrapiTagEvent(event);

    assert response.getStatusCode().value() == 202;
    verify(indexerService).applyTagUpsert(event);
    verify(indexerService, never()).applyTagDelete(event);
  }

  @Test
  void tagDeleteEventDispatchesToApplyTagDelete() {
    TagEvent event = tagEvent(EventType.DELETE, "tag-1");

    controller.onStrapiTagEvent(event);

    verify(indexerService).applyTagDelete(event);
    verify(indexerService, never()).applyTagUpsert(event);
  }

  @Test
  void tagEventWithBlankTagIdIsRejected() {
    TagEvent event = tagEvent(EventType.UPSERT, " ");

    assertThatThrownBy(() -> controller.onStrapiTagEvent(event))
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("tagId");
    verify(indexerService, never()).applyTagUpsert(event);
  }

  @Test
  void tagEventWithUnknownSchemaVersionIsRejected() {
    TagEvent event = tagEvent(EventType.UPSERT, "tag-1");
    event.setSchemaVersion(99);

    assertThatThrownBy(() -> controller.onStrapiTagEvent(event))
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("schemaVersion");
    verify(indexerService, never()).applyTagUpsert(event);
  }

  @Test
  void tagEventWithoutEventTypeIsRejected() {
    TagEvent event = tagEvent(EventType.UPSERT, "tag-1");
    event.setEventType(null);

    assertThatThrownBy(() -> controller.onStrapiTagEvent(event))
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("eventType");
  }

  private static ContentEvent upsert(String documentId, String type, long version) {
    ContentEvent.Payload payload = new ContentEvent.Payload(
        "t", "s", "c", List.of("tag1"), List.of(), List.of("Finance"), "2026-01-01T00:00:00Z",
        "2026-05-13T00:00:00Z", "2026-05-13T00:00:00Z");
    return new ContentEvent(
        "evt-" + documentId,
        EventType.UPSERT,
        Instant.ofEpochMilli(version),
        version,
        1,
        type,
        documentId,
        "en",
        payload);
  }

  private static ContentEvent delete(String documentId, String type) {
    return new ContentEvent(
        "evt-del-" + documentId,
        EventType.DELETE,
        Instant.now(),
        System.currentTimeMillis(),
        1,
        type,
        documentId,
        "az",
        null);
  }

  private static TagEvent tagEvent(EventType eventType, String tagId) {
    return new TagEvent(
        "evt-tag-" + tagId,
        eventType,
        Instant.now(),
        System.currentTimeMillis(),
        1,
        tagId,
        "en",
        List.of("syn1", "syn2"));
  }

  @Test
  void reindexAll_shouldReturn200WithSummary() {
    ReindexSummary summary = new ReindexSummary(
        "content-v3",
        "content-v4",
        Map.of(
            "service", Map.of("en", 100L, "az", 50L),
            "guide", Map.of("en", 75L, "az", 25L),
            "news", Map.of("en", 200L, "az", 100L)
        ),
        5,
        1000
    );
    when(reindexService.reindexAll()).thenReturn(summary);

    var response = controller.reindexAll();

    assertThat(response.getStatusCode().value()).isEqualTo(200);
    assertThat(response.getBody()).isEqualTo(summary);
    verify(reindexService).reindexAll();
  }

  @Test
  void reindexAll_shouldPropagateProxyException_whenServiceFails() {
    when(reindexService.reindexAll()).thenThrow(
        new ProxyException("Reindex failed"));

    assertThatThrownBy(() -> controller.reindexAll())
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("Reindex failed");
  }
}
