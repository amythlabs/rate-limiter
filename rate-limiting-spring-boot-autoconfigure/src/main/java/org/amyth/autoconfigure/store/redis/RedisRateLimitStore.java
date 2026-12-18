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

package org.amyth.autoconfigure.store.redis;

import org.amyth.core.algo.SlidingWindowRateLimiter;
import org.amyth.core.api.RateLimitStore;
import org.amyth.core.model.WindowCounts;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * Redis store: the whole check-and-increment is one Lua script, so each request costs exactly
 * one round trip and concurrent instances can never over-admit. The script is sent once and then
 * called by its SHA ({@code EVALSHA}).
 */
public final class RedisRateLimitStore implements RateLimitStore {

    static final String LUA = """
            local cur = tonumber(redis.call('GET', KEYS[1]) or '0')
            local prev = tonumber(redis.call('GET', KEYS[2]) or '0')
            if prev * tonumber(ARGV[1]) + cur + 1 <= tonumber(ARGV[2]) + tonumber(ARGV[4]) then
              cur = redis.call('INCR', KEYS[1])
              if cur == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[3]) end
              return {cur, prev, 1}
            end
            return {cur, prev, 0}
            """;

    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> SCRIPT = new DefaultRedisScript<>(LUA, List.class);

    private final StringRedisTemplate redis;
    private final String keyPrefix;

    /**
     * Creates the store.
     *
     * @param redis     the template
     * @param keyPrefix prefix for every key; blank means {@code rl:}
     */
    public RedisRateLimitStore(StringRedisTemplate redis, String keyPrefix) {
        this.redis = Objects.requireNonNull(redis, "redis");
        this.keyPrefix = keyPrefix == null || keyPrefix.isBlank() ? "rl:" : keyPrefix;
    }

    @Override
    public WindowCounts tryAcquire(String currentWindowKey, String previousWindowKey,
                                   double previousWeight, long permits, Duration ttl) {
        List<?> result = redis.execute(SCRIPT,
                List.of(keyPrefix + currentWindowKey, keyPrefix + previousWindowKey),
                Double.toString(previousWeight),
                Long.toString(permits),
                Long.toString(Math.max(1, ttl.toMillis())),
                Double.toString(SlidingWindowRateLimiter.EPSILON));
        if (result == null || result.size() < 3) {
            throw new IllegalStateException("Unexpected rate-limit script result: " + result);
        }
        return new WindowCounts(toLong(result.get(0)), toLong(result.get(1)), toLong(result.get(2)) == 1);
    }

    private static long toLong(Object o) {
        if (o instanceof Number n) return n.longValue();
        if (o instanceof byte[] b) return Long.parseLong(new String(b, java.nio.charset.StandardCharsets.UTF_8));
        return Long.parseLong(String.valueOf(o));
    }
}
