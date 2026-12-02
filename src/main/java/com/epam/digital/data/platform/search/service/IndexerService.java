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

package com.epam.digital.data.platform.search.service;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.Conflicts;
import co.elastic.clients.elasticsearch._types.Script;
import co.elastic.clients.elasticsearch._types.VersionType;
import co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch._types.query_dsl.TermQuery;
import co.elastic.clients.elasticsearch.core.IndexResponse;
import co.elastic.clients.elasticsearch.core.UpdateByQueryResponse;
import co.elastic.clients.json.JsonData;
import com.epam.digital.data.platform.search.config.ElasticsearchProperties;
import com.epam.digital.data.platform.search.exception.ProxyException;
import com.epam.digital.data.platform.search.model.ContentEvent;
import com.epam.digital.data.platform.search.model.ContentDocument;
import com.epam.digital.data.platform.search.model.TagEvent;
import com.epam.digital.data.platform.search.util.EsTagsQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Applies content events to the Elasticsearch write alias.
 * <p>
 * Idempotency: UPSERT uses external versioning keyed on {@code occurredAtMillis}. A stale replay
 * (outbox arriving after a newer live event) gets rejected by ES with 409
 * version_conflict_engine_exception and is treated as a no-op success.
 * <p>
 * DELETE is unversioned by design — DELETE events from live operations are ordered per-partition
 * (Kafka guarantees ordering by key = documentId). The only realistic stale-DELETE path is outbox
 * replay after a recreate, which the next live UPSERT reconciles.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IndexerService {

  private static final String VERSION_CONFLICT = "version_conflict_engine_exception";

  private final ElasticsearchClient elasticsearchClient;
  private final ElasticsearchProperties elasticsearchProperties;

  @Value("${elasticsearch.tag-reindex.requests-per-second:500}")
  private float tagReindexRequestsPerSecond;

  @Value("${elasticsearch.tag-reindex.scroll-size:500}")
  private long tagReindexScrollSize;

  public void upsert(ContentEvent event) {
    ContentDocument doc = toDocument(event);
    try {
      IndexResponse response = elasticsearchClient.index(i -> i
          .index(elasticsearchProperties.writeAlias())
          .id(event.getDocumentId())
          .versionType(VersionType.External)
          .version(event.getOccurredAtMillis())
          .document(doc));
      log.debug("Indexed {} (event={}, version={}, result={})",
          event.getDocumentId(), event.getEventId(), event.getOccurredAtMillis(),
          response.result());
    } catch (Exception ex) {
      if (isVersionConflict(ex)) {
        log.debug("Skipped stale UPSERT for {} (event={}, version={}): {}",
            event.getDocumentId(), event.getEventId(), event.getOccurredAtMillis(),
            ex.getMessage());
        return;
      }
      throw new ProxyException("Failed to index document " + event.getDocumentId(), ex);
    }
  }

  public void delete(ContentEvent event) {
    try {
      elasticsearchClient.delete(d -> d
          .index(elasticsearchProperties.writeAlias())
          .id(event.getDocumentId()));
      log.debug("Deleted {} (event={})", event.getDocumentId(), event.getEventId());
    } catch (Exception ex) {
      throw new ProxyException("Failed to delete document " + event.getDocumentId(), ex);
    }
  }

  /**
   * Apply a tag rename/synonym change to every document the tag is attached to. Runs as a
   * throttled, asynchronous {@code _update_by_query} so the webhook returns immediately and the
   * fan-out never blocks user searches (see class javadoc on why this lives here rather than in the
   * CMS).
   */
  public void applyTagUpsert(TagEvent event) {
    List<String> synonyms = event.getSynonyms() == null ? List.of() : event.getSynonyms();
    dispatchTagUpdate(EsTagsQuery.UPSERT_TAGS,
        Map.of("tagId", JsonData.of(event.getTagId()), "synonyms", JsonData.of(synonyms)),
        event);
  }

  /**
   * Remove a deleted tag from every document it was attached to.
   */
  public void applyTagDelete(TagEvent event) {
    dispatchTagUpdate(EsTagsQuery.DELETE_TAGS,
        Map.of("tagId", JsonData.of(event.getTagId())),
        event);
  }

  private void dispatchTagUpdate(String source, Map<String, JsonData> params, TagEvent event) {
    Query query = buildTagQuery(event);
    Script script = Script.of(s -> s.lang("painless").source(src -> src.scriptString(source)).params(params));
    try {
      UpdateByQueryResponse response = elasticsearchClient.updateByQuery(u -> u
          .index(elasticsearchProperties.writeAlias())
          .query(query)
          .script(script)
          .conflicts(Conflicts.Proceed)
          .waitForCompletion(false)
          .requestsPerSecond(tagReindexRequestsPerSecond)
          .scrollSize(tagReindexScrollSize));
      log.debug("Dispatched {} for tag {} (locale={}, event={}) as task {}",
          event.getEventType(), event.getTagId(), event.getLocale(), event.getEventId(),
          response.task());
    } catch (Exception ex) {
      throw new ProxyException("Failed to dispatch tag update for tag " + event.getTagId(), ex);
    }
  }

  private Query buildTagQuery(TagEvent event) {
    List<Query> filters = new ArrayList<>();
    filters.add(TermQuery.of(t -> t.field("tagRefs.id").value(event.getTagId()))._toQuery());
    if (event.getLocale() != null && !event.getLocale().isBlank()) {
      filters.add(TermQuery.of(t -> t.field("locale").value(event.getLocale()))._toQuery());
    }
    return BoolQuery.of(b -> b.filter(filters))._toQuery();
  }

  private static boolean isVersionConflict(Throwable ex) {
    Throwable cur = ex;
    while (cur != null) {
      String msg = cur.getMessage();
      if (msg != null && msg.contains(VERSION_CONFLICT)) {
        return true;
      }
      cur = cur.getCause();
    }
    return false;
  }

  private static ContentDocument toDocument(ContentEvent event) {
    ContentDocument doc = new ContentDocument();
    doc.setDocumentId(event.getDocumentId());
    doc.setType(event.getType());
    doc.setLocale(event.getLocale());
    ContentEvent.Payload payload = event.getPayload();
    if (payload != null) {
      doc.setTitle(payload.getTitle());
      doc.setSummary(payload.getSummary());
      doc.setContent(payload.getContent());
      doc.setTags(payload.getTags());
      if (payload.getTagRefs() != null) {
        doc.setTagRefs(payload.getTagRefs().stream()
            .map(ref -> new ContentDocument.TagRef(ref.getId(), ref.getSynonyms()))
            .collect(Collectors.toList()));
      }
      doc.setCategories(payload.getCategories());
      doc.setCreatedAt(payload.getCreatedAt());
      doc.setUpdatedAt(payload.getUpdatedAt());
      doc.setPublishedAt(payload.getPublishedAt());
    }
    return doc;
  }
}
