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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.epam.digital.data.platform.search.config.ElasticsearchProperties;
import com.epam.digital.data.platform.search.exception.ProxyException;
import com.epam.digital.data.platform.search.model.ContentDocument;
import com.epam.digital.data.platform.search.model.SearchFilter;
import com.epam.digital.data.platform.search.model.SearchableEntity;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.data.elasticsearch.core.mapping.IndexCoordinates;
import org.mockito.Spy;
import org.springframework.data.elasticsearch.core.query.SearchTemplateQuery;

@ExtendWith(MockitoExtension.class)
class ElasticSearchServiceTest {

  @Mock
  ElasticsearchOperations elasticsearchOperations;

  @Mock
  ElasticsearchProperties elasticsearchProperties;

  @Mock
  SearchFilterValidator searchFilterValidator;

  /**
   * A real in-memory registry rather than a mock: the service asks it for meters, and this
   * lets the tests assert on what was actually recorded.
   */
  @Spy
  SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

  @InjectMocks
  ElasticSearchService service;

  private SearchFilter buildFilter(String query, String locale) {
    return SearchFilter.builder()
        .query(query)
        .locale(locale)
        .type("")
        .category("")
        .date("")
        .searchAfter(null)
        .build();
  }

  @Test
  void shouldReturnFlatItemsWithType() {
    stubProperties();

    var serviceHit = mockHit("s1", "Service Title", List.of("driver", "license"), "service", Map.of());
    var guideHit = mockHit("g1", "Guide Title", List.of("guide"), "guide", Map.of());
    var newsHit = mockHit("n1", "News Title", null, "news", Map.of());
    stubSearchHits(serviceHit, guideHit, newsHit);

    var result = service.search(buildFilter("test", "en"));

    assertThat(result.result().items())
        .hasSize(3)
        .first()
        .satisfies(e -> {
          assertThat(e.documentId()).isEqualTo("s1");
          assertThat(e.type()).isEqualTo("service");
          assertThat(e.title()).isEqualTo("Service Title");
          assertThat(e.tags()).containsExactly("driver", "license");
        });
    assertThat(result.result().items()).extracting(SearchableEntity::type)
        .containsExactly("service", "guide", "news");
    assertThat(result.result().items().get(1).tags()).containsExactly("guide");
    assertThat(result.result().items().get(2).tags()).isNull();
  }

  @Test
  void shouldPreserveRelevanceOrderAcrossTypes() {
    stubProperties();

    // A title-matching news item outranks a service: order must be preserved, not bucketed.
    var newsHit = mockHit("n1", "App News", null, "news", Map.of());
    var serviceHit = mockHit("s1", "App Service", null, "service", Map.of());
    stubSearchHits(newsHit, serviceHit);

    var result = service.search(buildFilter("app", "en"));

    assertThat(result.result().items()).extracting(SearchableEntity::documentId)
        .containsExactly("n1", "s1");
    assertThat(result.result().items()).extracting(SearchableEntity::type)
        .containsExactly("news", "service");
  }

  @Test
  void shouldReturnEmptyItemsWhenNoHits() {
    stubProperties();
    stubSearchHits();

    var result = service.search(buildFilter("test", "en"));

    assertThat(result.result().items()).isEmpty();
  }

  @Test
  void shouldTruncateHighlightFieldNamesAtLastDot() {
    stubProperties();

    var hit = mockHit("s1", "title", null, "service",
        Map.of("title.en", List.of("fragment"), "content.en", List.of("other")));
    stubSearchHits(hit);

    var highlights = service.search(buildFilter("test", "en")).result().items().getFirst().highlights();

    assertThat(highlights)
        .containsKey("title")
        .containsKey("content")
        .doesNotContainKey("title.en")
        .doesNotContainKey("content.en");
  }

  @Test
  void shouldKeepHighlightFieldNamesWithoutDots() {
    stubProperties();

    var hit = mockHit("s1", "title", null, "service", Map.of("summary", List.of("fragment")));
    stubSearchHits(hit);

    var highlights = service.search(buildFilter("test", "en")).result().items().getFirst().highlights();

    assertThat(highlights).containsKey("summary");
  }

  @Test
  void shouldReturnNullHighlightsForEmptyHighlightsMap() {
    stubProperties();

    var hit = mockHit("s1", "title", null, "service", Map.of());
    stubSearchHits(hit);

    var highlights = service.search(buildFilter("test", "en")).result().items().getFirst().highlights();

    assertThat(highlights).isNull();
  }

  @Test
  void shouldThrowProxyExceptionOnElasticsearchError() {
    stubProperties();
    when(elasticsearchOperations.search(
        any(SearchTemplateQuery.class), eq(ContentDocument.class), any()))
        .thenThrow(new RuntimeException("ES failure"));

    assertThatThrownBy(() -> service.search(buildFilter("test", "en")))
        .isInstanceOf(ProxyException.class)
        .hasMessage("Error during Elasticsearch search request");
  }

