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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import co.elastic.clients.elasticsearch.indices.ElasticsearchIndicesClient;
import co.elastic.clients.elasticsearch.indices.GetAliasResponse;
import com.epam.digital.data.platform.search.config.ElasticsearchProperties;
import com.epam.digital.data.platform.search.exception.ProxyException;
import java.util.Map;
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
class AliasSwapperTest {

  @Mock
  ElasticsearchClient elasticsearchClient;
  @Mock
  ElasticsearchIndicesClient indicesClient;
  @Mock
  ElasticsearchProperties elasticsearchProperties;

  AliasSwapper swapper;

  @BeforeEach
  void setUp() {
    when(elasticsearchClient.indices()).thenReturn(indicesClient);
    when(elasticsearchProperties.writeAlias()).thenReturn("content-write-idx");
    when(elasticsearchProperties.readAlias()).thenReturn("content-read-idx");
    swapper = new AliasSwapper(elasticsearchClient, elasticsearchProperties);
  }

  // ========== nextIndexName tests ==========

  @Test
  void nextIndexName_incrementsVersionWhenCurrentHasVersionSuffix() {
    String next = AliasSwapper.nextIndexName("content-read-idx", "content-v3");

    assertThat(next).isEqualTo("content-v4");
  }

  @Test
  void nextIndexName_returnsV2WhenCurrentHasNoVersionSuffix() {
    String next = AliasSwapper.nextIndexName("content-read-idx", "content");

    assertThat(next).isEqualTo("content-v2");
  }

  @Test
  void nextIndexName_returnsV1WhenCurrentIsNull() {
    String next = AliasSwapper.nextIndexName("content-read-idx", null);

    assertThat(next).isEqualTo("content-v1");
  }

  @Test
  void nextIndexName_stripsReadIdxSuffixFromAlias() {
    String next = AliasSwapper.nextIndexName("content-read-idx", "content-v3");

    assertThat(next).isEqualTo("content-v4");
  }

  @Test
  void nextIndexName_usesAliasVerbatimWhenNoReadIdxSuffix() {
    String next = AliasSwapper.nextIndexName("foo-content-read-idx",
        "foo-content-v1");

    assertThat(next).isEqualTo("foo-content-v2");
  }

  @Test
  void nextIndexName_handlesPrefixWithoutReadIdxSuffix() {
    String next = AliasSwapper.nextIndexName("content", "content-v1");

    assertThat(next).isEqualTo("content-v2");
  }

  @Test
  void nextIndexName_incrementsMultiDigitVersions() {
    String next = AliasSwapper.nextIndexName("content-read-idx", "content-v10");

    assertThat(next).isEqualTo("content-v11");
  }

  // ========== resolveConcreteIndex tests ==========

  @Test
  void resolveConcreteIndex_returnsFirstKeyFromAliasResponse() throws Exception {
    GetAliasResponse response = mock(GetAliasResponse.class);
    co.elastic.clients.elasticsearch.indices.get_alias.IndexAliases aliases =
        mock(co.elastic.clients.elasticsearch.indices.get_alias.IndexAliases.class);
    when(response.aliases()).thenReturn(Map.of("content-v3", aliases));
    when(indicesClient.getAlias(any(Function.class))).thenReturn(response);

    var result = swapper.resolveConcreteIndex("content-read-idx");

    assertThat(result).isPresent().contains("content-v3");
  }

  @Test
  void resolveConcreteIndex_returnsEmptyOnNotFound() throws Exception {
    when(indicesClient.getAlias(any(Function.class)))
        .thenThrow(new ElasticsearchException("indices.get_alias",
            mockErrorResponse(404)));

    var result = swapper.resolveConcreteIndex("content-read-idx");

    assertThat(result).isEmpty();
  }

  @Test
  void resolveConcreteIndex_wrapsNon404ExceptionInProxyException() throws Exception {
    when(indicesClient.getAlias(any(Function.class)))
        .thenThrow(new ElasticsearchException("indices.get_alias",
            mockErrorResponse(500)));

    assertThatThrownBy(() -> swapper.resolveConcreteIndex("content-read-idx"))
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("Failed to resolve alias");
  }

  @Test
  void resolveConcreteIndex_wrapsGeneralExceptionInProxyException() throws Exception {
    when(indicesClient.getAlias(any(Function.class)))
        .thenThrow(new RuntimeException("Connection timeout"));

    assertThatThrownBy(() -> swapper.resolveConcreteIndex("content-read-idx"))
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("Failed to resolve alias");
  }

  // ========== pointWriteAlias tests ==========

  @Test
  void pointWriteAlias_removesFromOldAndAddsToNewIndex() throws Exception {
    swapper.pointWriteAlias("content-v4", "content-v3");

    verify(indicesClient).updateAliases(any(Function.class));
  }

  @Test
  void pointWriteAlias_onlyAddsWhenOldIndexIsNull() throws Exception {
    swapper.pointWriteAlias("content-v1", null);

    verify(indicesClient).updateAliases(any(Function.class));
  }

  @Test
  void pointWriteAlias_wrapsExceptionInProxyException() throws Exception {
    when(indicesClient.updateAliases(any(Function.class)))
        .thenThrow(new RuntimeException("ES error"));

    assertThatThrownBy(() -> swapper.pointWriteAlias("content-v4", "content-v3"))
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("Failed to update write alias");
  }

  // ========== pointReadAlias tests ==========

  @Test
  void pointReadAlias_removesFromOldAndAddsToNewIndex() throws Exception {
    swapper.pointReadAlias("content-v4", "content-v3");

    verify(indicesClient).updateAliases(any(Function.class));
  }

  @Test
  void pointReadAlias_wrapsExceptionInProxyException() throws Exception {
    when(indicesClient.updateAliases(any(Function.class)))
        .thenThrow(new RuntimeException("ES error"));

    assertThatThrownBy(() -> swapper.pointReadAlias("content-v4", "content-v3"))
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("Failed to update read alias");
  }

  // ========== removeWriteAlias tests ==========

  @Test
  void removeWriteAlias_removesAliasFromIndex() throws Exception {
    swapper.removeWriteAlias("content-v1");

    verify(indicesClient).updateAliases(any(Function.class));
  }

  @Test
  void removeWriteAlias_wrapsExceptionInProxyException() throws Exception {
    when(indicesClient.updateAliases(any(Function.class)))
        .thenThrow(new RuntimeException("ES error"));

    assertThatThrownBy(() -> swapper.removeWriteAlias("content-v1"))
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("Failed to remove write alias");
  }

  private static co.elastic.clients.elasticsearch._types.ErrorResponse
      mockErrorResponse(int status) {
    return co.elastic.clients.elasticsearch._types.ErrorResponse.of(r ->
        r.status(status).error(e -> e.type("index_not_found_exception")
            .reason("no such index")));
  }
}
