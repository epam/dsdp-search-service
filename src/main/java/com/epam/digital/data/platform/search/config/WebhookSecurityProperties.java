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

package com.epam.digital.data.platform.search.config;

import com.epam.digital.data.platform.search.security.WebhookTokenInterceptor;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Shared-secret config for the Strapi-CMS → search-service webhook.
 * The token is matched against the {@code X-Search-Indexer-Token} request
 * header by {@link WebhookTokenInterceptor}.
 * Compared with constant-time equals; the indexer will refuse to start if the
 * token is missing while {@code search.indexer.enabled} is {@code true}.
 */
@ConfigurationProperties(prefix = "search.indexer.webhook")
public record WebhookSecurityProperties(String token) {}
