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

package org.amyth.core.store;

import org.amyth.core.api.RateLimitStore;
import org.amyth.core.model.WindowCounts;
import org.amyth.core.store.ResilientRateLimitStore.FailMode;
import org.amyth.core.store.caffeine.CaffeineRateLimitStore;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class ResilientRateLimitStoreTest {

    private static final Duration TTL = Duration.ofMinutes(1);
    private final RateLimitStore broken = (c, p, w, permits, ttl) -> {
        throw new IllegalStateException("redis down");
    };
    private final RateLimitStore working = (c, p, w, permits, ttl) -> new WindowCounts(7, 0, true);

    @Test
    void usesPrimaryWhenHealthy() {
        var store = new ResilientRateLimitStore(working, new CaffeineRateLimitStore(10), FailMode.DENY, null);
        assertThat(store.tryAcquire("c", "p", 1, 10, TTL)).isEqualTo(new WindowCounts(7, 0, true));
    }

    @Test
    void fallsBackToLocalStoreAndReportsErrors() {
        AtomicInteger errors = new AtomicInteger();
        var store = new ResilientRateLimitStore(broken, new CaffeineRateLimitStore(10), FailMode.FALLBACK_LOCAL,
                e -> errors.incrementAndGet());
        assertThat(store.tryAcquire("c", "p", 1, 1, TTL).acquired()).isTrue();
        assertThat(store.tryAcquire("c", "p", 1, 1, TTL).acquired()).isFalse(); // still limited locally
        assertThat(errors.get()).isEqualTo(2);
    }

    @Test
    void allowAndDenyModes() {
        var allow = new ResilientRateLimitStore(broken, new CaffeineRateLimitStore(10), FailMode.ALLOW, null);
        var deny = new ResilientRateLimitStore(broken, new CaffeineRateLimitStore(10), FailMode.DENY, null);
        assertThat(allow.tryAcquire("c", "p", 1, 1, TTL).acquired()).isTrue();
        assertThat(deny.tryAcquire("c", "p", 1, 1, TTL).acquired()).isFalse();
    }

    @Test
    void nullFailModeMeansFallbackLocal() {
        var store = new ResilientRateLimitStore(broken, new CaffeineRateLimitStore(10), null, null);
        assertThat(store.tryAcquire("c", "p", 1, 1, TTL).acquired()).isTrue();
    }
}
