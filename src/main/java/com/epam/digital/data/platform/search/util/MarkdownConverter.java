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

package com.epam.digital.data.platform.search.util;

import com.epam.digital.data.platform.search.cms.dto.CmsContentEntity;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

/**
 * Utility class to convert markdown to plain text.
 *
 * <p>Pipeline: markdown → HTML (via commonmark, raw HTML passthrough) →
 * text (via jsoup, images dropped, whitespace collapsed).
 */
public final class MarkdownConverter {

  private static final Parser PARSER = Parser.builder().build();
  private static final HtmlRenderer RENDERER = HtmlRenderer.builder().escapeHtml(false).build();

  private MarkdownConverter() {
  }

  public static String toPlainText(String markdown) {
    if (StringUtils.isBlank(markdown)) {
      return "";
    }

    Node document = PARSER.parse(markdown);
    String html = RENDERER.render(document);

    Document doc = Jsoup.parse(html);
    doc.select("img").remove();

    return doc.text().trim();
  }

  /**
   * Extracts content from entity by walking the contentPath in attributes map.
   *
   * <p>Splits contentField on dot and walks the map path. Each
   * intermediate must be a Map; leaf must be a String. Returns empty string if path is missing, if
   * any intermediate is not a Map, if the leaf is not a String, or if the leaf is null.
   */
  public static String extractContent(CmsContentEntity entity, String contentField) {
    Map<String, Object> attributes = entity.getAttributes();
    if (attributes == null) {
      return "";
    }

    String[] path = contentField.split("\\.");
    Object current = attributes;

    for (String key : path) {
      if (!(current instanceof Map)) {
        return "";
      }

      Map<String, Object> map = (Map<String, Object>) current;
      current = map.get(key);

      if (current == null) {
        return "";
      }
    }

    if (!(current instanceof String)) {
      return "";
    }

    return toPlainText((String) current);
  }

}
