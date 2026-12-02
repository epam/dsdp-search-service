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
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.epam.digital.data.platform.search.cms.CmsContentClient;
import com.epam.digital.data.platform.search.cms.CmsContentLoader;
import com.epam.digital.data.platform.search.cms.dto.CmsContentEntity;
import com.epam.digital.data.platform.search.cms.dto.CmsPageDto;
import com.epam.digital.data.platform.search.cms.mapper.CmsContentDocumentMapper;
import com.epam.digital.data.platform.search.config.ReindexProperties;
import com.epam.digital.data.platform.search.exception.ProxyException;
import com.epam.digital.data.platform.search.model.ContentDocument;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.cloud.openfeign.FeignClientFactory;
import org.springframework.cloud.openfeign.support.FeignHttpMessageConverters;

/**
 * Unit tests for {@link CmsContentLoader}: slice fan-out, paging, count and skip aggregation, and
 * failure propagation - both sequentially and with concurrent fetching.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CmsContentLoaderTest {

  private static final String INDEX = "content-v4";
  private static final int BATCH_SIZE = 10;

  @Mock
  CmsContentClient cmsContentClient;
  @Mock
  CmsContentDocumentMapper mapper;
  @Mock
  BulkIndexer bulkIndexer;
  @Mock
  BulkIndexer.BulkSession bulkSession;
  @Mock
  FeignClientFactory feignClientFactory;
  @Mock
  FeignHttpMessageConverters feignHttpMessageConverters;

  Map<String, ReindexProperties.ContentType> types;

  @BeforeEach
  void setUp() {
    types = new LinkedHashMap<>();
    types.put("service",
        new ReindexProperties.ContentType("services", "svc", "serviceExplanation.description"));
    types.put("guide", new ReindexProperties.ContentType("guides", "gd", "aboutContent"));
    types.put("news", new ReindexProperties.ContentType("articles", "nws", "content"));

    when(bulkIndexer.open(anyString())).thenReturn(bulkSession);
    when(mapper.map(any(CmsContentEntity.class), anyString(),
        any(ReindexProperties.ContentType.class), anyString()))
        .thenReturn(new ContentDocument());
    when(cmsContentClient.fetchPublished(any(ReindexProperties.ContentType.class), anyString(),
        anyInt(), anyInt())).thenReturn(page(1, List.of()));
    when(feignClientFactory.getInstance(CmsContentClient.NAME, FeignHttpMessageConverters.class))
        .thenReturn(feignHttpMessageConverters);
  }

  // ========== Slice fan-out ==========

  @Test
  void load_fetchesEveryConfiguredTypeInEveryConfiguredLocale() {
    loader(1).load(INDEX);

    ReindexProperties.ContentType serviceType = types.get("service");
    verify(cmsContentClient).fetchPublished(serviceType, "en", 1, BATCH_SIZE);
    verify(cmsContentClient).fetchPublished(serviceType, "az", 1, BATCH_SIZE);
    verify(cmsContentClient, never()).fetchPublished(serviceType, "fr", 1, BATCH_SIZE);
  }

  @Test
  void load_opensOneBulkSessionPerSlice() {
    loader(1).load(INDEX);

    // one session per (type, locale) pair: sessions are not thread-safe and are never shared
    verify(bulkIndexer, times(types.size() * 2)).open(INDEX);
  }

  // ========== Decoder warm-up (FIND-search-feign-converters-lazy-init-race) ==========

  @Test
  void load_buildsDecoderConvertersBeforeFanningOut_whenFetchingConcurrently() {
    loader(4).load(INDEX);

    // Spring Cloud OpenFeign 5.0.2 builds the converter list lazily, unsynchronised, on a
    // non-volatile field it publishes empty before filling. Unless it is fully built on one
    // thread first, concurrent slices decode against an empty list and Feign fails the run with
    // "'messageConverters' must not be empty". Order is the whole point of the fix, so assert it.
    InOrder inOrder = inOrder(feignHttpMessageConverters, cmsContentClient);
    inOrder.verify(feignHttpMessageConverters).getConverters();
    inOrder.verify(cmsContentClient, atLeastOnce()).fetchPublished(any(ReindexProperties.ContentType.class),
        anyString(), anyInt(), anyInt());
  }

  @Test
  void load_skipsTheWarmUp_whenLoadingSequentially() {
    loader(1).load(INDEX);

    // a single loading thread cannot lose the race, so there is nothing to warm up
    verify(feignHttpMessageConverters, never()).getConverters();
  }

  @Test
  void load_stillLoads_whenTheFeignContextHasNoConvertersBean() {
    when(feignClientFactory.getInstance(CmsContentClient.NAME, FeignHttpMessageConverters.class))
        .thenReturn(null);

    // getInstance is declared @Nullable; a missing bean must not abort an otherwise valid reindex
    assertThat(loader(4).load(INDEX).perType()).containsOnlyKeys("service", "guide", "news");
  }

  // ========== Paging ==========

  @Test
  void load_keepsPagingUntilPageCountIsReached() {
    ReindexProperties.ContentType serviceType = types.get("service");
    when(cmsContentClient.fetchPublished(serviceType, "en", 1, BATCH_SIZE))
        .thenReturn(page(3, List.of(entity(), entity())));
    when(cmsContentClient.fetchPublished(serviceType, "en", 2, BATCH_SIZE))
        .thenReturn(page(3, List.of(entity())));
    when(cmsContentClient.fetchPublished(serviceType, "en", 3, BATCH_SIZE))
        .thenReturn(page(3, List.of(entity())));

    var result = loader(1).load(INDEX);

    verify(cmsContentClient).fetchPublished(serviceType, "en", 3, BATCH_SIZE);
    verify(cmsContentClient, never()).fetchPublished(serviceType, "en", 4, BATCH_SIZE);
    assertThat(result.perType().get("service")).containsEntry("en", 4L);
  }

  @Test
  void load_stopsOnAnEmptyPage() {
    ReindexProperties.ContentType serviceType = types.get("service");
    when(cmsContentClient.fetchPublished(serviceType, "en", 1, BATCH_SIZE))
        .thenReturn(page(5, List.of()));

    loader(1).load(INDEX);

    verify(cmsContentClient, never()).fetchPublished(serviceType, "en", 2, BATCH_SIZE);
  }

  @Test
  void load_toleratesANullResponseFromTheCms() {
    when(cmsContentClient.fetchPublished(any(ReindexProperties.ContentType.class), anyString(),
        anyInt(), anyInt())).thenReturn(null);

    var result = loader(1).load(INDEX);

    assertThat(result.perType().get("service")).containsEntry("en", 0L);
  }

  // ========== Counts and skips ==========

  @Test
  void load_tracksCountsPerTypeAndLocale() {
    when(cmsContentClient.fetchPublished(types.get("service"), "en", 1, BATCH_SIZE))
        .thenReturn(page(1, List.of(entity(), entity())));
    when(cmsContentClient.fetchPublished(types.get("guide"), "en", 1, BATCH_SIZE))
        .thenReturn(page(1, List.of(entity(), entity(), entity())));

    var result = loader(1).load(INDEX);

    assertThat(result.perType().get("service")).containsOnly(entry("en", 2L), entry("az", 0L));
    assertThat(result.perType().get("guide")).containsOnly(entry("en", 3L), entry("az", 0L));
    assertThat(result.perType().get("news")).containsOnly(entry("en", 0L), entry("az", 0L));
  }

  @Test
  void load_preservesConfiguredTypeOrderInTheSummary() {
    var result = loader(1).load(INDEX);

    assertThat(result.perType().keySet()).containsExactly("service", "guide", "news");
  }

  @Test
  void load_sumsSkippedStaleDocumentsAcrossSlices() {
    when(bulkSession.skipped()).thenReturn(2L);

    var result = loader(1).load(INDEX);

    // 3 types x 2 locales, each session reporting 2 stale skips
    assertThat(result.skipped()).isEqualTo(12L);
  }

  // ========== Concurrent fetching ==========

  @Test
  void load_producesTheSameCountsWhenFetchingConcurrently() {
    when(cmsContentClient.fetchPublished(any(ReindexProperties.ContentType.class), anyString(),
        anyInt(), anyInt())).thenReturn(page(1, List.of(entity())));
    when(bulkIndexer.open(anyString())).thenAnswer(invocation -> {
      BulkIndexer.BulkSession session = mock(BulkIndexer.BulkSession.class);
      when(session.skipped()).thenReturn(1L);
      return session;
    });

    var result = loader(4).load(INDEX);

    assertThat(result.perType()).containsOnlyKeys("service", "guide", "news");
    assertThat(result.perType().values())
        .allSatisfy(byLocale -> assertThat(byLocale).containsOnly(entry("en", 1L), entry("az", 1L)));
    assertThat(result.skipped()).isEqualTo(6L);
  }

  @Test
  void load_runsSlicesOnDedicatedWorkerThreadsWhenConcurrencyIsAboveOne() {
    Set<String> threadNames = ConcurrentHashMap.newKeySet();
    when(cmsContentClient.fetchPublished(any(ReindexProperties.ContentType.class), anyString(),
        anyInt(), anyInt())).thenAnswer(invocation -> {
          threadNames.add(Thread.currentThread().getName());
          return page(1, List.of());
        });

    loader(4).load(INDEX);

    assertThat(threadNames).isNotEmpty().allMatch(name -> name.startsWith("reindex-load-"));
  }

  @Test
  void load_staysOnTheCallingThreadWhenConcurrencyIsOne() {
    Set<String> threadNames = ConcurrentHashMap.newKeySet();
    when(cmsContentClient.fetchPublished(any(ReindexProperties.ContentType.class), anyString(),
        anyInt(), anyInt())).thenAnswer(invocation -> {
          threadNames.add(Thread.currentThread().getName());
          return page(1, List.of());
        });

    loader(1).load(INDEX);

    assertThat(threadNames).containsExactly(Thread.currentThread().getName());
  }

  // ========== Failure propagation ==========

  @Test
  void load_propagatesAProxyExceptionFromAConcurrentSliceUnwrapped() {
    when(cmsContentClient.fetchPublished(any(ReindexProperties.ContentType.class), anyString(),
        anyInt(), anyInt())).thenThrow(new ProxyException("CMS unavailable"));

    assertThatThrownBy(() -> loader(4).load(INDEX))
        .isInstanceOf(ProxyException.class)
        .hasMessage("CMS unavailable");
  }

  @Test
  void load_wrapsAnUnexpectedFailureFromAConcurrentSlice() {
    when(cmsContentClient.fetchPublished(any(ReindexProperties.ContentType.class), anyString(),
        anyInt(), anyInt())).thenThrow(new IllegalStateException("boom"));

    assertThatThrownBy(() -> loader(4).load(INDEX))
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("Failed to load CMS content")
        .hasRootCauseMessage("boom");
  }

  @Test
  void load_propagatesAFailureFromASequentialSlice() {
    when(cmsContentClient.fetchPublished(any(ReindexProperties.ContentType.class), anyString(),
        anyInt(), anyInt())).thenThrow(new ProxyException("CMS unavailable"));

    assertThatThrownBy(() -> loader(1).load(INDEX))
        .isInstanceOf(ProxyException.class)
        .hasMessage("CMS unavailable");
  }

  // ========== Helpers ==========

  private CmsContentLoader loader(int fetchConcurrency) {
    ReindexProperties properties = new ReindexProperties(List.of("en", "az"), BATCH_SIZE, 50,
        fetchConcurrency, types);
    return new CmsContentLoader(cmsContentClient, mapper, bulkIndexer, properties,
        feignClientFactory);
  }

  private static CmsPageDto<CmsContentEntity> page(int pageCount, List<CmsContentEntity> data) {
    CmsPageDto.Pagination pagination =
        new CmsPageDto.Pagination(1, BATCH_SIZE, pageCount, (long) BATCH_SIZE * pageCount);
    return new CmsPageDto<>(data, new CmsPageDto.Meta(pagination));
  }

  private static CmsContentEntity entity() {
    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc-1");
    return entity;
  }
}
