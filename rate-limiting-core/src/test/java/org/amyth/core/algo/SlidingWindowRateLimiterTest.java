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

package org.amyth.core.algo;

import org.amyth.core.api.RateLimitStore;
import org.amyth.core.model.HitResult;
import org.amyth.core.model.LimitRule;
import org.amyth.core.model.WindowCounts;
import org.amyth.core.store.caffeine.CaffeineRateLimitStore;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SlidingWindowRateLimiterTest {

    // Exactly on a minute boundary so window maths is easy to follow.
    private final MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
    private final RateLimitStore store = new CaffeineRateLimitStore(10_000);
    private final SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(store, clock);
    private final LimitRule threePerMinute = new LimitRule("r", 3, Duration.ofMinutes(1));

    @Test
    void allowsUpToPermitsThenBlocks() {
        HitResult first = limiter.hit("k", threePerMinute);
        assertThat(first.allowed()).isTrue();
        assertThat(first.limit()).isEqualTo(3);
        assertThat(first.remaining()).isEqualTo(2);
        assertThat(limiter.hit("k", threePerMinute).remaining()).isEqualTo(1);
        assertThat(limiter.hit("k", threePerMinute).remaining()).isZero();

        HitResult blocked = limiter.hit("k", threePerMinute);
        assertThat(blocked.allowed()).isFalse();
        assertThat(blocked.remaining()).isZero();
        assertThat(blocked.retryAfterSeconds()).isPositive();
    }

    @Test
    void rulesAndKeysHaveSeparateCounters() {
        LimitRule other = new LimitRule("other", 3, Duration.ofMinutes(1));
        for (int i = 0; i < 3; i++) limiter.hit("k", threePerMinute);
        assertThat(limiter.hit("k", threePerMinute).allowed()).isFalse();
        assertThat(limiter.hit("k", other).allowed()).isTrue();   // same key, different rule
        assertThat(limiter.hit("k2", threePerMinute).allowed()).isTrue(); // same rule, different key
    }

    @Test
    void rejectedRequestsDoNotConsumePermits() {
        for (int i = 0; i < 3; i++) limiter.hit("k", threePerMinute);
        for (int i = 0; i < 50; i++) assertThat(limiter.hit("k", threePerMinute).allowed()).isFalse();
        // Two full windows later everything has slid out, despite the 50 rejected attempts.
        clock.advance(Duration.ofMinutes(2));
        assertThat(limiter.hit("k", threePerMinute).allowed()).isTrue();
    }

    @Test
    void previousWindowIsWeightedWhileItSlidesOut() {
        for (int i = 0; i < 3; i++) limiter.hit("k", threePerMinute);
        // 30 s into the next window, the previous 3 still weigh 1.5 → only 1 more allowed.
        clock.advance(Duration.ofSeconds(90));
        assertThat(limiter.hit("k", threePerMinute).allowed()).isTrue();
        assertThat(limiter.hit("k", threePerMinute).allowed()).isFalse();
        // At 50 s the previous weighs 0.5 → 0.5 + 1 + 1 <= 3 allows one more.
        clock.advance(Duration.ofSeconds(20));
        assertThat(limiter.hit("k", threePerMinute).allowed()).isTrue();
    }

    @Test
    void retryAfterPointsToWhenARequestWillSucceed() {
        for (int i = 0; i < 3; i++) limiter.hit("k", threePerMinute);
        HitResult blocked = limiter.hit("k", threePerMinute);
        clock.advance(blocked.retryAfter().minusMillis(1));
        assertThat(limiter.hit("k", threePerMinute).allowed()).isFalse();
        clock.advance(Duration.ofMillis(1));
        assertThat(limiter.hit("k", threePerMinute).allowed()).isTrue();
    }

    @Test
    void storeIsCalledOncePerHitWithNamespacedKeys() {
        List<String> calls = new ArrayList<>();
        RateLimitStore recording = (cur, prev, w, permits, ttl) -> {
            calls.add(cur + "|" + prev + "|" + permits + "|" + ttl);
            return new WindowCounts(1, 0, true);
        };
        new SlidingWindowRateLimiter(recording, clock).hit("1.2.3.4", threePerMinute);
        long index = Instant.parse("2026-01-01T00:00:00Z").toEpochMilli() / 60_000;
        assertThat(calls).containsExactly(
                "{r:1.2.3.4}:60000:" + index + "|{r:1.2.3.4}:60000:" + (index - 1) + "|3|PT2M");
    }

    @Test
    void retryAtWhenOnlyPreviousWindowBlocks() {
        // current 0, previous 10, permits 3, at window start: need 10*(1-f) <= 2 → f >= 0.8
        long at = SlidingWindowRateLimiter.retryAt(new WindowCounts(0, 10, false), 3, 0, 1000);
        assertThat(at).isEqualTo(800);
    }

    @Test
    void retryAtWhenCurrentWindowIsFull() {
        // current 3 (full), permits 3: next window, need 3*(1-g) <= 2 → g >= 1/3
        long at = SlidingWindowRateLimiter.retryAt(new WindowCounts(3, 0, false), 3, 0, 1000);
        assertThat(at).isEqualTo(1000 + 334);
    }

    @Test
    void retryAtWithNothingCountedIsNextWindow() {
        assertThat(SlidingWindowRateLimiter.retryAt(new WindowCounts(0, 0, false), 1, 0, 1000)).isEqualTo(1000);
    }

    @Test
    void validatesArguments() {
        assertThatThrownBy(() -> new SlidingWindowRateLimiter(null, clock)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> limiter.hit(null, threePerMinute)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> limiter.hit("k", null)).isInstanceOf(NullPointerException.class);
        assertThat(new SlidingWindowRateLimiter(store, null).hit("x", threePerMinute).allowed()).isTrue();
    }
}
