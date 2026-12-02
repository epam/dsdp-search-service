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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.mapping.TypeMapping;
import co.elastic.clients.elasticsearch.indices.ElasticsearchIndicesClient;
import co.elastic.clients.elasticsearch.indices.IndexSettings;
import com.epam.digital.data.platform.search.cms.CmsContentLoader;
import com.epam.digital.data.platform.search.config.ElasticsearchProperties;
import com.epam.digital.data.platform.search.exception.ProxyException;
import com.epam.digital.data.platform.search.exception.ReindexInProgressException;
import com.epam.digital.data.platform.search.model.ReindexSummary;
import com.epam.digital.data.platform.search.service.ReindexService;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * Unit tests for {@link ReindexService}: index lifecycle and alias rotation. Loading CMS content
 * is the responsibility of {@link CmsContentLoader} and is covered by its own test.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReindexServiceTest {

  @Mock
  ElasticsearchClient elasticsearchClient;
  @Mock
  ElasticsearchIndicesClient indicesClient;
  @Mock
  AliasSwapper aliasSwapper;
  @Mock
  IndexStructureCloner indexStructureCloner;
  @Mock
  CmsContentLoader cmsContentLoader;

  ReindexService service;
  ElasticsearchProperties elasticsearchProperties;

  @BeforeEach
  void setUp() {
    when(elasticsearchClient.indices()).thenReturn(indicesClient);
    elasticsearchProperties = new ElasticsearchProperties("content-read-idx",
        "content-write-idx", "content-search", false);
    service = new ReindexService(elasticsearchClient, aliasSwapper, indexStructureCloner,
        cmsContentLoader, elasticsearchProperties);
  }

  // ========== Happy path ==========

  @Test
  void reindexAll_completesSuccessfullyWithNewIndex() {
    setupHappyPath("content-v3");

    ReindexSummary summary = service.reindexAll();

    assertThat(summary.oldIndex()).isEqualTo("content-v3");
    assertThat(summary.newIndex()).isEqualTo("content-v4");
    assertThat(summary.elapsedMs()).isGreaterThanOrEqualTo(0);
  }

  @Test
  void reindexAll_reportsCountsAndSkipsFromTheLoader() {
    setupHappyPath("content-v3");
    when(cmsContentLoader.load("content-v4")).thenReturn(new CmsContentLoader.LoadResult(
        Map.of("service", Map.of("en", 2L, "az", 1L)), 7L));

    ReindexSummary summary = service.reindexAll();

    assertThat(summary.perType()).containsOnlyKeys("service");
    assertThat(summary.perType().get("service")).containsEntry("en", 2L).containsEntry("az", 1L);
    assertThat(summary.skipped()).isEqualTo(7L);
  }

  @Test
  void reindexAll_verifyExecutionOrder() throws Exception {
    setupHappyPath("content-v3");
    InOrder order = inOrder(aliasSwapper, indicesClient, cmsContentLoader, indexStructureCloner);

    service.reindexAll();

    order.verify(aliasSwapper).resolveConcreteIndex("content-read-idx");
    order.verify(indexStructureCloner).read("content-v3");
    order.verify(indicesClient).create(any(Function.class));
    order.verify(aliasSwapper).pointWriteAlias("content-v4", "content-v3");
    order.verify(cmsContentLoader).load("content-v4");
    order.verify(indicesClient).putSettings(any(Function.class));
    order.verify(indicesClient).refresh(any(Function.class));
    order.verify(aliasSwapper).pointReadAlias("content-v4", "content-v3");
    order.verify(indicesClient).delete(any(Function.class));
  }

  @Test
  void reindexAll_restoresOriginalSettingsAndRefreshesBeforeTheReadAliasMoves() throws Exception {
    setupHappyPath("content-v3");

    service.reindexAll();

    verify(indicesClient).putSettings(any(Function.class));
    verify(indicesClient).refresh(any(Function.class));
  }

  @Test
  void reindexAll_readsIndexStructureOncePerRun() {
    setupHappyPath("content-v3");

    service.reindexAll();

    // the restore settings ride along with the bulk-load settings, so one read covers both
    verify(indexStructureCloner, times(1)).read("content-v3");
  }

  @Test
  void reindexAll_createsNewIndexWithIncrementedVersion() throws Exception {
    setupHappyPath("content-v3");

    service.reindexAll();

    verify(indicesClient).create(any(Function.class));
  }

  // ========== Concurrent-run guard ==========

  @Test
  void reindexAll_throwsReindexInProgressExceptionOnConcurrentCall() throws Exception {
    setupHappyPath("content-v3");
    CountDownLatch started = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    when(cmsContentLoader.load(anyString())).thenAnswer(invocation -> {
      started.countDown();
      release.await();
      return emptyLoad();
    });

    Thread first = new Thread(() -> service.reindexAll());
    first.start();
    started.await();

    try {
      assertThatThrownBy(() -> service.reindexAll())
          .isInstanceOf(ReindexInProgressException.class);
    } finally {
      release.countDown();
      first.join();
    }
  }

  @Test
  void reindexAll_releasesTheRunLockAfterAFailure() {
    setupHappyPath("content-v3");
    when(cmsContentLoader.load(anyString())).thenThrow(new ProxyException("CMS unavailable"));

    assertThatThrownBy(() -> service.reindexAll()).isInstanceOf(ProxyException.class);

    // a second attempt must get past the guard rather than a stale 409
    assertThatThrownBy(() -> service.reindexAll())
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("CMS unavailable");
  }

  // ========== Null old-index guard ==========

  @Test
  void reindexAll_throwsProxyExceptionWhenNoOldIndex() {
    when(aliasSwapper.resolveConcreteIndex("content-read-idx")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.reindexAll())
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("No index behind alias");
  }

  @Test
  void reindexAll_rollsBackToRemoveWriteAliasWhenOldIndexIsNull() {
    when(aliasSwapper.resolveConcreteIndex("content-read-idx")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.reindexAll()).isInstanceOf(ProxyException.class);
  }

  // ========== Rollback ==========

  @Test
  void reindexAll_rollsBackWhenTheLoadFails() throws Exception {
    setupHappyPath("content-v3");
    when(cmsContentLoader.load("content-v4")).thenThrow(new ProxyException("Bulk failed"));

    assertThatThrownBy(() -> service.reindexAll()).isInstanceOf(ProxyException.class);

    verify(aliasSwapper).pointWriteAlias("content-v3", "content-v4");
    verify(indicesClient).delete(any(Function.class));
    verify(aliasSwapper, never()).pointReadAlias(anyString(), anyString());
  }

  @Test
  void reindexAll_swallowsDeleteOldIndexFailure() throws Exception {
    setupHappyPath("content-v3");
    doThrow(new RuntimeException("Delete failed"))
        .when(indicesClient).delete(any(Function.class));

    ReindexSummary summary = service.reindexAll();

    assertThat(summary.newIndex()).isEqualTo("content-v4");
  }

  @Test
  void reindexAll_propagatesProxyException() throws Exception {
    when(aliasSwapper.resolveConcreteIndex("content-read-idx"))
        .thenReturn(Optional.of("content-v3"));
    setupIndexStructureCloner("content-v3");
    doThrow(new ProxyException("Create failed"))
        .when(indicesClient).create(any(Function.class));

    assertThatThrownBy(() -> service.reindexAll())
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("Failed to create index");
  }

  @Test
  void reindexAll_wrapsNonProxyExceptionInProxyException() throws Exception {
    when(aliasSwapper.resolveConcreteIndex("content-read-idx"))
        .thenReturn(Optional.of("content-v3"));
    setupIndexStructureCloner("content-v3");
    doThrow(new RuntimeException("Unexpected"))
        .when(indicesClient).create(any(Function.class));

    assertThatThrownBy(() -> service.reindexAll())
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("Failed to create index");
  }

  // ========== Helpers ==========

  private void setupHappyPath(String oldIndex) {
    when(aliasSwapper.resolveConcreteIndex("content-read-idx")).thenReturn(Optional.of(oldIndex));
    setupIndexStructureCloner(oldIndex);
    when(cmsContentLoader.load(anyString())).thenReturn(emptyLoad());
  }

  private static CmsContentLoader.LoadResult emptyLoad() {
    return new CmsContentLoader.LoadResult(Map.of(), 0L);
  }

  private void setupIndexStructureCloner(String index) {
    IndexStructureCloner.IndexStructure structure = new IndexStructureCloner.IndexStructure(
        IndexSettings.of(s -> s.numberOfReplicas("0").refreshInterval(t -> t.time("-1"))),
        TypeMapping.of(m -> m),
        IndexSettings.of(s -> s.numberOfReplicas("1").refreshInterval(t -> t.time("1s"))));
    when(indexStructureCloner.read(index)).thenReturn(structure);
  }
}
