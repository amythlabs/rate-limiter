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

package org.amyth.core.store.caffeine;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import com.github.benmanes.caffeine.cache.Ticker;
import org.amyth.core.algo.SlidingWindowRateLimiter;
import org.amyth.core.api.RateLimitStore;
import org.amyth.core.model.WindowCounts;

import java.time.Duration;
import java.util.concurrent.ConcurrentMap;

/**
 * In-memory store backed by Caffeine. Counters expire after their time-to-live.
 *
 * <p>Use it for a single instance, or as the local fallback when a shared store fails. With
 * several instances each one counts separately, so the effective limit is multiplied by the
 * number of instances.</p>
 */
public class CaffeineRateLimitStore implements RateLimitStore {

    private record Counter(long count, long ttlNanos) {
    }

    private final Cache<String, Counter> cache;

    /**
     * Creates a store with the system ticker.
     *
     * @param maxSize maximum number of counters kept in memory
     */
    public CaffeineRateLimitStore(long maxSize) {
        this(maxSize, Ticker.systemTicker());
    }

    /**
     * Creates a store with a custom ticker (for tests).
     *
     * @param maxSize maximum number of counters kept in memory
     * @param ticker  time source for expiry
     */
    public CaffeineRateLimitStore(long maxSize, Ticker ticker) {
        this.cache = Caffeine.newBuilder()
                .maximumSize(maxSize)
                .ticker(ticker)
                .expireAfter(new Expiry<String, Counter>() {
                    @Override
                    public long expireAfterCreate(String key, Counter value, long currentTime) {
                        return value.ttlNanos();
                    }

                    @Override
                    public long expireAfterUpdate(String key, Counter value, long currentTime, long currentDuration) {
                        return currentDuration; // TTL counts from creation, like Redis PEXPIRE on first INCR
                    }

                    @Override
                    public long expireAfterRead(String key, Counter value, long currentTime, long currentDuration) {
                        return currentDuration;
                    }
                })
                .build();
    }

    @Override
    public WindowCounts tryAcquire(String currentWindowKey, String previousWindowKey,
                                   double previousWeight, long permits, Duration ttl) {
        Counter prev = cache.getIfPresent(previousWindowKey);
        long previous = prev == null ? 0 : prev.count();
        long ttlNanos = Math.max(1, ttl.toNanos());
        boolean[] acquired = new boolean[1];
        ConcurrentMap<String, Counter> map = cache.asMap();
        Counter updated = map.compute(currentWindowKey, (k, existing) -> {
            long current = existing == null ? 0 : existing.count();
            if (previous * previousWeight + current + 1 <= permits + SlidingWindowRateLimiter.EPSILON) {
                acquired[0] = true;
                return new Counter(current + 1, existing == null ? ttlNanos : existing.ttlNanos());
            }
            return existing; // unchanged (null stays absent)
        });
        long current = updated == null ? 0 : updated.count();
        return new WindowCounts(current, previous, acquired[0]);
    }

    /**
     * Current count for a key (for tests and diagnostics).
     *
     * @param key the counter key
     * @return the count, 0 when absent or expired
     */
    public long count(String key) {
        Counter c = cache.getIfPresent(key);
        return c == null ? 0 : c.count();
    }

    // package-private, for tests only
    Cache<String, ?> cache() {
        return cache;
    }
}
