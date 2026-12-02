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

import java.util.Map;

/**
 * Summary of a completed reindex operation.
 * <p>
 * Includes old/new index names, per-type and per-locale document counts,
 * skipped/conflict counts, and elapsed time in milliseconds.
 *
 * @param oldIndex the previous read index (null if this was the first load)
 * @param newIndex the new read index (now live)
 * @param perType map of type name to locale counts, e.g.
 *        {@code {"service": {"en": 100, "az": 50}, "guide": {...}, ...}}
 * @param skipped total number of version-conflict skips (stale writes)
 * @param elapsedMs total elapsed time in milliseconds
 */
public record ReindexSummary(
    String oldIndex,
    String newIndex,
    Map<String, Map<String, Long>> perType,
    long skipped,
    long elapsedMs) {}
