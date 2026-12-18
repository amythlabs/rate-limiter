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

package org.amyth.autoconfigure.support;

import org.amyth.core.api.KeyStrategy;
import org.amyth.core.keys.KeyHasher;

/**
 * Turns a raw key value into the stored key. Missing values fall back to the client IP (never a
 * shared "unknown" bucket); values other than IPs and user IDs are hashed.
 */
public final class RateLimitKeys {

    private RateLimitKeys() {
    }

    /**
     * Key for the client IP.
     *
     * @param ip the client IP
     * @return the key
     */
    public static String ip(String ip) {
        return "ip:" + ip;
    }

    /**
     * Key for a strategy.
     *
     * @param strategy the strategy
     * @param raw      the raw value (header, cookie or user ID); may be null
     * @param ip       the client IP for fallback
     * @return the key
     */
    public static String forStrategy(KeyStrategy strategy, String raw, String ip) {
        if (strategy == KeyStrategy.IP || raw == null || raw.isBlank()) return ip(ip);
        if (strategy == KeyStrategy.USER) return "user:" + raw;
        return "h:" + KeyHasher.hash(raw);
    }

    /**
     * Key for a SpEL result.
     *
     * @param value the expression result; may be null
     * @param ip    the client IP for fallback
     * @return the key
     */
    public static String forExpression(String value, String ip) {
        return value == null || value.isBlank() ? ip(ip) : "x:" + KeyHasher.hash(value);
    }
}
