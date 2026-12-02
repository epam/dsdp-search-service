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
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Wires the webhook token interceptor onto the /_webhook/** URL pattern.
 * Only active when search.indexer.enabled=true; otherwise the controller bean
 * isn't created and the interceptor would have nothing to protect.
 *
 * Registered as an additional {@link WebMvcConfigurer} alongside the main
 * {@code WebConfig}; Spring composes all configurers at startup.
 */
@Configuration
@EnableConfigurationProperties(WebhookSecurityProperties.class)
@ConditionalOnProperty(value = "search.indexer.enabled", havingValue = "true")
public class IndexerWebConfig implements WebMvcConfigurer {

  private final WebhookTokenInterceptor webhookTokenInterceptor;

  public IndexerWebConfig(WebhookSecurityProperties properties) {
    this.webhookTokenInterceptor = new WebhookTokenInterceptor(properties);
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(webhookTokenInterceptor).addPathPatterns("/_webhook/**");
  }
}
