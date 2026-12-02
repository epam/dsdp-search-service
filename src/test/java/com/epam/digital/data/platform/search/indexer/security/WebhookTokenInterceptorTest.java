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

package com.epam.digital.data.platform.search.indexer.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.epam.digital.data.platform.search.config.WebhookSecurityProperties;
import com.epam.digital.data.platform.search.security.WebhookTokenInterceptor;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class WebhookTokenInterceptorTest {

  private static final String SECRET = "the-correct-and-rather-long-secret-token";

  private WebhookTokenInterceptor newInterceptor() {
    return new WebhookTokenInterceptor(new WebhookSecurityProperties(SECRET));
  }

  @Test
  void rejectsMissingHeaderWith401() throws Exception {
    var request = new MockHttpServletRequest("POST", "/_webhook/strapi");
    var response = new MockHttpServletResponse();

    boolean proceed = newInterceptor().preHandle(request, response, new Object());

    assertThat(proceed).isFalse();
    assertThat(response.getStatus()).isEqualTo(401);
    assertThat(response.getContentAsString()).contains("unauthorized");
  }

  @Test
  void rejectsWrongHeaderWith401() throws Exception {
    var request = new MockHttpServletRequest("POST", "/_webhook/strapi");
    request.addHeader("X-Search-Indexer-Token", "not-the-secret");
    var response = new MockHttpServletResponse();

    boolean proceed = newInterceptor().preHandle(request, response, new Object());

    assertThat(proceed).isFalse();
    assertThat(response.getStatus()).isEqualTo(401);
  }

  @Test
  void acceptsCorrectHeader() throws Exception {
    var request = new MockHttpServletRequest("POST", "/_webhook/strapi");
    request.addHeader("X-Search-Indexer-Token", SECRET);
    var response = new MockHttpServletResponse();

    boolean proceed = newInterceptor().preHandle(request, response, new Object());

    assertThat(proceed).isTrue();
    assertThat(response.getStatus()).isEqualTo(200);
  }

  @Test
  void rejectsCloseButNotEqualToken() throws Exception {
    var request = new MockHttpServletRequest("POST", "/_webhook/strapi");
    request.addHeader("X-Search-Indexer-Token", SECRET + "x");
    var response = new MockHttpServletResponse();

    boolean proceed = newInterceptor().preHandle(request, response, new Object());

    assertThat(proceed).isFalse();
    assertThat(response.getStatus()).isEqualTo(401);
  }

  @Test
  void refusesToConstructWithEmptySecret() {
    assertThatThrownBy(() -> new WebhookTokenInterceptor(new WebhookSecurityProperties("")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("must be set");

    assertThatThrownBy(() -> new WebhookTokenInterceptor(new WebhookSecurityProperties(null)))
        .isInstanceOf(IllegalStateException.class);
  }
}
