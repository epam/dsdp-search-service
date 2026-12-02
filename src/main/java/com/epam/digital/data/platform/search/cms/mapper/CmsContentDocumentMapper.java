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


import com.epam.digital.data.platform.search.config.ReindexProperties;
import com.epam.digital.data.platform.search.cms.dto.CmsCategoryDto;
import com.epam.digital.data.platform.search.cms.dto.CmsContentEntity;
import com.epam.digital.data.platform.search.cms.dto.CmsTagDto;
import com.epam.digital.data.platform.search.model.ContentDocument;
import com.epam.digital.data.platform.search.util.MarkdownConverter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

@Component
public class CmsContentDocumentMapper {

  /**
   * Maps a CMS content entity to an indexable ContentDocument.
   *
   * @param entity   the CMS content entity
   * @param typeName the indexable type name (e.g., "service", "guide", "news")
   * @param type     the content type configuration holding collection, id prefix, and content-field
   *                 path
   * @param locale   the locale (not taken from entity)
   * @return the mapped ContentDocument
   */
  public ContentDocument map(CmsContentEntity entity, String typeName,
      ReindexProperties.ContentType type, String locale) {
    ContentDocument doc = new ContentDocument();

    doc.setDocumentId(buildDocumentId(entity.getDocumentId(), type.idPrefix(), locale));
    doc.setTitle(entity.getTitle() != null ? entity.getTitle() : "");
    doc.setSummary(entity.getDescription() == null ? "" : entity.getDescription());
    doc.setContent(MarkdownConverter.extractContent(entity, type.contentField()));
    doc.setTags(extractTags(entity));
    doc.setTagRefs(extractTagRefs(entity));
    doc.setCategories(extractCategories(entity));
    doc.setType(typeName);
    doc.setLocale(locale);
    doc.setCreatedAt(entity.getCreatedAt());
    doc.setUpdatedAt(entity.getUpdatedAt());
    doc.setPublishedAt(entity.getPublishedAt());

    return doc;
  }

  private String buildDocumentId(String entityDocumentId, String idPrefix,
      String locale) {
    return idPrefix + "-" + entityDocumentId + "-" + locale;
  }


  /**
   * Extracts all synonym values from tags into a flat list.
   */
  private List<String> extractTags(CmsContentEntity entity) {
    if (entity.getTags() == null || entity.getTags().isEmpty()) {
      return Collections.emptyList();
    }

    List<String> result = new ArrayList<>();
    for (CmsTagDto tag : entity.getTags()) {
      if (tag.getSynonyms() != null) {
        for (CmsTagDto.CmsSynonymDto synonym : tag.getSynonyms()) {
          if (!StringUtils.isBlank(synonym.getValue())) {
            result.add(synonym.getValue());
          }
        }
      }
    }
    return result;
  }

  /**
   * Extracts TagRef objects for tags with non-null documentId, in order.
   */
  private List<ContentDocument.TagRef> extractTagRefs(CmsContentEntity entity) {
    if (entity.getTags() == null || entity.getTags().isEmpty()) {
      return Collections.emptyList();
    }

    List<ContentDocument.TagRef> result = new ArrayList<>();
    for (CmsTagDto tag : entity.getTags()) {
      if (tag.getDocumentId() != null) {
        List<String> synonyms = new ArrayList<>();
        if (tag.getSynonyms() != null) {
          for (CmsTagDto.CmsSynonymDto synonym : tag.getSynonyms()) {
            if (!StringUtils.isBlank(synonym.getValue())) {
              synonyms.add(synonym.getValue());
            }
          }
        }
        result.add(new ContentDocument.TagRef(tag.getDocumentId(), synonyms));
      }
    }
    return result;
  }

  private List<String> extractCategories(CmsContentEntity entity) {
    if (entity.getCategories() == null || entity.getCategories().isEmpty()) {
      return Collections.emptyList();
    }

    List<String> result = new ArrayList<>();
    for (CmsCategoryDto category : entity.getCategories()) {
      if (!StringUtils.isBlank(category.getName())) {
        result.add(category.getName());
      }
    }
    return result;
  }
}
