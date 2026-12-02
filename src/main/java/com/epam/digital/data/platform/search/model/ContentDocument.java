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

package com.epam.digital.data.platform.search.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.elasticsearch.annotations.Document;
import org.springframework.data.elasticsearch.annotations.Field;
import org.springframework.data.elasticsearch.annotations.FieldType;

@Data
@Document(indexName = "#{@elasticsearchProperties.readAlias()}")
public class ContentDocument {

  @Id
  private String documentId;

  @Field(type = FieldType.Text)
  private String title;

  @Field(type = FieldType.Text)
  private String content;

  @Field(type = FieldType.Text)
  private String summary;

  @Field(type = FieldType.Keyword)
  private List<String> tags;

  @Field(type = FieldType.Object)
  private List<TagRef> tagRefs;

  @Field(type = FieldType.Keyword)
  private List<String> categories;

  @Field(type = FieldType.Keyword)
  private String type;

  @Field(type = FieldType.Keyword)
  private String locale;

  @JsonProperty("created_at")
  @Field(type = FieldType.Date, name = "created_at")
  private String createdAt;

  @JsonProperty("updated_at")
  @Field(type = FieldType.Date, name = "updated_at")
  private String updatedAt;

  @JsonProperty("published_at")
  @Field(type = FieldType.Date, name = "published_at")
  private String publishedAt;

  @Data
  @NoArgsConstructor
  @AllArgsConstructor
  public static class TagRef {

    @Field(type = FieldType.Keyword)
    private String id;

    @Field(type = FieldType.Keyword, index = false)
    private List<String> synonyms;
  }
}