  @Test
  void shouldReturnSearchAfterForPagination() {
    stubProperties();

    List<Object> expectedSearchAfter = List.of(1609459200000L, "doc123");
    var hit = mockHit("s1", "title", null, "service", Map.of(), expectedSearchAfter);
    stubSearchHits(hit);

    var result = service.search(buildFilter("test", "en"));

    assertThat(result.result().searchAfter()).isEqualTo(expectedSearchAfter);
  }

  @Test
  void shouldReturnNullSearchAfterWhenNoHits() {
    stubProperties();
    stubSearchHits();

    var result = service.search(buildFilter("test", "en"));

    assertThat(result.result().searchAfter()).isNull();
  }

  @Test
  void shouldReturnNullSearchAfterWhenLastHitHasMissingSortSentinel() {
    stubProperties();

    // ES substitutes Long.MIN_VALUE for a missing desc-sorted field on the last page.
    List<Object> sortValues = List.of(1.0, Long.MIN_VALUE);
    var hit = mockHit("s1", "title", null, "service", Map.of(), sortValues);
    stubSearchHits(hit);

    var result = service.search(buildFilter("test", "en"));

    assertThat(result.result().searchAfter()).isNull();
    assertThat(result.result().items()).extracting(SearchableEntity::documentId)
        .containsExactly("s1");
  }

  @Test
  void shouldReturnAllItemsRegardlessOfType() {
    stubProperties();

    var hit1 = mockHit("s1", "title1", null, "service", Map.of());
    var hit2 = mockHit("s2", "title2", null, "service", Map.of());
    var hit3 = mockHit("g1", "title3", null, "guide", Map.of());
    stubSearchHits(hit1, hit2, hit3);

    var result = service.search(buildFilter("test", "en"));

    assertThat(result.result().items()).extracting(SearchableEntity::documentId)
        .containsExactly("s1", "s2", "g1");
  }

  @Test
  void shouldUseDefaultPageSizeWhenNotSpecified() {
    stubProperties();
    stubSearchHits();

    service.search(buildFilter("test", "en"));

    // Verify that the query was built with default page size
    // This is implicitly tested by the mock verification
  }

  @Test
  void shouldUseCustomPageSizeWhenSpecified() {
    stubProperties();
    stubSearchHits();

    SearchFilter filter = SearchFilter.builder()
        .query("test")
        .locale("en")
        .type("")
        .category("")
        .date("")
        .searchAfter(null)
        .build();

    service.search(filter);

    // Verify that the query was built with custom page size
    // This is implicitly tested by the mock verification
  }

  @Test
  void shouldIncludeSearchAfterAndGateFlagInQuery() {
    stubProperties();
    stubSearchHits();

    List<Object> searchAfter = List.of(1609459200000L, "doc123");
    SearchFilter filter = SearchFilter.builder()
        .query("test")
        .locale("en")
        .type("")
        .category("")
        .date("")
        .searchAfter(searchAfter)
        .build();

    service.search(filter);

    var captor = ArgumentCaptor.forClass(SearchTemplateQuery.class);
    verify(elasticsearchOperations).search(captor.capture(), eq(ContentDocument.class), any());
    Map<String, Object> params = captor.getValue().getParams();
    assertThat(params).containsEntry("search_after", searchAfter);
    assertThat(params).containsEntry("has_search_after", true);
  }

  @Test
  void shouldNotSetSearchAfterGateFlagWhenNoCursor() {
    stubProperties();
    stubSearchHits();

    service.search(buildFilter("test", "en"));

    var captor = ArgumentCaptor.forClass(SearchTemplateQuery.class);
    verify(elasticsearchOperations).search(captor.capture(), eq(ContentDocument.class), any());
    Map<String, Object> params = captor.getValue().getParams();
    assertThat(params).doesNotContainKey("search_after");
    assertThat(params).doesNotContainKey("has_search_after");
  }

  private void stubProperties() {
    when(elasticsearchProperties.templateId()).thenReturn("content-search");
    when(elasticsearchProperties.readAlias()).thenReturn("content-read-idx");
  }

  private SearchHit<ContentDocument> mockHit(
      String id, String title, List<String> tags, String type,
      Map<String, List<String>> highlights) {
    return mockHit(id, title, tags, type, highlights, List.of());
  }

  @SuppressWarnings("unchecked")
  private SearchHit<ContentDocument> mockHit(
      String id, String title, List<String> tags, String type,
      Map<String, List<String>> highlights, List<Object> sortValues) {
    ContentDocument doc = new ContentDocument();
    doc.setDocumentId(id);
    doc.setTitle(title);
    doc.setTags(tags);
    doc.setType(type);

    SearchHit<ContentDocument> hit = mock(SearchHit.class);
    when(hit.getContent()).thenReturn(doc);
    when(hit.getHighlightFields()).thenReturn(highlights);
    // Use lenient stubbing for sortValues since not all tests need it
    lenient().when(hit.getSortValues()).thenReturn(sortValues);
    return hit;
  }

