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

import com.epam.digital.data.platform.search.exception.ProxyException;
import com.epam.digital.data.platform.search.model.SearchResultHolder;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;

@Slf4j
@Service
@RequiredArgsConstructor
public class SearchService {

  private static final String PATH = "/api/search";

  private final StrapiProxyService proxyService;
  private final ObjectMapper objectMapper;

  public SearchResultHolder search(String query, String locale) {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    Map<String, List<String>> queryParams = getQueryParams(query, locale);
    String path = buildPathWithQueryParams(new LinkedMultiValueMap<>(queryParams));

    ResponseEntity<String> response = proxyService.forwardRequest("", headers, HttpMethod.GET, path);
    if (!response.getStatusCode().is2xxSuccessful()) {
      log.error("Error during search request to Strapi. Response: {}", response);
      throw new ProxyException("Error during search request to Strapi");
    }
    return extractHolder(response);
  }

  private static Map<String, List<String>> getQueryParams(String query, String locale) {
    return Map.of("query", List.of(query), "locale", List.of(locale));
  }

  private SearchResultHolder extractHolder(ResponseEntity<String> response) {
    try {
      return objectMapper.readValue(response.getBody(), new TypeReference<>() {});
    } catch (JsonProcessingException e) {
      throw new ProxyException("Failed to parse Strapi response", e);
    }
  }

  private String buildPathWithQueryParams(MultiValueMap<String, String> params) {
    UriComponentsBuilder builder = UriComponentsBuilder.fromPath(PATH);
    params.forEach((key, values) -> values.forEach(value -> builder.queryParam(key, value)));

    return builder.build().toUriString();
  }
}
