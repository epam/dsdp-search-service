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

package com.epam.digital.data.platform.search.exception;

import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.epam.digital.data.platform.search.service.ISearchService;
import com.epam.digital.data.platform.search.service.TraceService;
import org.junit.jupiter.api.Test;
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
class ApplicationExceptionHandlerTest {

  @Autowired
  MockMvc mockMvc;

  @MockitoBean
  ISearchService searchService;

  @MockitoBean
  TraceService traceService;

  @Test
  void handleRequestValidationException_shouldReturnBadRequest() throws Exception {
    when(traceService.getRequestId()).thenReturn("trace-123");
    when(searchService.search(org.mockito.ArgumentMatchers.any()))
        .thenThrow(new RequestValidationException("Invalid date format"));

    mockMvc
        .perform(get("/api/search?query=test")
            .header("Accept-Language", "en"))
        .andExpectAll(
            status().isBadRequest(),
            content().contentType(MediaType.APPLICATION_JSON),
            jsonPath("$.traceId", is("trace-123")),
            jsonPath("$.code", is("400 BAD_REQUEST")),
            jsonPath("$.message", is("Invalid date format")),
            jsonPath("$.messageKey", is("Bad request exception")));
  }

  @Test
  void handleRequestValidationException_shouldIncludeExceptionMessageInResponse()
      throws Exception {
    when(traceService.getRequestId()).thenReturn("trace-custom");
    String customMessage = "Custom validation error message";
    when(searchService.search(org.mockito.ArgumentMatchers.any()))
        .thenThrow(new RequestValidationException(customMessage));

    mockMvc
        .perform(get("/api/search?query=test")
            .header("Accept-Language", "en"))
        .andExpectAll(
            status().isBadRequest(),
            jsonPath("$.message", is(customMessage)));
  }

  @Test
  void handleProxyException_shouldReturnInternalServerError() throws Exception {
    when(traceService.getRequestId()).thenReturn("trace-456");
    when(searchService.search(org.mockito.ArgumentMatchers.any()))
        .thenThrow(new ProxyException("Elasticsearch connection failed"));

    mockMvc
        .perform(get("/api/search?query=test")
            .header("Accept-Language", "en"))
        .andExpectAll(
            status().isInternalServerError(),
            content().contentType(MediaType.APPLICATION_JSON),
            jsonPath("$.traceId", is("trace-456")),
            jsonPath("$.code", is("500 INTERNAL_SERVER_ERROR")),
            jsonPath("$.message", is("Proxy exception")),
            jsonPath("$.messageKey", is("Proxy exception")));
  }

  @Test
  void handleProxyException_withCause_shouldReturnInternalServerError() throws Exception {
    when(traceService.getRequestId()).thenReturn("trace-cause");
    when(searchService.search(org.mockito.ArgumentMatchers.any()))
        .thenThrow(new ProxyException("Service unavailable", new RuntimeException("Root cause")));

    mockMvc
        .perform(get("/api/search?query=test")
            .header("Accept-Language", "en"))
        .andExpectAll(
            status().isInternalServerError(),
            jsonPath("$.code", is("500 INTERNAL_SERVER_ERROR")));
  }

}