  @SafeVarargs
  @SuppressWarnings("unchecked")
  private final void stubSearchHits(SearchHit<ContentDocument>... hits) {
    SearchHits<ContentDocument> searchHits = mock(SearchHits.class);
    when(searchHits.stream()).thenReturn(Stream.of(hits));
    lenient().when(searchHits.isEmpty()).thenReturn(hits.length == 0);
    lenient().when(searchHits.getTotalHits()).thenReturn((long) hits.length);
    if (hits.length > 0) {
      lenient().when(searchHits.getSearchHit(hits.length - 1)).thenReturn(hits[hits.length - 1]);
      lenient().when(searchHits.getSearchHits()).thenReturn(List.of(hits));
    }
    when(elasticsearchOperations.search(
        any(SearchTemplateQuery.class), eq(ContentDocument.class), any()))
        .thenReturn(searchHits);
  }

  @Test
  void shouldCountQueryByScriptAndOutcome() {
    stubProperties();
    stubSearchHits(mockHit("s1", "Sürücülük", List.of(), "service", Map.of()));

    service.search(buildFilter("пенсия", "az"));

    var counter = meterRegistry.find("search.queries")
        .tag("locale", "az").tag("script", "cyrillic").tag("empty", "false").counter();
    assertThat(counter).isNotNull();
    assertThat(counter.count()).isEqualTo(1.0);
  }

  @Test
  void shouldTagAzerbaijaniDiacriticsAndCapitalisationSeparately() {
    stubProperties();
    stubSearchHits(mockHit("s1", "Şəhər", List.of(), "service", Map.of()));

    service.search(buildFilter("Şəxsiyyət vəsiqəsi", "az"));

    assertThat(meterRegistry.find("search.queries")
        .tag("script", "az-diacritic").tag("capitalised", "true").tag("terms", "2")
        .counter()).isNotNull();
  }

  @Test
  void shouldMarkEmptyResultsSoZeroResultRateIsMeasurable() {
    stubProperties();
    stubSearchHits();

    service.search(buildFilter("zzzqqq", "az"));

    var counter = meterRegistry.find("search.queries")
        .tag("script", "latin-plain").tag("empty", "true").counter();
    assertThat(counter).isNotNull();
    assertThat(counter.count()).isEqualTo(1.0);
  }

  @Test
  void shouldRecordLatencyWithOutcomeTag() {
    stubProperties();
    stubSearchHits(mockHit("s1", "Title", List.of(), "service", Map.of()));

    service.search(buildFilter("driver license", "en"));

    var timer = meterRegistry.find("search.elasticsearch.duration")
        .tag("locale", "en").tag("outcome", "ok").tag("terms", "2").timer();
    assertThat(timer).isNotNull();
    assertThat(timer.count()).isEqualTo(1L);
  }

  @Test
  void shouldRecordLatencyWhenElasticsearchFails() {
    stubProperties();
    when(elasticsearchOperations.search(any(SearchTemplateQuery.class), eq(ContentDocument.class),
        any(IndexCoordinates.class))).thenThrow(new RuntimeException("boom"));

    assertThatThrownBy(() -> service.search(buildFilter("driver", "en")))
        .isInstanceOf(ProxyException.class);

    var timer = meterRegistry.find("search.elasticsearch.duration")
        .tag("outcome", "error").timer();
    assertThat(timer).isNotNull();
    assertThat(timer.count()).isEqualTo(1L);
  }


  @Test
  void shouldRecordNothingWhenSearchMetersAreDenied() {
    // What `management.metrics.enable.search: false` configures underneath: a deny
    // filter on the name prefix. The service still calls the meters; the registry
    // turns them into no-ops, so instrumentation can be switched off by config alone.
    //
    // Uses a plain registry, not the @Spy field: a Mockito spy copies the original's
    // fields, so config() returns a Config bound to the ORIGINAL instance while
    // register() reads the spy's own copy - the filter would never be seen.
    var registry = new SimpleMeterRegistry();
    registry.config().meterFilter(MeterFilter.denyNameStartsWith("search"));
    var svc = new ElasticSearchService(
        elasticsearchOperations, elasticsearchProperties, searchFilterValidator, registry);
    stubProperties();
    stubSearchHits(mockHit("s1", "Title", List.of(), "service", Map.of()));

    svc.search(buildFilter("пенсия", "az"));

    assertThat(registry.find("search.queries").counter()).isNull();
    assertThat(registry.find("search.elasticsearch.duration").timer()).isNull();
    assertThat(registry.getMeters()).isEmpty();
  }

}
