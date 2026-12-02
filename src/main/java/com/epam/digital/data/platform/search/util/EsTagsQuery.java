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

public final class EsTagsQuery {

  private EsTagsQuery() {
  }

  private static final String REBUILD_TAGS =
      "def flat = new ArrayList();"
          + " for (def ref : ctx._source.tagRefs) {"
          + "   if (ref.synonyms != null) { flat.addAll(ref.synonyms); }"
          + " }"
          + " ctx._source.tags = flat;";
  /**
   * Remove this tag from a matched document, then rebuild {@code tags}.
   */
  public static final String DELETE_TAGS = "if (ctx._source.tagRefs != null) {"
      + "   ctx._source.tagRefs.removeIf(ref -> params.tagId.equals(ref.id));"
      + REBUILD_TAGS
      + " }";
  /**
   * Replace (or add) this tag's synonyms on a matched document, then rebuild {@code tags}.
   */
  public static final String UPSERT_TAGS =
      "if (ctx._source.tagRefs == null) { ctx._source.tagRefs = new ArrayList(); }"
          + " boolean found = false;"
          + " for (def ref : ctx._source.tagRefs) {"
          + "   if (params.tagId.equals(ref.id)) { ref.synonyms = params.synonyms; found = true; }"
          + " }" + " if (!found) {"
          + "   def r = new HashMap(); r.put('id', params.tagId); r.put('synonyms', params.synonyms);"
          + "   ctx._source.tagRefs.add(r);" + " }"
          + REBUILD_TAGS;
}
