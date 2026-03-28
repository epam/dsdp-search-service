/*
 * Copyright 2025 EPAM Systems.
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

package com.epam.digital.data.platform.search.service;

import com.epam.digital.data.platform.search.config.StrapiProperties;
import com.epam.digital.data.platform.search.exception.ProxyException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

@Slf4j
@Service
@RequiredArgsConstructor
public class StrapiProxyService {

  private static final String FAILED_TO_PROCESS_RESPONSE = "Failed to process response";

  private final HttpClient httpClient;
  private final StrapiProperties strapiProperties;

  public ResponseEntity<String> forwardRequest(
      String body,
      HttpHeaders headers,
      HttpMethod method,
      String path) {
    try {
      HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
          .uri(buildTargetURI(path))
          .method(
              method.name(),
              body != null ?
                  HttpRequest.BodyPublishers.ofString(body) :
                  HttpRequest.BodyPublishers.noBody()
          );

      // Copy headers (excluding HOST, CONTENT_LENGTH, CONNECTION)
      headers.forEach((key, values) -> {
        if (!HttpHeaders.HOST.equalsIgnoreCase(key) &&
            !HttpHeaders.CONTENT_LENGTH.equalsIgnoreCase(key) &&
            !HttpHeaders.CONNECTION.equalsIgnoreCase(key)) {
          values.forEach(value -> requestBuilder.header(key, value));
        }
      });

      HttpResponse<String> response = httpClient.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString());

      return processResponse(response);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      log.error(FAILED_TO_PROCESS_RESPONSE, e);
      throw new ProxyException(FAILED_TO_PROCESS_RESPONSE, e);
    } catch (Exception e) {
      log.error(FAILED_TO_PROCESS_RESPONSE, e);
      throw new ProxyException(FAILED_TO_PROCESS_RESPONSE, e);
    }
  }

  private URI buildTargetURI(String path) {
    log.debug("Original path: {}", path);

    String sanitizedPath = UriUtils.decode(path, StandardCharsets.UTF_8);

    // Build the full URL with proper encoding of query parameters
    String baseUrl = strapiProperties.baseUrl();
    if (baseUrl.endsWith("/")) {
      baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
    }

    // Check if the original path contains query parameters
    int queryIndex = sanitizedPath.indexOf('?');
    String queryPart = "";
    String pathPart = sanitizedPath;
    if (queryIndex != -1) {
      queryPart = sanitizedPath.substring(queryIndex + 1);
      pathPart = sanitizedPath.substring(0, queryIndex);
    }

    return UriComponentsBuilder
        .fromUriString(baseUrl)
        .path(pathPart)
        .query(queryPart.length() > 1 ? queryPart : null)
        .build()
        .encode()
        .toUri();
  }

  private ResponseEntity<String> processResponse(HttpResponse<String> response) {
    // Convert response headers
    HttpHeaders responseHeaders = new HttpHeaders();
    response.headers().map().forEach((key, values) ->
        values.forEach(value -> responseHeaders.add(key, value))
    );

    String responseBody = response.body();

    return new ResponseEntity<>(responseBody, responseHeaders, HttpStatus.valueOf(response.statusCode()));
  }
}
