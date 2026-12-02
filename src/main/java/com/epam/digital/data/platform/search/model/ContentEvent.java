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

package com.epam.digital.data.platform.search.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Envelope received on the cms-content-event-topic. The contract is defined on the Strapi-CMS
 * producer side as {@code EsDocumentDto}
 * (frontend/strapi-cms/src/middlewares/search-indexer/es-document.ts); keep this DTO in sync with
 * that file. Forward compatibility is preserved by
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ContentEvent {

  private String eventId;
  private EventType eventType;
  private Instant occurredAt;
  private long occurredAtMillis;
  private int schemaVersion;
  private String type;
  private String documentId;
  private String locale;
  private Payload payload;

  @Data
  @NoArgsConstructor
  @AllArgsConstructor
  @JsonIgnoreProperties(ignoreUnknown = true)
  public static class Payload {
    private String title;
    private String summary;
    private String content;
    private List<String> tags;
    private List<TagRef> tagRefs;
    private List<String> categories;
    private String createdAt;
    private String updatedAt;
    private String publishedAt;
  }

  @Data
  @NoArgsConstructor
  @AllArgsConstructor
  @JsonIgnoreProperties(ignoreUnknown = true)
  public static class TagRef {

    private String id;
    private List<String> synonyms;
  }
}
