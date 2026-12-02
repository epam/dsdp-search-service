/*
 * Copyright 2025 EPAM Systems.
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

package com.epam.digital.data.platform.search.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param readAlias  alias searches go through; reindex moves it to the new concrete index.
 * @param writeAlias alias webhook upserts/deletes go through; moved together with the read alias.
 * @param fuzzyHighlight when {@code true} the highlighter expands the fuzzy clause, so typos are
 *                       marked too. Costs ~150 ms on a six-term query and grows with term count,
 *                       because the fuzzy automaton is re-expanded per document per field. Defaults
 *                       to {@code false}, which passes a non-fuzzy {@code highlight_query} to
 *                       Elasticsearch instead.
 */
@ConfigurationProperties(prefix = "elasticsearch")
public record ElasticsearchProperties(String readAlias, String writeAlias,
                                      String templateId, boolean fuzzyHighlight) {

}