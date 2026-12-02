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

package com.epam.digital.data.platform.search.controller;

import com.epam.digital.data.platform.search.service.ReindexService;
import com.epam.digital.data.platform.search.model.ReindexSummary;
import com.epam.digital.data.platform.search.model.ContentEvent;
import com.epam.digital.data.platform.search.model.EventType;
import com.epam.digital.data.platform.search.model.TagEvent;
import com.epam.digital.data.platform.search.service.IndexerService;
import com.epam.digital.data.platform.search.security.WebhookTokenInterceptor;
import com.epam.digital.data.platform.search.util.EventValidator;
import io.swagger.v3.oas.annotations.Hidden;
import java.util.Map;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Webhook endpoint that the Strapi-CMS document-service middleware POSTs
 * editorial events to. Gated by {@code search.indexer.enabled}; authenticated
 * by the {@code X-Search-Indexer-Token} interceptor (see
 * {@link WebhookTokenInterceptor}).
 * <p>
 * Hidden from OpenAPI because this is service-to-service plumbing, not a
 * public API.
 */
@Slf4j
@Hidden
@RestController
@RequestMapping("/_webhook")
@ConditionalOnProperty(value = "search.indexer.enabled", havingValue = "true")
public class SearchIndexerController {

  private final Map<EventType, Consumer<ContentEvent>> contentHandlers;
  private final Map<EventType, Consumer<TagEvent>> tagHandlers;
  private final ReindexService reindexService;

  public SearchIndexerController(IndexerService indexerService, ReindexService reindexService) {
    this.reindexService = reindexService;
    this.contentHandlers = Map.of(
        EventType.UPSERT, indexerService::upsert,
        EventType.DELETE, indexerService::delete
    );
    this.tagHandlers = Map.of(
        EventType.UPSERT, indexerService::applyTagUpsert,
        EventType.DELETE, indexerService::applyTagDelete
    );
  }

  @PostMapping("/strapi")
  public ResponseEntity<Void> onStrapiEvent(@RequestBody ContentEvent event) {
    EventValidator.validate(event);

    log.info("Processing {} for {} (event={}, locale={})",
        event.getEventType(), event.getDocumentId(), event.getEventId(), event.getLocale());

    contentHandlers.get(event.getEventType()).accept(event);
    return ResponseEntity.accepted().build();
  }

  @PostMapping("/strapi/tags")
  public ResponseEntity<Void> onStrapiTagEvent(@RequestBody TagEvent event) {
    EventValidator.validate(event);

    log.info("Processing tag {} for {} (event={}, locale={})",
        event.getEventType(), event.getTagId(), event.getEventId(), event.getLocale());

    tagHandlers.get(event.getEventType()).accept(event);
    return ResponseEntity.accepted().build();
  }

  @PostMapping("/reindex-all")
  public ResponseEntity<ReindexSummary> reindexAll() {
    log.info("Reindex all: webhook triggered");
    return ResponseEntity.ok(reindexService.reindexAll());
  }
}
