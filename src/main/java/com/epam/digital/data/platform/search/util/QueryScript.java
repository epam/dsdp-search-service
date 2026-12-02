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

/**
 * Classifies a search query by the script the user typed it in.
 *
 * <p>Used as a metric tag, because the analysis chain treats these classes completely
 * differently and each is served by a separate mechanism: Cyrillic only works through
 * {@code russian_char_filter} plus the synonym dictionary, diacritic-free Azerbaijani only
 * through the phonetic folds. A zero-result rate broken down this way is what tells us which
 * of those mechanisms is actually earning its keep in production — something no offline
 * benchmark can answer, since it depends on what users really type.
 *
 * <p>Deliberately coarse. It is a low-cardinality metric dimension, not a language detector.
 */
public final class QueryScript {

  /** Metric tag values. Keep the set small — every value multiplies the time series. */
  public enum Script {
    /** Contains Cyrillic: reaches content only via synonyms/transliteration. */
    CYRILLIC("cyrillic"),
    /** Azerbaijani-specific letters (ə ş ç ğ ı ö ü x İ) present. */
    AZ_DIACRITIC("az-diacritic"),
    /** Plain ASCII letters only: either English, or Azerbaijani typed without diacritics. */
    LATIN_PLAIN("latin-plain"),
    /** No letters at all — digits, punctuation, emoji. */
    NON_ALPHA("non-alpha");

    private final String tag;

    Script(String tag) {
      this.tag = tag;
    }

    public String tag() {
      return tag;
    }
  }

  private static final String AZ_LETTERS = "əƏşŞçÇğĞıİöÖüÜ";

  private QueryScript() {
  }

  /** Never throws and never returns null, so it is always safe on a metric path. */
  public static Script of(String query) {
    if (query == null || query.isBlank()) {
      return Script.NON_ALPHA;
    }
    boolean letter = false;
    boolean azDiacritic = false;
    for (int i = 0; i < query.length(); i++) {
      char c = query.charAt(i);
      if (Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CYRILLIC) {
        return Script.CYRILLIC;               // decisive: no need to look further
      }
      if (Character.isLetter(c)) {
        letter = true;
        if (AZ_LETTERS.indexOf(c) >= 0) {
          azDiacritic = true;
        }
      }
    }
    if (!letter) {
      return Script.NON_ALPHA;
    }
    return azDiacritic ? Script.AZ_DIACRITIC : Script.LATIN_PLAIN;
  }

  /**
   * Whether the query looks capitalised, which is what a phone's auto-capitalisation or a
   * stuck caps-lock produces. Tracked separately because a capitalised digraph ({@code Kh},
   * {@code KH}, {@code W}) used to bypass the phonetic folds entirely, and the failure was
   * invisible until it was measured.
   */
  public static boolean isCapitalised(String query) {
    if (query == null || query.isBlank()) {
      return false;
    }
    for (int i = 0; i < query.length(); i++) {
      if (Character.isUpperCase(query.charAt(i))) {
        return true;
      }
    }
    return false;
  }

  /** Whitespace-separated term count, clamped so it stays a low-cardinality metric tag. */
  public static String termBucket(String query) {
    if (query == null || query.isBlank()) {
      return "0";
    }
    int terms = query.trim().split("\\s+").length;
    if (terms >= 6) {
      return "6+";                            // where fuzzy+highlight cost grows sharply
    }
    return Integer.toString(terms);
  }
}
