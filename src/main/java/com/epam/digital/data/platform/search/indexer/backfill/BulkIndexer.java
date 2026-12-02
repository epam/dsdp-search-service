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
import co.elastic.clients.elasticsearch._types.VersionType;
import co.elastic.clients.elasticsearch.core.bulk.BulkOperation;
import com.epam.digital.data.platform.search.config.ReindexProperties;
import com.epam.digital.data.platform.search.exception.ProxyException;
import com.epam.digital.data.platform.search.model.ContentDocument;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Bulk-indexes ContentDocument instances into Elasticsearch.
 * <p>
 * Stateless component; create a {@link BulkSession} per indexing run. Sessions buffer documents and
 * send periodic {@code _bulk} requests using external versioning to ensure idempotency.
 */
@Slf4j
@Component
@ConditionalOnProperty(value = "search.indexer.enabled", havingValue = "true")
@RequiredArgsConstructor
public class BulkIndexer {

  private static final String VERSION_CONFLICT = "version_conflict_engine_exception";

  private final ElasticsearchClient elasticsearchClient;
  private final ReindexProperties reindexProperties;

  public BulkSession open(String index) {
    return new BulkSession(index);
  }

  /**
   * A stateful session for bulk indexing documents into a single index. Not thread-safe by design.
   */
  public class BulkSession implements AutoCloseable {

    private final String index;
    private final List<BulkOperation> operations = new ArrayList<>();
    private long indexed = 0;
    private long skipped = 0;

    BulkSession(String index) {
      this.index = index;
    }

    /**
     * Adds a document to the session buffer. When the buffer reaches {@code bulkSize()}, sends a
     * {@code _bulk} request automatically.
     *
     * @param doc the document to index
     * @throws ProxyException if a bulk request fails
     */
    public void add(ContentDocument doc) {
      long versionVal = epochMillis(doc.getUpdatedAt());
      final long version = versionVal <= 0 ? 1 : versionVal;

      BulkOperation op = BulkOperation.of(b -> b.index(i -> i
          .index(index)
          .id(doc.getDocumentId())
          .versionType(VersionType.External)
          .version(version)
          .document(doc)));

      operations.add(op);

      if (operations.size() >= reindexProperties.bulkSize()) {
        flush();
      }
    }

    /**
     * Sends all buffered operations in a single {@code _bulk} request.
     *
     * @throws ProxyException if the bulk request fails or contains item errors (other than version
     *                        conflicts)
     */
    public void flush() {
      if (operations.isEmpty()) {
        return;
      }

      try {
        // No explicit timeout: ES defaults the shard-wait to 1m; the HTTP wait is bounded by
        // spring.elasticsearch.socket-timeout and a failure here triggers the caller's rollback.
        var response = elasticsearchClient.bulk(b -> b.operations(operations));

        if (response.errors()) {
          List<String> failures = new ArrayList<>();
          for (var item : response.items()) {
            var error = item.error();
            if (error != null) {
              String errorType = error.type();
              if (VERSION_CONFLICT.equals(errorType)) {
                skipped++;
                log.debug("Skipped stale document {}: {}", item.id(), error.reason());
              } else {
                failures.add(item.id() + ": " + error.reason());
              }
            } else {
              indexed++;
            }
          }
          if (!failures.isEmpty()) {
            String msg = "Bulk indexing errors: " + failures.stream()
                .limit(5)
                .reduce((a, b) -> a + "; " + b)
                .orElse("");
            throw new ProxyException(msg);
          }
        } else {
          indexed += operations.size();
        }

        operations.clear();
      } catch (ProxyException ex) {
        throw ex;
      } catch (Exception ex) {
        throw new ProxyException("Bulk indexing failed", ex);
      }
    }

    public long indexed() {
      return indexed;
    }

    /**
     * Returns the number of documents skipped (stale writes due to version conflicts).
     */
    public long skipped() {
      return skipped;
    }

    @Override
    public void close() {
      flush();
    }

    private static long epochMillis(String updatedAt) {
      if (StringUtils.isBlank(updatedAt)) {
        return 0;
      }
      try {
        return Instant.parse(updatedAt).toEpochMilli();
      } catch (Exception ex) {
        log.warn("Failed to parse updatedAt '{}', using 0", updatedAt);
        return 0;
      }
    }
  }
}
