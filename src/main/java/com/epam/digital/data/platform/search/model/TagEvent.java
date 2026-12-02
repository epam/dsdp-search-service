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
 * Tag-only event emitted by the Strapi-CMS document-service middleware when a
 * tag is renamed, has its synonyms changed, or is deleted. The contract is
 * defined on the producer side as {@code TagEventDto}
 * (frontend/strapi-cms/src/middlewares/search-indexer/es-document.ts); keep this
 * DTO in sync with that file.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class TagEvent {

  private String eventId;
  private EventType eventType;
  private Instant occurredAt;
  private long occurredAtMillis;
  private int schemaVersion;
  private String tagId;
  private String locale;
  private List<String> synonyms;
}
