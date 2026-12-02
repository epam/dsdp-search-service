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

package com.epam.digital.data.platform.search.cms.dto;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class CmsContentEntity {

  private String documentId;
  private Long id;
  private String title;
  private String description;
  private String createdAt;
  private String updatedAt;
  private String publishedAt;
  private String locale;
  private List<CmsCategoryDto> categories;
  private List<CmsTagDto> tags;

  /**
   * The ES {@code content} source field is configured per type
   * ({@code search.indexer.reindex.types.<name>.content-field}), so it
   * cannot be a typed property; this is the only reason the catch-all
   * exists — every other field is typed.
   */
  @JsonAnySetter
  private Map<String, Object> attributes = new HashMap<>();

  @JsonAnyGetter
  public Map<String, Object> getAttributes() {
    return attributes;
  }

}
