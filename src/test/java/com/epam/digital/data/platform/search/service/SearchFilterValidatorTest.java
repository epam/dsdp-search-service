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

package com.epam.digital.data.platform.search.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.epam.digital.data.platform.search.exception.RequestValidationException;
import com.epam.digital.data.platform.search.model.SearchFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SearchFilterValidatorTest {

  private final SearchFilterValidator validator = new SearchFilterValidator();

  @Test
  void shouldPassValidationWhenDateIsNull() {
    var filter = SearchFilter.builder()
        .query("test")
        .locale("en")
        .date(null)
        .build();

    assertThatCode(() -> validator.validate(filter))
        .doesNotThrowAnyException();
  }

  @Test
  void shouldPassValidationWhenDateIsEmpty() {
    var filter = SearchFilter.builder()
        .query("test")
        .locale("en")
        .date("")
        .build();

    assertThatCode(() -> validator.validate(filter))
        .doesNotThrowAnyException();
  }

  @Test
  void shouldPassValidationWhenDateIsBlank() {
    var filter = SearchFilter.builder()
        .query("test")
        .locale("en")
        .date("   ")
        .build();

    assertThatCode(() -> validator.validate(filter))
        .doesNotThrowAnyException();
  }

  @ParameterizedTest
  @ValueSource(strings = {"now-7d", "now-1M", "now-1y"})
  void shouldPassValidationWhenDateIsValid(String dateValue) {
    var filter = SearchFilter.builder()
        .query("test")
        .locale("en")
        .date(dateValue)
        .build();

    assertThatCode(() -> validator.validate(filter))
        .doesNotThrowAnyException();
  }

  @Test
  void shouldThrowExceptionWhenDateIsInvalid() {
    var filter = SearchFilter.builder()
        .query("test")
        .locale("en")
        .date("invalid-date")
        .build();

    assertThatThrownBy(() -> validator.validate(filter))
        .isInstanceOf(RequestValidationException.class)
        .hasMessage("Invalid date filter value: invalid-date");
  }

  @ParameterizedTest
  @ValueSource(strings = {"now-2w", "now-3d", "now-6m", "yesterday", "2024-01-01"})
  void shouldThrowExceptionWhenDateFormatIsUnsupported(String invalidDate) {
    var filter = SearchFilter.builder()
        .query("test")
        .locale("en")
        .date(invalidDate)
        .build();

    assertThatThrownBy(() -> validator.validate(filter))
        .isInstanceOf(RequestValidationException.class)
        .hasMessageContaining("Invalid date filter value: " + invalidDate);
  }

  @Test
  void shouldPassValidationWhenAllFieldsAreValid() {
    var filter = SearchFilter.builder()
        .query("test query")
        .locale("en")
        .type("service")
        .category("public")
        .date("now-7d")
        .build();

    assertThatCode(() -> validator.validate(filter))
        .doesNotThrowAnyException();
  }

  @Test
  void shouldPassValidationWhenOnlyRequiredFieldsAreSet() {
    var filter = SearchFilter.builder()
        .query("test")
        .locale("en")
        .build();

    assertThatCode(() -> validator.validate(filter))
        .doesNotThrowAnyException();
  }
}
