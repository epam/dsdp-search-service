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

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MarkdownConverterTest {

  @Test
  void markdownToPlainText_shouldReturnEmptyString_whenInputIsNull() {
    assertThat(MarkdownConverter.toPlainText(null)).isEmpty();
  }

  @Test
  void markdownToPlainText_shouldReturnEmptyString_whenInputIsBlank() {
    assertThat(MarkdownConverter.toPlainText("   ")).isEmpty();
  }

  @Test
  void markdownToPlainText_shouldPreserveHeadingCase() {
    String input = "## Ödənişi";
    String result = MarkdownConverter.toPlainText(input);
    assertThat(result).contains("Ödənişi").doesNotContain("ÖDƏNIŞI");
  }

  @Test
  void markdownToPlainText_shouldFlattenListItems() {
    String input = "- item one\n- item two\n- item three";
    String result = MarkdownConverter.toPlainText(input);
    assertThat(result).contains("item one").contains("item two")
      .contains("item three");
  }

  @Test
  void markdownToPlainText_shouldKeepInlineCodeText() {
    String input = "Use `myFunction()` to do something";
    String result = MarkdownConverter.toPlainText(input);
    assertThat(result).contains("myFunction");
  }

  @Test
  void markdownToPlainText_shouldKeepLinkText_butOmitHref() {
    String input = "[click here](https://example.com)";
    String result = MarkdownConverter.toPlainText(input);
    assertThat(result).contains("click here")
      .doesNotContain("https://example.com");
  }

  @Test
  void markdownToPlainText_shouldOmitImageAltText() {
    String input = "![alt text](image.png)";
    String result = MarkdownConverter.toPlainText(input);
    assertThat(result).doesNotContain("alt text").isEmpty();
  }

  @Test
  void markdownToPlainText_shouldPassThroughRawHtml() {
    String input = "<b>html</b>";
    String result = MarkdownConverter.toPlainText(input);
    assertThat(result).contains("html");
  }

  @Test
  void markdownToPlainText_shouldCollapseMultipleBlankLines() {
    String input = "line one\n\n\nline two";
    String result = MarkdownConverter.toPlainText(input);
    assertThat(result).contains("line one").contains("line two");
    // jsoup's text() collapses all whitespace to single spaces
    assertThat(result).doesNotContain("\n\n");
  }

  @Test
  void markdownToPlainText_shouldTrimLeadingAndTrailingWhitespace() {
    String input = "   text with spaces   ";
    String result = MarkdownConverter.toPlainText(input);
    assertThat(result).isEqualTo("text with spaces");
  }

  @Test
  void markdownToPlainText_shouldHandleComplexMarkdown() {
    String input =
      "# Heading\n\nSome **bold** and *italic* text.\n\n"
        + "- List item 1\n- List item 2\n\n"
        + "[Link](url) and `code`.";
    String result = MarkdownConverter.toPlainText(input);
    assertThat(result).contains("Heading").contains("bold")
      .contains("italic").contains("List item 1")
      .contains("List item 2").contains("Link").contains("code");
  }
}
