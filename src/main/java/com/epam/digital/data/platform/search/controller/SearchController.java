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

package com.epam.digital.data.platform.search.controller;

import com.epam.digital.data.platform.search.model.SearchFilter;
import com.epam.digital.data.platform.search.model.SearchResultHolder;
import com.epam.digital.data.platform.search.model.SearchableEntity;
import com.epam.digital.data.platform.search.service.ISearchService;
import com.epam.digital.data.platform.starter.errorhandling.dto.SystemErrorDto;
import com.epam.digital.data.platform.starter.errorhandling.dto.ValidationErrorDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.validator.constraints.Length;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;


@Slf4j
@RequiredArgsConstructor
@RestController
@Tag(name = "Search", description = "Operations related to search")
@RequestMapping(value = "/api", produces = MediaType.APPLICATION_JSON_VALUE)
public class SearchController {

  private final ISearchService searchService;

  @Operation(
      summary = "Get entities by search query",
      description = "Returns a list of entities matching the provided query string",
      parameters = {
          @Parameter(name = "query", description = "Query string to find related entities", example = "service"),
          @Parameter(name = "searchAfter", description = "Sort values from previous response for lazy loading",
              example = "1609459200000")
      },
      responses = {
          @ApiResponse(
              responseCode = "200",
              description = "List of matching entities",
              content = @Content(
                  mediaType = "application/json",
                  array = @ArraySchema(schema = @Schema(implementation = SearchableEntity.class))
              )
          ),
          @ApiResponse(
              responseCode = "400",
              description = "Bad request",
              content = @Content(schema = @Schema(implementation = ValidationErrorDto.class))),
          @ApiResponse(
              responseCode = "500",
              description = "Internal server error",
              content = @Content(schema = @Schema(implementation = SystemErrorDto.class))
          )
      }
  )
  @GetMapping("/search")
  public ResponseEntity<SearchResultHolder> getServicesByQuery(
      @RequestParam @NotBlank @Length(min = 3, max = 255) String query,
      @RequestParam(required = false) String contentType,
      @RequestParam(required = false) String category,
      @RequestParam(required = false) String date,
      @RequestParam(required = false) List<Object> searchAfter,
      HttpServletRequest request) {
    String locale = request.getLocale().getLanguage();
    return ResponseEntity.ok(searchService.search(
          SearchFilter.builder()
                .query(query)
                .locale(locale)
                .type(contentType)
                .category(category)
                .date(date)
                .searchAfter(searchAfter)
                .build())
    );
  }

}
