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

import com.epam.digital.data.platform.search.config.ElasticsearchProperties;
import com.epam.digital.data.platform.search.exception.ProxyException;
import com.epam.digital.data.platform.search.model.ContentDocument;
import com.epam.digital.data.platform.search.model.SearchFilter;
import com.epam.digital.data.platform.search.model.SearchResult;
import com.epam.digital.data.platform.search.model.SearchResultHolder;
import com.epam.digital.data.platform.search.model.SearchableEntity;
import com.epam.digital.data.platform.search.util.QueryScript;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.data.elasticsearch.core.mapping.IndexCoordinates;
import org.springframework.data.elasticsearch.core.query.SearchTemplateQuery;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(value = "data-platform.search.proxy.type", havingValue = "elastic")
public class ElasticSearchService implements ISearchService {

  /** Metric names. Exported at /actuator/prometheus by the existing ServiceMonitor. */
  private static final String QUERIES = "search.queries";
  private static final String DURATION = "search.elasticsearch.duration";

  private final ElasticsearchOperations elasticsearchOperations;
  private final ElasticsearchProperties elasticsearchProperties;
  private final SearchFilterValidator searchFilterValidator;
  private final MeterRegistry meterRegistry;

  @Override
  public SearchResultHolder search(SearchFilter filter) {
    log.info("Executing search. index='{}', queryLength={}, locale='{}'",
        elasticsearchProperties.readAlias(), filter.getQuery().length(), filter.getLocale());
    searchFilterValidator.validate(filter);
    Map<String, Object> params = new java.util.HashMap<>();
    params.put("query", filter.getQuery());
    params.put("locale", filter.getLocale());
    if (filter.getType() != null) {
      params.put("type", filter.getType());
    }
    if (filter.getCategory() != null) {
      params.put("category", filter.getCategory());
    }
    if (filter.getDate() != null) {
      params.put("date", filter.getDate());
    }
    if (filter.getSearchAfter() != null && !filter.getSearchAfter().isEmpty()) {
      params.put("search_after", filter.getSearchAfter());
      params.put("has_search_after", true);
    }
    // false (the default) makes the template pass a non-fuzzy highlight_query, so the
    // highlighter does not re-expand the fuzzy automaton per document per field.
    params.put("fuzzy_highlight", elasticsearchProperties.fuzzyHighlight());

    SearchTemplateQuery templateQuery = SearchTemplateQuery.builder()
        .withId(elasticsearchProperties.templateId())
        .withParams(params)
        .build();

    // Tags are computed once and shared by the timer and the counter so a latency
    // sample and its outcome can always be correlated.
    var script = QueryScript.of(filter.getQuery()).tag();
    var terms = QueryScript.termBucket(filter.getQuery());
    var locale = filter.getLocale() == null ? "unknown" : filter.getLocale();
    var sample = Timer.start(meterRegistry);

    SearchHits<ContentDocument> hits;
    try {
      hits = elasticsearchOperations.search(
          templateQuery, ContentDocument.class,
          IndexCoordinates.of(elasticsearchProperties.readAlias()));
    } catch (Exception e) {
      sample.stop(timer(locale, script, terms, "error"));
      log.error("Error during Elasticsearch search request", e);
      throw new ProxyException("Error during Elasticsearch search request", e);
    }
    sample.stop(timer(locale, script, terms, "ok"));
    recordOutcome(filter, locale, script, terms, hits.getTotalHits());

    List<SearchableEntity> items = hits.stream()
        .map(hit -> new SearchableEntity(
            hit.getContent().getDocumentId(),
            hit.getContent().getType(),
            hit.getContent().getTitle(),
            hit.getContent().getTags(),
            toHighlights(hit.getHighlightFields())))
        .collect(Collectors.toList());

    // Extract sort values from the last hit for the next-page cursor
    // Treat it as "no more pages" by returning null.
    List<Object> sortValues = null;
    if (!hits.isEmpty()) {
      var lastHit = hits.getSearchHits().getLast();
      List<Object> lastSortValues = lastHit.getSortValues();
      if (!hasMissingSortSentinel(lastSortValues)) {
        sortValues = lastSortValues;
      }
    }

    return new SearchResultHolder(new SearchResult(items, sortValues));
  }

  /**
   * Latency distribution. {@code publishPercentileHistogram} emits Prometheus buckets so
   * quantiles are computed server-side and aggregate correctly across replicas — client-side
   * percentiles are per-instance and cannot be merged.
   */
  private Timer timer(String locale, String script, String terms, String outcome) {
    return Timer.builder(DURATION)
        .description("Elasticsearch search-template round trip")
        .tag("locale", locale)
        .tag("script", script)
        .tag("terms", terms)
        .tag("outcome", outcome)
        .publishPercentileHistogram()
        .register(meterRegistry);
  }

  /**
   * Counts every query by script and whether it found anything, and logs the text of the ones
   * that found nothing.
   *
   * <p>Zero results is the one relevance failure detectable without click data: a synonym rule
   * that rewrites a query into a phrase no document contains, a fold that stops matching, a
   * stopword list that swallows a real term — all of them surface here first. The logged query
   * text is the input for extending the synonym dictionary, which otherwise has to be guessed
   * at. Only queries that returned nothing are logged, never successful ones.
   */
  private void recordOutcome(SearchFilter filter, String locale, String script, String terms,
      long totalHits) {
    boolean empty = totalHits == 0;
    Counter.builder(QUERIES)
        .description("Search queries by script and outcome")
        .tag("locale", locale)
        .tag("script", script)
        .tag("terms", terms)
        .tag("capitalised", Boolean.toString(QueryScript.isCapitalised(filter.getQuery())))
        .tag("empty", Boolean.toString(empty))
        .register(meterRegistry)
        .increment();

    if (empty) {
      // A government search query can carry personal data, so this must be aggregated to
      // queries seen from several distinct users before it is retained or reported.
      log.info("Search returned no results: locale={} script={} terms={} query=\"{}\"",
          locale, script, terms, filter.getQuery());
    }
  }

  private static boolean hasMissingSortSentinel(List<Object> sortValues) {
    if (sortValues == null) {
      return false;
    }
    return sortValues.stream().anyMatch(value ->
        value instanceof Long longValue
            && (longValue == Long.MIN_VALUE || longValue == Long.MAX_VALUE));
  }

  private Map<String, List<String>> toHighlights(Map<String, List<String>> raw) {
    if (raw.isEmpty()) {
      return null;
    }
    return raw.entrySet().stream()
        .collect(Collectors.toMap(
            e -> e.getKey().contains(".")
                ? e.getKey().substring(0, e.getKey().lastIndexOf('.'))
                : e.getKey(),
            Map.Entry::getValue));
  }
}
