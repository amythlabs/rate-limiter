/*
 * Copyright 2025 amythlabs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.amyth.core.model;

import java.time.Duration;
import java.util.Objects;

/**
 * A rate-limit rule: at most {@code permits} requests per {@code window}, with counters kept
 * separately for every rule {@code name}.
 *
 * @param name    rule name; counters are namespaced by it
 * @param permits maximum requests per window, at least 1
 * @param window  window length, at least 1 ms
 */
public record LimitRule(String name, long permits, Duration window) {

    /**
     * Validates the rule.
     */
    public LimitRule {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(window, "window");
        if (name.isBlank()) throw new IllegalArgumentException("name must not be blank");
        if (permits < 1) throw new IllegalArgumentException("permits must be >= 1");
        if (window.toMillis() < 1) throw new IllegalArgumentException("window must be >= 1ms");
    }

    /**
     * Convenience constructor for a rule named {@code "default"}.
     *
     * @param permits maximum requests per window
     * @param window  window length
     */
    public LimitRule(long permits, Duration window) {
        this("default", permits, window);
    }
}
