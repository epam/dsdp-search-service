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

package com.epam.digital.data.platform.search.security;

import com.epam.digital.data.platform.search.config.WebhookSecurityProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.security.MessageDigest;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Validates the {@code X-Search-Indexer-Token} header against the configured shared secret on every
 * {@code /_webhook/**} request.
 * <p>
 * Why a HandlerInterceptor (over a servlet Filter): {@code preHandle} runs after handler mapping
 * but before Spring MVC resolves {@code @RequestBody}, so the check still rejects unauthenticated
 * callers before Jackson deserializes attacker-controlled input — without the servlet-layer
 * plumbing of an {@code OncePerRequestFilter}.
 * <p>
 * Why constant-time equals: a naive {@code String.equals} short-circuits on the first mismatched
 * byte, leaking the prefix length of the expected token via timing. {@link MessageDigest#isEqual}
 * does a length-independent compare.
 */
@Slf4j
public class WebhookTokenInterceptor implements HandlerInterceptor {

  public static final String HEADER = "X-Search-Indexer-Token";

  private final byte[] expectedToken;

  public WebhookTokenInterceptor(WebhookSecurityProperties properties) {
    String configured = properties.token();
    if (configured == null || configured.isBlank()) {
      throw new IllegalStateException(
          "search.indexer.webhook.token must be set when search.indexer.enabled=true");
    }
    this.expectedToken = configured.getBytes(StandardCharsets.UTF_8);
  }

  @Override
  public boolean preHandle(
      HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull Object handler)
      throws IOException {

    String provided = request.getHeader(HEADER);
    if (provided != null && MessageDigest.isEqual(
        provided.getBytes(StandardCharsets.UTF_8), expectedToken)) {
      return true;
    }

    log.warn("Rejected webhook request: missing or invalid {} header", HEADER);
    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.getWriter().write("{\"status\":401,\"error\":\"unauthorized\"}");
    return false;
  }
}
