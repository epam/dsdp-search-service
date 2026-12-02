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

package com.epam.digital.data.platform.search.cms.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.epam.digital.data.platform.search.config.ReindexProperties;
import com.epam.digital.data.platform.search.cms.dto.CmsCategoryDto;
import com.epam.digital.data.platform.search.cms.dto.CmsContentEntity;
import com.epam.digital.data.platform.search.cms.dto.CmsTagDto;
import com.epam.digital.data.platform.search.model.ContentDocument;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CmsContentDocumentMapperTest {

  private final CmsContentDocumentMapper mapper =
    new CmsContentDocumentMapper();

  @Test
  void map_shouldMapServiceType_whenHappyPath() {
    CmsTagDto.CmsSynonymDto synonym1 =
      new CmsTagDto.CmsSynonymDto("tax");
    CmsTagDto.CmsSynonymDto synonym2 =
      new CmsTagDto.CmsSynonymDto("duty");
    CmsTagDto tag1 = new CmsTagDto("tag1-id", List.of(synonym1));
    CmsTagDto tag2 = new CmsTagDto("tag2-id", List.of(synonym2));

    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc123");
    entity.setTitle("Service Title");
    entity.setDescription("Service Description");
    entity.setCreatedAt("2025-01-01T00:00:00Z");
    entity.setUpdatedAt("2025-01-15T00:00:00Z");
    entity.setPublishedAt("2025-01-10T00:00:00Z");
    entity.setLocale("en");
    entity.setTags(List.of(tag1, tag2));
    entity.setCategories(
      List.of(new CmsCategoryDto("Finance")));

    Map<String, Object> attributes = Map.of("serviceExplanation",
      Map.of("description", "**Service content here**"));
    entity.setAttributes(attributes);

    ReindexProperties.ContentType serviceType =
      new ReindexProperties.ContentType("services", "svc",
          "serviceExplanation.description");

    ContentDocument result =
      mapper.map(entity, "service", serviceType, "en");

    assertThat(result.getDocumentId())
      .isEqualTo("svc-doc123-en");
    assertThat(result.getTitle()).isEqualTo("Service Title");
    assertThat(result.getContent())
      .contains("Service content here");
    assertThat(result.getSummary()).isEqualTo("Service Description");
    assertThat(result.getTags()).containsExactly("tax", "duty");
    assertThat(result.getTagRefs()).hasSize(2);
    assertThat(result.getTagRefs().get(0).getId())
      .isEqualTo("tag1-id");
    assertThat(result.getTagRefs().get(0).getSynonyms())
      .containsExactly("tax");
    assertThat(result.getTagRefs().get(1).getId())
      .isEqualTo("tag2-id");
    assertThat(result.getCategories()).containsExactly("Finance");
    assertThat(result.getType()).isEqualTo("service");
    assertThat(result.getLocale()).isEqualTo("en");
    assertThat(result.getCreatedAt())
      .isEqualTo("2025-01-01T00:00:00Z");
    assertThat(result.getUpdatedAt())
      .isEqualTo("2025-01-15T00:00:00Z");
    assertThat(result.getPublishedAt())
      .isEqualTo("2025-01-10T00:00:00Z");
  }

  @Test
  void map_shouldMapGuideType_whenHappyPath() {
    CmsTagDto.CmsSynonymDto synonym =
      new CmsTagDto.CmsSynonymDto("guide-tag");
    CmsTagDto tag = new CmsTagDto("guide-tag-id", List.of(synonym));

    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("guide-doc");
    entity.setTitle("Guide Title");
    entity.setDescription("Guide description");
    entity.setLocale("uk");
    entity.setTags(List.of(tag));
    entity.setCategories(
      List.of(new CmsCategoryDto("How-to")));

    Map<String, Object> attributes = Map.of("aboutContent",
      "*Guide content* here");
    entity.setAttributes(attributes);

    ReindexProperties.ContentType guideType =
      new ReindexProperties.ContentType("guides", "gd", "aboutContent");

    ContentDocument result =
      mapper.map(entity, "guide", guideType, "uk");

    assertThat(result.getDocumentId())
      .isEqualTo("gd-guide-doc-uk");
    assertThat(result.getTitle()).isEqualTo("Guide Title");
    assertThat(result.getContent()).contains("Guide content");
    assertThat(result.getTags()).containsExactly("guide-tag");
    assertThat(result.getTagRefs()).hasSize(1);
    assertThat(result.getCategories()).containsExactly("How-to");
    assertThat(result.getType()).isEqualTo("guide");
    assertThat(result.getLocale()).isEqualTo("uk");
  }

  @Test
  void map_shouldMapNewsType_whenHappyPath() {
    CmsTagDto.CmsSynonymDto synonym =
      new CmsTagDto.CmsSynonymDto("breaking");
    CmsTagDto tag = new CmsTagDto("news-tag-id", List.of(synonym));

    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("news-001");
    entity.setTitle("News Title");
    entity.setDescription("News summary");
    entity.setLocale("az");
    entity.setTags(List.of(tag));
    entity.setCategories(
      List.of(new CmsCategoryDto("Announcements")));

    Map<String, Object> attributes =
      Map.of("content", "News content here");
    entity.setAttributes(attributes);

    ReindexProperties.ContentType newsType =
      new ReindexProperties.ContentType("articles", "nws", "content");

    ContentDocument result =
      mapper.map(entity, "news", newsType, "az");

    assertThat(result.getDocumentId())
      .isEqualTo("nws-news-001-az");
    assertThat(result.getTitle()).isEqualTo("News Title");
    assertThat(result.getContent()).isEqualTo("News content here");
    assertThat(result.getTags()).containsExactly("breaking");
    assertThat(result.getTagRefs()).hasSize(1);
    assertThat(result.getCategories())
      .containsExactly("Announcements");
    assertThat(result.getType()).isEqualTo("news");
    assertThat(result.getLocale()).isEqualTo("az");
  }

  @Test
  void map_shouldReturnEmptyLists_whenTagsAreNull() {
    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc");
    entity.setTitle("Title");
    entity.setLocale("en");
    entity.setTags(null);
    entity.setAttributes(Map.of("serviceExplanation",
      Map.of("description", "content")));

    ReindexProperties.ContentType serviceType =
      new ReindexProperties.ContentType("services", "svc",
          "serviceExplanation.description");

    ContentDocument result =
      mapper.map(entity, "service", serviceType, "en");

    assertThat(result.getTags()).isEmpty();
    assertThat(result.getTagRefs()).isEmpty();
  }

  @Test
  void map_shouldReturnEmptyTagsList_whenTagsAreEmpty() {
    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc");
    entity.setTitle("Title");
    entity.setLocale("en");
    entity.setTags(List.of());
    entity.setAttributes(Map.of("serviceExplanation",
      Map.of("description", "content")));

    ReindexProperties.ContentType serviceType =
      new ReindexProperties.ContentType("services", "svc",
          "serviceExplanation.description");

    ContentDocument result =
      mapper.map(entity, "service", serviceType, "en");

    assertThat(result.getTags()).isEmpty();
    assertThat(result.getTagRefs()).isEmpty();
  }

  @Test
  void map_shouldSkipTagsWithoutDocumentId_inTagRefs() {
    CmsTagDto.CmsSynonymDto synonym =
      new CmsTagDto.CmsSynonymDto("tag-value");
    CmsTagDto tagWithId = new CmsTagDto("tag-id",
      List.of(synonym));
    CmsTagDto tagWithoutId = new CmsTagDto(null,
      List.of(synonym));

    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc");
    entity.setTitle("Title");
    entity.setLocale("en");
    entity.setTags(List.of(tagWithId, tagWithoutId));
    entity.setAttributes(Map.of("serviceExplanation",
      Map.of("description", "content")));

    ReindexProperties.ContentType serviceType =
      new ReindexProperties.ContentType("services", "svc",
          "serviceExplanation.description");

    ContentDocument result =
      mapper.map(entity, "service", serviceType, "en");

    // tags flat list includes both
    assertThat(result.getTags()).containsExactly("tag-value",
      "tag-value");
    // but tagRefs only has the one with documentId
    assertThat(result.getTagRefs()).hasSize(1);
    assertThat(result.getTagRefs().get(0).getId())
      .isEqualTo("tag-id");
  }

  @Test
  void map_shouldSkipBlankSynonymValues() {
    CmsTagDto.CmsSynonymDto synonymGood =
      new CmsTagDto.CmsSynonymDto("good");
    CmsTagDto.CmsSynonymDto synonymBlank =
      new CmsTagDto.CmsSynonymDto("   ");
    CmsTagDto.CmsSynonymDto synonymNull =
      new CmsTagDto.CmsSynonymDto(null);
    CmsTagDto tag = new CmsTagDto("tag-id",
      List.of(synonymGood, synonymBlank, synonymNull));

    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc");
    entity.setTitle("Title");
    entity.setLocale("en");
    entity.setTags(List.of(tag));
    entity.setAttributes(Map.of("serviceExplanation",
      Map.of("description", "content")));

    ReindexProperties.ContentType serviceType =
      new ReindexProperties.ContentType("services", "svc",
          "serviceExplanation.description");

    ContentDocument result =
      mapper.map(entity, "service", serviceType, "en");

    assertThat(result.getTags()).containsExactly("good");
    assertThat(result.getTagRefs()).hasSize(1);
    assertThat(result.getTagRefs().get(0).getSynonyms())
      .containsExactly("good");
  }

  @Test
  void map_shouldReturnEmptyContent_whenContentPathMissing() {
    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc");
    entity.setTitle("Title");
    entity.setLocale("en");
    entity.setAttributes(Map.of("otherField", "value"));

    ReindexProperties.ContentType serviceType =
      new ReindexProperties.ContentType("services", "svc",
          "serviceExplanation.description");

    ContentDocument result =
      mapper.map(entity, "service", serviceType, "en");

    assertThat(result.getContent()).isEmpty();
  }

  @Test
  void map_shouldReturnEmptyContent_whenContentPathValueIsNull() {
    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc");
    entity.setTitle("Title");
    entity.setLocale("en");

    Map<String, Object> inner = new HashMap<>();
    inner.put("description", null);
    entity.setAttributes(Map.of("serviceExplanation", inner));

    ReindexProperties.ContentType serviceType =
      new ReindexProperties.ContentType("services", "svc",
          "serviceExplanation.description");

    ContentDocument result =
      mapper.map(entity, "service", serviceType, "en");

    assertThat(result.getContent()).isEmpty();
  }

  @Test
  void map_shouldReturnEmptyContent_whenContentPathValueIsNotString() {
    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc");
    entity.setTitle("Title");
    entity.setLocale("en");
    entity.setAttributes(Map.of("serviceExplanation",
      Map.of("description", 123)));

    ReindexProperties.ContentType serviceType =
      new ReindexProperties.ContentType("services", "svc",
          "serviceExplanation.description");

    ContentDocument result =
      mapper.map(entity, "service", serviceType, "en");

    assertThat(result.getContent()).isEmpty();
  }

  @Test
  void map_shouldReturnEmptyContent_whenIntermediateIsNotMap() {
    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc");
    entity.setTitle("Title");
    entity.setLocale("en");
    entity.setAttributes(Map.of("serviceExplanation", "not a map"));

    ReindexProperties.ContentType serviceType =
      new ReindexProperties.ContentType("services", "svc",
          "serviceExplanation.description");

    ContentDocument result =
      mapper.map(entity, "service", serviceType, "en");

    assertThat(result.getContent()).isEmpty();
  }

  @Test
  void map_shouldReturnEmptyTitle_whenTitleIsNull() {
    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc");
    entity.setTitle(null);
    entity.setLocale("en");
    entity.setAttributes(Map.of("serviceExplanation",
      Map.of("description", "content")));

    ReindexProperties.ContentType serviceType =
      new ReindexProperties.ContentType("services", "svc",
          "serviceExplanation.description");

    ContentDocument result =
      mapper.map(entity, "service", serviceType, "en");

    assertThat(result.getTitle()).isEmpty();
  }

  @Test
  void map_shouldReturnEmptySummary_whenDescriptionIsNull() {
    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc");
    entity.setTitle("Title");
    entity.setDescription(null);
    entity.setLocale("en");
    entity.setAttributes(Map.of("serviceExplanation",
      Map.of("description", "content")));

    ReindexProperties.ContentType serviceType =
      new ReindexProperties.ContentType("services", "svc",
          "serviceExplanation.description");

    ContentDocument result =
      mapper.map(entity, "service", serviceType, "en");

    assertThat(result.getSummary()).isEmpty();
  }

  @Test
  void map_shouldCopyTimestamps_asIs() {
    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc");
    entity.setTitle("Title");
    entity.setCreatedAt("2025-01-01T00:00:00Z");
    entity.setUpdatedAt("2025-01-15T00:00:00Z");
    entity.setPublishedAt("2025-01-10T00:00:00Z");
    entity.setLocale("en");
    entity.setAttributes(Map.of("serviceExplanation",
      Map.of("description", "content")));

    ReindexProperties.ContentType serviceType =
      new ReindexProperties.ContentType("services", "svc",
          "serviceExplanation.description");

    ContentDocument result =
      mapper.map(entity, "service", serviceType, "en");

    assertThat(result.getCreatedAt())
      .isEqualTo("2025-01-01T00:00:00Z");
    assertThat(result.getUpdatedAt())
      .isEqualTo("2025-01-15T00:00:00Z");
    assertThat(result.getPublishedAt())
      .isEqualTo("2025-01-10T00:00:00Z");
  }

  @Test
  void map_shouldPreserveNullTimestamps() {
    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc");
    entity.setTitle("Title");
    entity.setCreatedAt(null);
    entity.setUpdatedAt(null);
    entity.setPublishedAt(null);
    entity.setLocale("en");
    entity.setAttributes(Map.of("serviceExplanation",
      Map.of("description", "content")));

    ReindexProperties.ContentType serviceType =
      new ReindexProperties.ContentType("services", "svc",
          "serviceExplanation.description");

    ContentDocument result =
      mapper.map(entity, "service", serviceType, "en");

    assertThat(result.getCreatedAt()).isNull();
    assertThat(result.getUpdatedAt()).isNull();
    assertThat(result.getPublishedAt()).isNull();
  }

  @Test
  void map_shouldUsePassedLocale_notEntityLocale() {
    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc");
    entity.setTitle("Title");
    entity.setLocale("en");
    entity.setAttributes(Map.of("serviceExplanation",
      Map.of("description", "content")));

    ReindexProperties.ContentType serviceType =
      new ReindexProperties.ContentType("services", "svc",
          "serviceExplanation.description");

    ContentDocument result =
      mapper.map(entity, "service", serviceType, "az");

    assertThat(result.getLocale()).isEqualTo("az");
  }

  @Test
  void map_shouldSkipNullAndEmptyCategories() {
    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc");
    entity.setTitle("Title");
    entity.setLocale("en");
    entity.setCategories(List.of(new CmsCategoryDto("Good"),
      new CmsCategoryDto(null), new CmsCategoryDto("")));
    entity.setAttributes(Map.of("serviceExplanation",
      Map.of("description", "content")));

    ReindexProperties.ContentType serviceType =
      new ReindexProperties.ContentType("services", "svc",
          "serviceExplanation.description");

    ContentDocument result =
      mapper.map(entity, "service", serviceType, "en");

    assertThat(result.getCategories()).containsExactly("Good");
  }

  @Test
  void map_shouldReturnEmptyCategories_whenCategoriesAreNull() {
    CmsContentEntity entity = new CmsContentEntity();
    entity.setDocumentId("doc");
    entity.setTitle("Title");
    entity.setLocale("en");
    entity.setCategories(null);
    entity.setAttributes(Map.of("serviceExplanation",
      Map.of("description", "content")));

    ReindexProperties.ContentType serviceType =
      new ReindexProperties.ContentType("services", "svc",
          "serviceExplanation.description");

    ContentDocument result =
      mapper.map(entity, "service", serviceType, "en");

    assertThat(result.getCategories()).isEmpty();
  }
}
