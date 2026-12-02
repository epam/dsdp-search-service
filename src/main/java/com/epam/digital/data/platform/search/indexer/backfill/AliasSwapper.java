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
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import co.elastic.clients.elasticsearch.indices.GetAliasResponse;
import co.elastic.clients.elasticsearch.indices.update_aliases.Action;
import com.epam.digital.data.platform.search.config.ElasticsearchProperties;
import com.epam.digital.data.platform.search.exception.ProxyException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Manages Elasticsearch index aliases for atomic read/write pointer swaps.
 * <p>
 * Used during reindex to create new indices and atomically move read/write aliases to enable
 * zero-downtime index rotation.
 */
@Slf4j
@Component
@ConditionalOnProperty(value = "search.indexer.enabled", havingValue = "true")
@RequiredArgsConstructor
public class AliasSwapper {

  private static final Pattern VERSION_PATTERN = Pattern.compile("^(.*)-v(\\d+)$");
  private static final String READ_ALIAS_SUFFIX = "-read-idx";
  private final ElasticsearchClient elasticsearchClient;
  private final ElasticsearchProperties elasticsearchProperties;

  /**
   * Resolves an alias to its concrete backing index name.
   *
   * @param alias the alias to resolve
   * @return the concrete index name, or empty if the alias does not exist
   * @throws ProxyException if a non-404 error occurs
   */
  public Optional<String> resolveConcreteIndex(String alias) {
    try {
      GetAliasResponse response = elasticsearchClient.indices().getAlias(g -> g.name(alias));
      return response.aliases().keySet().stream().sorted().findFirst();
    } catch (ElasticsearchException ex) {
      if (ex.status() == 404) {
        return Optional.empty();
      }
      throw new ProxyException("Failed to resolve alias " + alias, ex);
    } catch (Exception ex) {
      throw new ProxyException("Failed to resolve alias " + alias, ex);
    }
  }

  /**
   * Computes the next version of an index name based on the current concrete index.
   * <p>
   * The base name is the read alias with its {@code -read-idx} suffix stripped (the alias is used
   * verbatim when the suffix is absent). Three cases:
   * <ul>
   *   <li>{@code currentConcrete} matches {@code ^(.*)-v(\d+)$} → same prefix, version + 1</li>
   *   <li>{@code currentConcrete} has no {@code -vN} suffix (first migration on an env
   *       bootstrapped by {@code elasticsearch-bootstrap.sh}) → {@code <base>-v2}</li>
   *   <li>no concrete index behind the alias → {@code <base>-v1}</li>
   * </ul>
   *
   * @param readAlias       the read alias (e.g., {@code content-read-idx})
   * @param currentConcrete the current concrete index, or null
   * @return the next index name (e.g., {@code content-v2})
   */
  public static String nextIndexName(String readAlias, String currentConcrete) {
    String base = readAlias.endsWith(READ_ALIAS_SUFFIX)
        ? readAlias.substring(0, readAlias.length() - READ_ALIAS_SUFFIX.length())
        : readAlias;

    if (currentConcrete == null) {
      return base + "-v1";
    }

    Matcher m = VERSION_PATTERN.matcher(currentConcrete);
    if (m.matches()) {
      int version = Integer.parseInt(m.group(2)) + 1;
      return m.group(1) + "-v" + version;
    }

    return base + "-v2";
  }

  /**
   * Moves the write alias from the old index to the new index atomically.
   *
   * @param newIndex the new index to write to
   * @param oldIndex the previous write index, or null if there was none
   * @throws ProxyException if the alias update fails
   */
  public void pointWriteAlias(String newIndex, String oldIndex) {
    String writeAlias = elasticsearchProperties.writeAlias();
    try {
      elasticsearchClient.indices()
          .updateAliases(u -> u.actions(moveActions(writeAlias, newIndex, oldIndex, true)));
      log.debug("Write alias {} moved from {} to {}", writeAlias, oldIndex, newIndex);
    } catch (Exception ex) {
      throw new ProxyException("Failed to update write alias " + writeAlias, ex);
    }
  }

  /**
   * Moves the read alias from the old index to the new index atomically.
   *
   * @param newIndex the new index to read from
   * @param oldIndex the previous read index, or null if there was none
   * @throws ProxyException if the alias update fails
   */
  public void pointReadAlias(String newIndex, String oldIndex) {
    String readAlias = elasticsearchProperties.readAlias();
    try {
      elasticsearchClient.indices()
          .updateAliases(u -> u.actions(moveActions(readAlias, newIndex, oldIndex, false)));
      log.debug("Read alias {} moved from {} to {}", readAlias, oldIndex, newIndex);
    } catch (Exception ex) {
      throw new ProxyException("Failed to update read alias " + readAlias, ex);
    }
  }

  /**
   * Removes the write alias from an index (used during rollback).
   *
   * @param index the index to remove the alias from
   * @throws ProxyException if the update fails
   */
  public void removeWriteAlias(String index) {
    String writeAlias = elasticsearchProperties.writeAlias();
    try {
      elasticsearchClient.indices().updateAliases(u -> u.actions(
          Action.of(a -> a.remove(r -> r.index(index).alias(writeAlias)))));
      log.debug("Write alias {} removed from {}", writeAlias, index);
    } catch (Exception ex) {
      throw new ProxyException("Failed to remove write alias " + writeAlias, ex);
    }
  }

  /**
   * Remove-from-old (when present) and add-to-new, applied in one atomic {@code _aliases} call.
   */
  private static List<Action> moveActions(String alias, String newIndex, String oldIndex,
      boolean writeIndex) {
    List<Action> actions = new ArrayList<>(2);
    if (oldIndex != null) {
      actions.add(Action.of(a -> a.remove(r -> r.index(oldIndex).alias(alias))));
    }
    actions.add(Action.of(a -> a.add(ad -> ad.index(newIndex).alias(alias)
        .isWriteIndex(writeIndex))));
    return actions;
  }
}
