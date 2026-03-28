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

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.util.List;
import java.util.Map;

import static org.springframework.http.HttpHeaders.ACCEPT_LANGUAGE;

import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
class SearchControllerTest {

  @Autowired
  MockMvc mockMvc;
  @MockBean
  HttpClient httpClient;

  @Test
  void shouldFindServices() throws Exception {
    var response = mock(HttpResponse.class);
    when(httpClient.send(any(), any())).thenReturn(response);
    when(response.statusCode()).thenReturn(200);
    when(response.body()).thenReturn("{\"result\":" +
        "{\"services\":[{\"documentId\":\"serviceId\",\"title\":\"serviceTitle\"}]," +
        "\"guides\":[{\"documentId\":\"guideId\",\"title\":\"guideTitle\"}]," +
        "\"news\":[{\"documentId\":\"newsId\",\"title\":\"newsTitle\"}]}}");
    when(response.headers()).thenReturn(HttpHeaders.of(
        Map.of("Content-Type", List.of(MediaType.APPLICATION_JSON.getType())),
        (name, value) -> true
    ));

    mockMvc
        .perform(get("/api/search?query=test")
            .header(ACCEPT_LANGUAGE, "en"))
        .andExpectAll(
            status().isOk(),
            content().contentType(MediaType.APPLICATION_JSON),
            jsonPath("$.result.services[0].title", is("serviceTitle")),
            jsonPath("$.result.guides[0].title", is("guideTitle")),
            jsonPath("$.result.news[0].title", is("newsTitle")));
  }

  @Test
  void internalServerErrorIfProxyResponseIsUnparsable() throws Exception {
    var response = mock(HttpResponse.class);
    when(httpClient.send(any(), any())).thenReturn(response);
    when(response.statusCode()).thenReturn(200);
    when(response.body()).thenReturn("[{\"wrong_key\":\"wrong_value\"}]");
    when(response.headers()).thenReturn(HttpHeaders.of(
        Map.of("Content-Type", List.of(MediaType.APPLICATION_JSON.getType())),
        (name, value) -> true
    ));

    mockMvc
        .perform(get("/api/search?query=test")
            .header(ACCEPT_LANGUAGE, "en"))
        .andExpectAll(
            status().is5xxServerError(),
            content().contentType(MediaType.APPLICATION_JSON));
  }

  @Test
  void internalServerErrorIfProxyResponseIsNot2xx() throws Exception {
    var response = mock(HttpResponse.class);
    when(httpClient.send(any(), any())).thenReturn(response);
    when(response.statusCode()).thenReturn(500);
    when(response.headers()).thenReturn(HttpHeaders.of(Map.of(), (name, value) -> true));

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

  @Test
  void internalServerErrorIfTargetServerUnavailable() throws Exception {
    when(httpClient.send(any(), any())).thenThrow(HttpTimeoutException.class);
    mockMvc
        .perform(get("/api/search?query=test")
            .header(ACCEPT_LANGUAGE, "en"))
        .andExpectAll(
            status().is5xxServerError(),
            content().contentType(MediaType.APPLICATION_JSON));
  }

  @Test
  void internalServerErrorIfApplicationStopped() throws Exception {
    when(httpClient.send(any(), any())).thenThrow(InterruptedException.class);
    mockMvc
        .perform(get("/api/search?query=test")
            .header(ACCEPT_LANGUAGE, "en"))
        .andExpectAll(
            status().is5xxServerError(),
            content().contentType(MediaType.APPLICATION_JSON));
  }

  @Test
  void shouldAcceptLocaleFromAcceptLanguageHeader() throws Exception {
    var response = mock(HttpResponse.class);
    when(httpClient.send(any(), any())).thenReturn(response);
    when(response.statusCode()).thenReturn(200);
    when(response.body()).thenReturn("{}");
    when(response.headers()).thenReturn(HttpHeaders.of(Map.of(), (name, value) -> true));

    mockMvc
        .perform(get("/api/search?query=test")
            .header(ACCEPT_LANGUAGE, "en"))
        .andExpect(status().isOk());
  }
}
