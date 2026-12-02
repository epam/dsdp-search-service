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
import static org.mockito.Mockito.when;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.indices.ElasticsearchIndicesClient;
import co.elastic.clients.elasticsearch._types.mapping.TypeMapping;
import co.elastic.clients.elasticsearch.indices.GetIndicesSettingsResponse;
import co.elastic.clients.elasticsearch.indices.GetMappingResponse;
import co.elastic.clients.elasticsearch.indices.IndexSettings;
import co.elastic.clients.elasticsearch.indices.IndexState;
import co.elastic.clients.elasticsearch.indices.get_mapping.IndexMappingRecord;
import co.elastic.clients.json.JsonData;
import com.epam.digital.data.platform.search.exception.ProxyException;
import java.io.IOException;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link IndexStructureCloner}, exercising {@code read()} against a mocked
 * Elasticsearch client so the settings derivation is covered end to end.
 */
class IndexStructureClonerTest {

  private static final String INDEX = "content-v1";

  private ElasticsearchClient client;
  private ElasticsearchIndicesClient indices;
  private IndexStructureCloner cloner;

  @BeforeEach
  void setUp() {
    client = mock(ElasticsearchClient.class);
    indices = mock(ElasticsearchIndicesClient.class);
    when(client.indices()).thenReturn(indices);
    cloner = new IndexStructureCloner(client);
  }

  /** Stubs both index reads with the given settings, nested in the {@code index} envelope. */
  private void stubIndex(IndexSettings indexSettings, TypeMapping mappings) throws IOException {
    IndexState state = IndexState.of(i -> i.settings(s -> s.index(indexSettings)));
    IndexMappingRecord record = IndexMappingRecord.of(m -> m.mappings(mappings));

    GetIndicesSettingsResponse settingsResponse = mock(GetIndicesSettingsResponse.class);
    when(settingsResponse.get(INDEX)).thenReturn(state);
    when(indices.getSettings(any(Function.class))).thenReturn(settingsResponse);

    GetMappingResponse mappingResponse = mock(GetMappingResponse.class);
    when(mappingResponse.get(INDEX)).thenReturn(record);
    when(indices.getMapping(any(Function.class))).thenReturn(mappingResponse);
  }

  @Test
  void read_tunesReplicasAndRefreshForBulkLoad() throws Exception {
    stubIndex(IndexSettings.of(s -> s.numberOfShards("1").numberOfReplicas("2")),
        TypeMapping.of(m -> m));

    var structure = cloner.read(INDEX);

    assertThat(structure.bulkLoadSettings().numberOfReplicas()).isEqualTo("0");
    assertThat(structure.bulkLoadSettings().refreshInterval().time()).isEqualTo("-1");
  }

  @Test
  void read_carriesShardCountAndAnalysisToTheNewIndex() throws Exception {
    stubIndex(IndexSettings.of(s -> s
        .numberOfShards("3")
        .analysis(a -> a.analyzer("az_analyzer", an -> an.custom(c -> c.tokenizer("standard"))))),
        TypeMapping.of(m -> m));

    var structure = cloner.read(INDEX);

    assertThat(structure.bulkLoadSettings().numberOfShards()).isEqualTo("3");
    assertThat(structure.bulkLoadSettings().analysis().analyzer()).containsKey("az_analyzer");
  }

  @Test
  void read_capturesOriginalReplicasAndRefreshForRestore() throws Exception {
    stubIndex(IndexSettings.of(s -> s
        .numberOfReplicas("2")
        .refreshInterval(t -> t.time("30s"))),
        TypeMapping.of(m -> m));

    var structure = cloner.read(INDEX);

    assertThat(structure.restoreSettings().numberOfReplicas()).isEqualTo("2");
    assertThat(structure.restoreSettings().refreshInterval().time()).isEqualTo("30s");
  }

  @Test
  void read_defaultsReplicasToOneWhenSourceHasNone() throws Exception {
    stubIndex(IndexSettings.of(s -> s.numberOfShards("1")), TypeMapping.of(m -> m));

    var structure = cloner.read(INDEX);

    assertThat(structure.restoreSettings().numberOfReplicas()).isEqualTo("1");
  }

  /**
   * An index created by elasticsearch-bootstrap.sh never sets refresh_interval, so GET _settings reports it as
   * null. The restore settings must still name it explicitly, otherwise the key is omitted from the
   * _settings body and the index keeps the bulk-load value of -1 forever - which silently breaks
   * every webhook write that lands after the reindex.
   */
  @Test
  void read_defaultsRefreshIntervalToOneSecondWhenSourceHasNone() throws Exception {
    stubIndex(IndexSettings.of(s -> s.numberOfShards("1")), TypeMapping.of(m -> m));

    var structure = cloner.read(INDEX);

    assertThat(structure.restoreSettings().refreshInterval()).isNotNull();
    assertThat(structure.restoreSettings().refreshInterval().time()).isEqualTo("1s");
  }

  @Test
  void read_dropsReadOnlySettingsThatElasticsearchRejectsOnCreate() throws Exception {
    stubIndex(IndexSettings.of(s -> s
        .numberOfShards("1")
        .uuid("abc123")
        .providedName(INDEX)
        .creationDate(1700000000000L)
        .otherSettings("resize", JsonData.of("{}"))
        .otherSettings("history", JsonData.of("{}"))
        .otherSettings("max_result_window_custom", JsonData.of("5000"))),
        TypeMapping.of(m -> m));

    var bulkLoad = cloner.read(INDEX).bulkLoadSettings();

    assertThat(bulkLoad.uuid()).isNull();
    assertThat(bulkLoad.providedName()).isNull();
    assertThat(bulkLoad.creationDate()).isNull();
    assertThat(bulkLoad.otherSettings())
        .containsKey("max_result_window_custom")
        .doesNotContainKeys("resize", "history");
  }

  @Test
  void read_copiesMappingsVerbatim() throws Exception {
    TypeMapping mappings = TypeMapping.of(m -> m.properties("title", p -> p.text(t -> t)));
    stubIndex(IndexSettings.of(s -> s.numberOfShards("1")), mappings);

    assertThat(cloner.read(INDEX).mappings().properties()).containsKey("title");
  }

  @Test
  void read_wrapsFailureInProxyException() throws Exception {
    when(indices.getSettings(any(Function.class))).thenThrow(new IOException("connection reset"));

    assertThatThrownBy(() -> cloner.read(INDEX))
        .isInstanceOf(ProxyException.class)
        .hasMessageContaining("Failed to read index structure for " + INDEX);
  }
}
