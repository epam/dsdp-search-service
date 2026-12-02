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

package com.epam.digital.data.platform.search.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpHeaders.ACCEPT_LANGUAGE;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.epam.digital.data.platform.search.exception.ProxyException;
import com.epam.digital.data.platform.search.model.SearchFilter;
import com.epam.digital.data.platform.search.model.SearchResult;
import com.epam.digital.data.platform.search.model.SearchResultHolder;
import com.epam.digital.data.platform.search.model.SearchableEntity;
import com.epam.digital.data.platform.search.service.ISearchService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
class SearchControllerTest {

  @Autowired
  MockMvc mockMvc;

  @MockitoBean
  ISearchService searchService;

  @Test
  void shouldReturnFoundEntities() throws Exception {
    var entity = new SearchableEntity("serviceId", "service", "serviceTitle", List.of(), Map.of());
    when(searchService.search(any())).thenReturn(
        new SearchResultHolder(new SearchResult(List.of(entity), null)));

    mockMvc
        .perform(get("/api/search?query=test")
            .header(ACCEPT_LANGUAGE, "en"))
        .andExpectAll(
            status().isOk(),
            content().contentType(MediaType.APPLICATION_JSON),
            jsonPath("$.result.items[0].documentId", is("serviceId")),
            jsonPath("$.result.items[0].type", is("service")),
            jsonPath("$.result.items[0].title", is("serviceTitle")));
  }

  @Test
  void shouldPassQueryAndLocaleFromAcceptLanguageHeaderToService() throws Exception {
    when(searchService.search(any())).thenReturn(
        new SearchResultHolder(new SearchResult(List.of(), null)));

    mockMvc
        .perform(get("/api/search?query=test")
            .header(ACCEPT_LANGUAGE, "uk"))
        .andExpect(status().isOk());

    ArgumentCaptor<SearchFilter> captor = ArgumentCaptor.forClass(SearchFilter.class);
    verify(searchService).search(captor.capture());
    assertThat(captor.getValue().getQuery()).isEqualTo("test");
    assertThat(captor.getValue().getLocale()).isEqualTo("uk");
  }

  @Test
  void internalServerErrorIfSearchServiceFails() throws Exception {
    when(searchService.search(any())).thenThrow(new ProxyException("Search failed"));

    mockMvc
        .perform(get("/api/search?query=test")
            .header(ACCEPT_LANGUAGE, "en"))
        .andExpectAll(
            status().is5xxServerError(),
            content().contentType(MediaType.APPLICATION_JSON));
  }

  @Test
  void badRequestForShortQuery() throws Exception {
    mockMvc
        .perform(get("/api/search?query=te")
            .header(ACCEPT_LANGUAGE, "en"))
        .andExpectAll(
            status().isBadRequest(),
            content().contentType(MediaType.APPLICATION_JSON));
  }
}
