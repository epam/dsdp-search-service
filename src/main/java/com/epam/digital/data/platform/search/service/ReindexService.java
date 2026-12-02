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
import com.epam.digital.data.platform.search.config.ElasticsearchProperties;
import com.epam.digital.data.platform.search.exception.ProxyException;
import com.epam.digital.data.platform.search.exception.ReindexInProgressException;
import com.epam.digital.data.platform.search.indexer.backfill.AliasSwapper;
import com.epam.digital.data.platform.search.cms.CmsContentLoader;
import com.epam.digital.data.platform.search.indexer.backfill.IndexStructureCloner;
import com.epam.digital.data.platform.search.model.ReindexSummary;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@ConditionalOnProperty(value = "search.indexer.enabled", havingValue = "true")
@RequiredArgsConstructor
public class ReindexService {

  private final ElasticsearchClient elasticsearchClient;
  private final AliasSwapper aliasSwapper;
  private final IndexStructureCloner indexStructureCloner;
  private final CmsContentLoader cmsContentLoader;
  private final ElasticsearchProperties elasticsearchProperties;

  private final AtomicBoolean running = new AtomicBoolean();

  /**
   * Runs full reindex: create index, load from Strapi, swap aliases.
   *
   * @return summary with old/new indices, per-type counts, elapsed time
   * @throws ProxyException             on failure
   * @throws ReindexInProgressException if another reindex is already running
   */
  public ReindexSummary reindexAll() {
    if (!running.compareAndSet(false, true)) {
      throw new ReindexInProgressException();
    }

    long startMs = System.currentTimeMillis();
    String readAlias = elasticsearchProperties.readAlias();
    String oldIndex = aliasSwapper.resolveConcreteIndex(readAlias).orElse(null);
    String newIndex = AliasSwapper.nextIndexName(readAlias, oldIndex);

    boolean writeSwapped = false;
    Map<String, Map<String, Long>> perType = new LinkedHashMap<>();
    long skipped = 0L;

    try {
      log.info("Reindex: starting (old={}, new={})", oldIndex, newIndex);

      if (oldIndex == null) {
        throw new ProxyException(
            "No index behind alias " + readAlias +
                "; bootstrap it with elasticsearch-bootstrap.sh first");
      }

      // create index from live index structure
      IndexStructureCloner.IndexStructure structure = indexStructureCloner.read(oldIndex);
      createIndex(newIndex, structure);

      // move write alias
      aliasSwapper.pointWriteAlias(newIndex, oldIndex);
      writeSwapped = true;

      // load content: each (type, locale) pair is an independent unit - disjoint document ids,
      // its own bulk session - so they can be fetched from the CMS concurrently.
      CmsContentLoader.LoadResult loaded = cmsContentLoader.load(newIndex);
      perType = loaded.perType();
      skipped = loaded.skipped();

      // post-load tuning: restore original replicas and refresh interval
      restoreSettings(newIndex, structure);

      // move read alias
      aliasSwapper.pointReadAlias(newIndex, oldIndex);

      // delete old index
      if (!Objects.equals(oldIndex, newIndex)) {
        try {
          elasticsearchClient.indices().delete(d -> d.index(oldIndex));
        } catch (Exception ex) {
          log.warn("Failed to delete old index {}", oldIndex, ex);
        }
      }

      long elapsedMs = System.currentTimeMillis() - startMs;
      log.info("Reindex: done in {}ms", elapsedMs);
      return new ReindexSummary(oldIndex, newIndex, perType, skipped, elapsedMs);

    } catch (Exception ex) {
      rollback(writeSwapped, oldIndex, newIndex);
      if (ex instanceof ProxyException || ex instanceof ReindexInProgressException) {
        throw ex;
      }
      throw new ProxyException("Reindex failed, rolled back to " + oldIndex, ex);
    } finally {
      running.set(false);
    }
  }

  private void createIndex(String newIndex, IndexStructureCloner.IndexStructure structure) {
    try {
      elasticsearchClient.indices().create(c -> c
          .index(newIndex)
          .settings(structure.bulkLoadSettings())
          .mappings(structure.mappings()));
    } catch (Exception ex) {
      throw new ProxyException("Failed to create index " + newIndex, ex);
    }
  }

  /**
   * Restores the replica count and refresh interval captured from the source index, then refreshes
   * so the freshly loaded documents become searchable before the read alias moves.
   */
  private void restoreSettings(String index, IndexStructureCloner.IndexStructure structure) {
    try {
      elasticsearchClient.indices().putSettings(p -> p
          .index(index)
          .settings(structure.restoreSettings()));
      elasticsearchClient.indices().refresh(r -> r.index(index));
    } catch (Exception ex) {
      throw new ProxyException("Failed to post-load tuning for " + index, ex);
    }
  }

  private void rollback(boolean writeSwapped, String oldIndex, String newIndex) {
    log.warn("Reindex: rolling back");
    if (writeSwapped) {
      try {
        if (oldIndex != null) {
          aliasSwapper.pointWriteAlias(oldIndex, newIndex);
        } else {
          aliasSwapper.removeWriteAlias(newIndex);
        }
      } catch (Exception ex) {
        log.warn("Rollback failed", ex);
      }
    }
    if (newIndex != null) {
      try {
        elasticsearchClient.indices().delete(d -> d.index(newIndex));
      } catch (Exception ex) {
        log.warn("Failed to delete new index {} during rollback", newIndex, ex);
      }
    }
  }
}
