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

package com.epam.digital.data.platform.search.model;

import java.util.Arrays;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum TimeRange {

  LAST_1_WEEK("now-7d"),
  LAST_1_MONTH("now-1M"),
  LAST_1_YEAR("now-1y");

  private final String code;

  public static TimeRange fromCode(String code) {
    return Arrays.stream(values())
        .filter(timeRange -> timeRange.code.equals(code))
        .findFirst()
        .orElse(null);
  }
}
