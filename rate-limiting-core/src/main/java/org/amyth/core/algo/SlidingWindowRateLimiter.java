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
import org.amyth.core.api.RateLimiter;
import org.amyth.core.model.HitResult;
import org.amyth.core.model.LimitRule;
import org.amyth.core.model.WindowCounts;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Sliding window counter rate limiter.
 *
 * <p>Keeps two counters per rule and key: the current fixed window and the previous one. The
 * request rate over the last {@code window} is estimated as
 * {@code previous * (1 - elapsedFraction) + current}, which is smooth (no burst at window
 * boundaries) and needs exactly one atomic store operation per request.</p>
 *
 * <p>Store keys look like {@code {rule:key}:windowMs:index}. The braces form a Redis Cluster hash
 * tag, so both counters of a key always live on the same cluster node.</p>
 */
public class SlidingWindowRateLimiter implements RateLimiter {

    /**
     * Tolerance for floating-point comparisons of the weighted estimate. Stores add it to
     * {@code permits} so that boundary cases (e.g. exactly 2/3 of a window) don't flip.
     */
    public static final double EPSILON = 1e-9;

    private final RateLimitStore store;
    private final Clock clock;

    /**
     * Creates a limiter.
     *
     * @param store the counter store
     * @param clock time source; {@code null} means {@link Clock#systemUTC()}
     */
    public SlidingWindowRateLimiter(RateLimitStore store, Clock clock) {
        this.store = Objects.requireNonNull(store, "store");
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @Override
    public HitResult hit(String key, LimitRule rule) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(rule, "rule");

        long windowMs = rule.window().toMillis();
        long now = clock.millis();
        long index = Math.floorDiv(now, windowMs);
        long windowStart = index * windowMs;
        double elapsed = (double) (now - windowStart) / windowMs;
        double previousWeight = 1.0 - elapsed;

        String base = "{" + sanitize(rule.name()) + ":" + sanitize(key) + "}:" + windowMs + ":";
        WindowCounts counts = store.tryAcquire(base + index, base + (index - 1),
                previousWeight, rule.permits(), Duration.ofMillis(2 * windowMs));

        double estimate = counts.previous() * previousWeight + counts.current();
        long remaining = Math.max(0, (long) Math.floor(rule.permits() - estimate + EPSILON));
        Instant resetAt = Instant.ofEpochMilli(windowStart + windowMs);

        if (counts.acquired()) {
            return new HitResult(true, rule.permits(), remaining, resetAt, Duration.ZERO);
        }
        long retryAtMs = retryAt(counts, rule.permits(), windowStart, windowMs);
        Duration retryAfter = Duration.ofMillis(Math.max(1, retryAtMs - now));
        return new HitResult(false, rule.permits(), 0, resetAt, retryAfter);
    }

    /**
     * Earliest time at which {@code previous * weight + current + 1 <= permits} holds again,
     * assuming no further successful requests.
     */
    static long retryAt(WindowCounts c, long permits, long windowStart, long windowMs) {
        long current = c.current();
        long previous = c.previous();
        if (current + 1 <= permits && previous > 0) {
            // Still in this window: wait until the previous window's weight has dropped enough.
            double fraction = 1.0 - (double) (permits - current - 1) / previous;
            return windowStart + (long) Math.ceil(clamp(fraction) * windowMs - EPSILON);
        }
        // The current window alone is full: in the next window it becomes "previous".
        long nextStart = windowStart + windowMs;
        if (current <= 0) return nextStart;
        double fraction = 1.0 - (double) (permits - 1) / current;
        return nextStart + (long) Math.ceil(clamp(fraction) * windowMs - EPSILON);
    }

    /** Braces would break the Redis Cluster hash tag, so they are replaced. */
    private static String sanitize(String s) {
        return s.indexOf('{') < 0 && s.indexOf('}') < 0 ? s : s.replace('{', '_').replace('}', '_');
    }

    private static double clamp(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }
}
