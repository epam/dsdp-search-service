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

import co.elastic.clients.transport.rest5_client.low_level.Rest5ClientBuilder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.apache.hc.client5.http.impl.nio.PoolingAsyncClientConnectionManagerBuilder;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpHeaders;
import org.apache.hc.core5.http.message.BasicHeader;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.elasticsearch.autoconfigure.Rest5ClientBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Sends Basic credentials preemptively on every Elasticsearch request. Setting the
 * {@code Authorization} header as a default header is the approach Elastic <a
 * href="https://www.elastic.co/docs/reference/elasticsearch/clients/java/transport/rest5-client/config/basic_authentication">documents</a>
 * for the Rest5.
 */
@Configuration
public class ElasticsearchAuthConfig {

  @Bean
  public Rest5ClientBuilderCustomizer preemptiveBasicAuthElasticsearchClientCustomizer(
      @Value("${spring.elasticsearch.username:}") String username,
      @Value("${spring.elasticsearch.password:}") String password) {
    return new Rest5ClientBuilderCustomizer() {
      @Override
      public void customize(@NonNull Rest5ClientBuilder builder) {
        if (username.isBlank()) {
          return;
        }
        var token = Base64.getEncoder()
            .encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
        builder.setDefaultHeaders(new Header[]{
            new BasicHeader(HttpHeaders.AUTHORIZATION, "Basic " + token)
        });
      }

      @Override
      public void customize(
          @NonNull PoolingAsyncClientConnectionManagerBuilder connectionManagerBuilder) {
      }
    };
  }
}
