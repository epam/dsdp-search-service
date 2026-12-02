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

package com.epam.digital.data.platform.search.cms;

import com.epam.digital.data.platform.search.cms.dto.CmsContentEntity;
import com.epam.digital.data.platform.search.cms.dto.CmsPageDto;
import com.epam.digital.data.platform.search.cms.mapper.CmsContentDocumentMapper;
import com.epam.digital.data.platform.search.config.ReindexProperties;
import com.epam.digital.data.platform.search.exception.ProxyException;
import com.epam.digital.data.platform.search.indexer.backfill.BulkIndexer;
import com.epam.digital.data.platform.search.indexer.backfill.BulkIndexer.BulkSession;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.openfeign.FeignClientFactory;
import org.springframework.cloud.openfeign.support.FeignHttpMessageConverters;
import org.springframework.stereotype.Component;

/**
 * Loads all published CMS content into a target Elasticsearch index.
 *
 * <p>The work is split into slices - one per (content type, locale) pair. Slices write disjoint
 * document ids (the id is {@code <prefix>-<docId>-<locale>}), so they can be fetched from the CMS
 * and indexed in parallel; {@code search.indexer.reindex.fetch-concurrency} caps how many run at
 * once. Each slice owns a {@link BulkSession}, which is the unit of thread confinement: sessions
 * are not thread-safe and are never shared.
 */
@Slf4j
@Component
@ConditionalOnProperty(value = "search.indexer.enabled", havingValue = "true")
@RequiredArgsConstructor
public class CmsContentLoader {

  private final CmsContentClient cmsContentClient;
  private final CmsContentDocumentMapper mapper;
  private final BulkIndexer bulkIndexer;
  private final ReindexProperties reindexProperties;
  private final FeignClientFactory feignClientFactory;

  /**
   * Outcome of a load.
   *
   * @param perType document counts keyed by content type, then by locale, in configured order
   * @param skipped documents rejected as stale writes, summed across all slices
   */
  public record LoadResult(Map<String, Map<String, Long>> perType, long skipped) {

  }

  /**
   * One independently loadable slice: a content type in a single locale.
   */
  private record Slice(String typeName, ReindexProperties.ContentType type, String locale) {

  }

  /**
   * Loads every configured content type in every configured locale into {@code index}.
   *
   * <p>A failure in any slice aborts the load and propagates; the caller is responsible for
   * discarding the partially filled index.
   *
   * @param index the concrete index to write into
   * @return per-type counts and the total number of stale documents skipped
   * @throws ProxyException if any slice fails
   */
  public LoadResult load(String index) {
    List<Slice> slices = slices();
    AtomicLong skipped = new AtomicLong();
    int concurrency = Math.clamp(reindexProperties.fetchConcurrency(), 1, slices.size());

    List<Long> counts = concurrency <= 1
        ? loadSequentially(index, slices, skipped)
        : loadConcurrently(index, slices, concurrency, skipped);

    return new LoadResult(perType(slices, counts), skipped.get());
  }

  private List<Slice> slices() {
    List<Slice> slices = new ArrayList<>();
    reindexProperties.types().forEach((typeName, type) ->
        reindexProperties.locales().forEach(locale ->
            slices.add(new Slice(typeName, type, locale))));
    return slices;
  }

  private List<Long> loadSequentially(String index, List<Slice> slices, AtomicLong skipped) {
    List<Long> counts = new ArrayList<>(slices.size());
    for (Slice slice : slices) {
      counts.add(loadSlice(index, slice, skipped));
    }
    return counts;
  }

  private List<Long> loadConcurrently(String index, List<Slice> slices, int concurrency,
      AtomicLong skipped) {
    log.info("Reindex: loading {} slices with concurrency {}", slices.size(), concurrency);
    warmUpDecoderConverters();
    try (ExecutorService executor = Executors.newFixedThreadPool(concurrency, loaderThreads())) {
      List<Future<Long>> futures = slices.stream()
          .map(slice -> executor.submit(() -> loadSlice(index, slice, skipped)))
          .toList();
      return awaitAll(futures, executor);
    }
  }

  /**
   * Builds the Feign decoder's message converters on the calling thread, before any slice is
   * submitted.
   */
  private void warmUpDecoderConverters() {
    FeignHttpMessageConverters converters =
        feignClientFactory.getInstance(CmsContentClient.NAME, FeignHttpMessageConverters.class);
    if (converters != null) {
      converters.getConverters();
    }
  }

  /**
   * Collects slice results in submission order, translating the first failure to the caller.
   */
  private List<Long> awaitAll(List<Future<Long>> futures, ExecutorService executor) {
    List<Long> counts = new ArrayList<>(futures.size());
    try {
      for (Future<Long> future : futures) {
        counts.add(future.get());
      }
      return counts;
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      executor.shutdownNow();
      throw new ProxyException("Interrupted while loading CMS content", ex);
    } catch (ExecutionException ex) {
      executor.shutdownNow();
      if (ex.getCause() instanceof ProxyException proxyException) {
        throw proxyException;
      }
      throw new ProxyException("Failed to load CMS content", ex.getCause());
    }
  }

  private static ThreadFactory loaderThreads() {
    AtomicInteger counter = new AtomicInteger();
    return runnable -> {
      Thread thread = new Thread(runnable, "reindex-load-" + counter.incrementAndGet());
      thread.setDaemon(true);
      return thread;
    };
  }

  /**
   * Loads one slice through its own bulk session, page by page.
   */
  private long loadSlice(String index, Slice slice, AtomicLong skipped) {
    try (BulkIndexer.BulkSession session = bulkIndexer.open(index)) {
      long count = 0;
      int page = 1;
      while (true) {
        CmsPageDto<CmsContentEntity> result = cmsContentClient.fetchPublished(
            slice.type(), slice.locale(), page, reindexProperties.batchSize());

        if (result == null || result.data() == null || result.data().isEmpty()) {
          break;
        }

        for (CmsContentEntity entity : result.data()) {
          session.add(mapper.map(entity, slice.typeName(), slice.type(), slice.locale()));
          count++;
        }

        var meta = result.meta();
        if (meta == null || meta.pagination() == null || page >= meta.pagination().pageCount()) {
          break;
        }
        page++;
      }

      session.flush();
      skipped.addAndGet(session.skipped());
      log.info("Reindex {}/{}: {} docs", slice.typeName(), slice.locale(), count);
      return count;
    }
  }

  /**
   * Re-assembles slice counts into the per-type/per-locale summary, preserving configured order.
   */
  private static Map<String, Map<String, Long>> perType(List<Slice> slices, List<Long> counts) {
    Map<String, Map<String, Long>> perType = new LinkedHashMap<>();
    for (int i = 0; i < slices.size(); i++) {
      Slice slice = slices.get(i);
      perType.computeIfAbsent(slice.typeName(), key -> new LinkedHashMap<>())
          .put(slice.locale(), counts.get(i));
    }
    return perType;
  }
}
