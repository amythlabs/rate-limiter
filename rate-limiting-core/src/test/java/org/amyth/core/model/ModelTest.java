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

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModelTest {

    @Test
    void limitRuleValidates() {
        assertThat(new LimitRule(5, Duration.ofSeconds(1)).name()).isEqualTo("default");
        assertThatThrownBy(() -> new LimitRule(" ", 1, Duration.ofSeconds(1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LimitRule("r", 0, Duration.ofSeconds(1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LimitRule("r", 1, Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LimitRule(null, 1, Duration.ofSeconds(1))).isInstanceOf(NullPointerException.class);
    }

    @Test
    void retryAfterSecondsRoundsUpAndIsZeroWhenAllowed() {
        Instant t = Instant.EPOCH;
        assertThat(new HitResult(true, 5, 4, t, Duration.ZERO).retryAfterSeconds()).isZero();
        assertThat(new HitResult(false, 5, 0, t, Duration.ofMillis(1)).retryAfterSeconds()).isEqualTo(1);
        assertThat(new HitResult(false, 5, 0, t, Duration.ofMillis(1001)).retryAfterSeconds()).isEqualTo(2);
    }
}
