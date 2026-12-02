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

package com.epam.digital.data.platform.search.cms;

import com.epam.digital.data.platform.search.config.ReindexProperties;
import com.epam.digital.data.platform.search.cms.dto.CmsContentEntity;
import com.epam.digital.data.platform.search.cms.dto.CmsPageDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Feign client for Cms content retrieval.
 *
 * <p>Reads the public collection routes with {@code searchProjection=true}. Their list
 * middlewares ({@code *-populate.ts} in strapi-cms) then swap the frontend populate for a
 * search projection: title, description, the per-type content field, categories and tags with
 * synonyms. Without the flag, guides lose {@code aboutContent} and services lose
 * {@code serviceExplanation}, so the index gets empty {@code content}.
 */
@FeignClient(
    name = CmsContentClient.NAME,
    url = "${strapi.base-url}")
public interface CmsContentClient {

  String NAME = "cms-client";

  /**
   * Fetches one page of a Strapi collection in its search projection.
   *
   * @param collection       Strapi collection name (e.g., "services", "guides", "articles")
   * @param locale           language code (e.g., "en", "az")
   * @param page             page number (1-based)
   * @param pageSize         number of items per page (Strapi caps it at 100)
   * @param status           publication status filter (e.g., "published")
   * @param searchProjection must be {@code true}; selects the search projection in Strapi
   * @return the page, with Strapi's pagination metadata
   */
  @GetMapping("/api/{collection}")
  CmsPageDto<CmsContentEntity> fetchPage(
      @PathVariable("collection") String collection,
      @RequestParam("locale") String locale,
      @RequestParam("pagination[page]") int page,
      @RequestParam("pagination[pageSize]") int pageSize,
      @RequestParam("status") String status,
      @RequestParam("searchProjection") boolean searchProjection);

  /**
   * Fetches one page of published content of a single type in its search projection.
   *
   * @param type     the content type configuration holding the collection name
   * @param locale   language code
   * @param page     page number (1-based)
   * @param pageSize number of items per page
   * @return paginated published content of the given type
   */
  default CmsPageDto<CmsContentEntity> fetchPublished(
      ReindexProperties.ContentType type, String locale, int page, int pageSize) {
    return fetchPage(type.collection(), locale, page, pageSize, "published", true);
  }
}
