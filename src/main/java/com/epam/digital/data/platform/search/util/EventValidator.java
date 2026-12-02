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

import com.epam.digital.data.platform.search.model.ContentEvent;
import com.epam.digital.data.platform.search.model.EventType;
import com.epam.digital.data.platform.search.model.TagEvent;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Structural validation of the webhook payloads before they reach the indexer.
 * Violations surface as HTTP 400 so the producer's retry loop does not replay
 * malformed events.
 */
public final class EventValidator {

  private static final int SUPPORTED_SCHEMA_VERSION = 1;
  private static final Set<String> SUPPORTED_TYPES = Set.of("service", "guide", "news");

  private EventValidator() {
  }

  public static void validate(ContentEvent event) {
    if (event == null) {
      throw badRequest("empty payload");
    }
    validateEnvelope(event.getSchemaVersion(), event.getEventType());
    if (event.getDocumentId() == null || event.getDocumentId().isBlank()) {
      throw badRequest("documentId is required");
    }
    if (event.getType() == null || !SUPPORTED_TYPES.contains(event.getType())) {
      throw badRequest("Unsupported type '" + event.getType() + "' (supported: " + SUPPORTED_TYPES + ")");
    }
    if (event.getEventType() == EventType.UPSERT && event.getPayload() == null) {
      throw badRequest("payload is required for UPSERT events");
    }
  }

  public static void validate(TagEvent event) {
    if (event == null) {
      throw badRequest("empty payload");
    }
    validateEnvelope(event.getSchemaVersion(), event.getEventType());
    if (event.getTagId() == null || event.getTagId().isBlank()) {
      throw badRequest("tagId is required");
    }
  }

  private static void validateEnvelope(int schemaVersion, EventType eventType) {
    if (schemaVersion != SUPPORTED_SCHEMA_VERSION) {
      throw badRequest("Unsupported schemaVersion " + schemaVersion
          + " (supported: " + SUPPORTED_SCHEMA_VERSION + ")");
    }
    if (eventType == null) {
      throw badRequest("eventType is required");
    }
  }

  private static ResponseStatusException badRequest(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
