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
import org.apache.hc.client5.http.impl.nio.PoolingAsyncClientConnectionManagerBuilder;
import org.apache.hc.client5.http.ssl.ClientTlsStrategyBuilder;
import org.apache.hc.client5.http.ssl.NoopHostnameVerifier;
import org.apache.hc.core5.ssl.SSLContexts;
import org.jspecify.annotations.NonNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.elasticsearch.autoconfigure.Rest5ClientBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "elasticsearch.ssl.verify-certs", havingValue = "false")
public class ElasticsearchSslConfig {

  @Bean
  public Rest5ClientBuilderCustomizer insecureElasticsearchClientCustomizer() {
    return new Rest5ClientBuilderCustomizer() {
      @Override
      public void customize(@NonNull Rest5ClientBuilder builder) {
      }

      @Override
      public void customize(@NonNull PoolingAsyncClientConnectionManagerBuilder connectionManagerBuilder) {
        try {
          var sslContext = SSLContexts.custom()
              .loadTrustMaterial(null, (chain, authType) -> true)
              .build();
          connectionManagerBuilder.setTlsStrategy(
              ClientTlsStrategyBuilder.create()
                  .setSslContext(sslContext)
                  .setHostnameVerifier(NoopHostnameVerifier.INSTANCE)
                  .buildAsync()
          );
        } catch (Exception e) {
          throw new IllegalStateException(
              "Failed to configure insecure SSL context for Elasticsearch", e);
        }
      }
    };
  }
}
