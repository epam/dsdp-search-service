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

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.Time;
import co.elastic.clients.elasticsearch._types.mapping.TypeMapping;
import co.elastic.clients.elasticsearch.indices.IndexSettings;
import co.elastic.clients.json.JsonData;
import com.epam.digital.data.platform.search.exception.ProxyException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Clones the structure (settings + mappings) of a live Elasticsearch index so a replacement index
 * can be created with identical analysis behaviour but tuned for a one-shot bulk load.
 *
 * <p>Works on the typed client DTOs ({@link IndexSettings}, {@link TypeMapping}) rather than raw
 * JSON: settings that are read-only at creation time ({@code uuid}, {@code creation_date},
 * {@code provided_name}, {@code version}, {@code verified_before_close}, {@code routing}) are
 * modelled as distinct fields by the client, so simply not copying them is enough - no deny-list of
 * property names to keep in sync with the Elasticsearch version.
 */
@Slf4j
@Component
@ConditionalOnProperty(value = "search.indexer.enabled", havingValue = "true")
@RequiredArgsConstructor
public class IndexStructureCloner {

  private static final String BULK_LOAD_REPLICAS = "0";
  private static final Time BULK_LOAD_REFRESH = Time.of(t -> t.time("-1"));
  private static final String DEFAULT_REPLICAS = "1";
  private static final Time DEFAULT_REFRESH = Time.of(t -> t.time("1s"));
  private static final Set<String> READ_ONLY_OTHER_SETTINGS = Set.of("resize", "history");

  private final ElasticsearchClient elasticsearchClient;

  /**
   * Structure captured from a live index.
   *
   * @param bulkLoadSettings settings for creating the replacement index, tuned for bulk load
   * @param mappings         mappings copied verbatim from the source index
   * @param restoreSettings  settings to apply once the load finishes, restoring the source index's
   *                         replica count and refresh interval
   */
  public record IndexStructure(IndexSettings bulkLoadSettings, TypeMapping mappings,
                               IndexSettings restoreSettings) {

  }

  /**
   * Reads the structure of a live index and derives both the bulk-load and the post-load settings.
   *
   * @param index the index to clone from
   * @return captured structure
   * @throws ProxyException if the read fails
   */
  public IndexStructure read(String index) {
    try {
      IndexSettings source = fetchSettings(index);
      return new IndexStructure(
          bulkLoadSettingsOf(source),
          fetchMappings(index),
          restoreSettingsOf(source));
    } catch (Exception ex) {
      throw new ProxyException("Failed to read index structure for " + index, ex);
    }
  }

  /**
   * Fetches the index settings, unwrapping the {@code {"index": {...}}} envelope Elasticsearch
   * returns. The typed client surfaces the envelope as a nested {@link IndexSettings#index()}.
   */
  private IndexSettings fetchSettings(String index) throws Exception {
    IndexSettings body = elasticsearchClient.indices()
        .getSettings(g -> g.index(index))
        .get(index)
        .settings();
    if (body == null) {
      throw new ProxyException("Index " + index + " returned no settings");
    }
    return body.index() != null ? body.index() : body;
  }

  private TypeMapping fetchMappings(String index) throws Exception {
    var detail = elasticsearchClient.indices().getMapping(g -> g.index(index)).get(index);
    return detail == null ? null : detail.mappings();
  }

  /**
   * Derives creation settings for the replacement index: everything that defines how documents are
   * analysed and sharded, with replication and refresh disabled for the duration of the load.
   *
   * <p>Only settings that are meaningful at creation time are carried over. Runtime and read-only
   * settings are deliberately left behind.
   */
  private static IndexSettings bulkLoadSettingsOf(IndexSettings source) {
    return IndexSettings.of(s -> s
        .numberOfShards(source.numberOfShards())
        .numberOfRoutingShards(source.numberOfRoutingShards())
        .routingPartitionSize(source.routingPartitionSize())
        .analysis(source.analysis())
        .similarity(source.similarity())
        .sort(source.sort())
        .codec(source.codec())
        .maxResultWindow(source.maxResultWindow())
        .maxInnerResultWindow(source.maxInnerResultWindow())
        .maxNgramDiff(source.maxNgramDiff())
        .maxShingleDiff(source.maxShingleDiff())
        .otherSettings(creatableOtherSettings(source))
        .numberOfReplicas(BULK_LOAD_REPLICAS)
        .refreshInterval(BULK_LOAD_REFRESH));
  }

  /**
   * Settings restored after the bulk load, taken from the source index.
   */
  private static IndexSettings restoreSettingsOf(IndexSettings source) {
    return IndexSettings.of(s -> s
        .numberOfReplicas(
            source.numberOfReplicas() == null ? DEFAULT_REPLICAS : source.numberOfReplicas())
        .refreshInterval(
            source.refreshInterval() == null ? DEFAULT_REFRESH : source.refreshInterval()));
  }

  /**
   * Passes through settings the typed client did not model, minus the read-only groups
   * Elasticsearch refuses on creation.
   */
  private static Map<String, JsonData> creatableOtherSettings(IndexSettings source) {
    Map<String, JsonData> creatable = new LinkedHashMap<>();
    source.otherSettings().forEach((key, value) -> {
      if (READ_ONLY_OTHER_SETTINGS.contains(key)) {
        log.debug("Dropping read-only setting '{}' while cloning index structure", key);
      } else {
        creatable.put(key, value);
      }
    });
    return creatable;
  }
}
