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

import org.amyth.core.model.HitResult;

import java.util.function.BiConsumer;

/** Standard rate-limit response headers. */
public final class RateLimitHeaders {

    /** Permits per window. */
    public static final String LIMIT = "X-RateLimit-Limit";
    /** Permits left. */
    public static final String REMAINING = "X-RateLimit-Remaining";
    /** End of the current window, epoch seconds. */
    public static final String RESET = "X-RateLimit-Reset";
    /** Seconds to wait (rejections only). */
    public static final String RETRY_AFTER = "Retry-After";

    private RateLimitHeaders() {
    }

    /**
     * Writes the headers.
     *
     * @param setter sets a header
     * @param r      the result
     */
    public static void write(BiConsumer<String, String> setter, HitResult r) {
        setter.accept(LIMIT, Long.toString(r.limit()));
        setter.accept(REMAINING, Long.toString(r.remaining()));
        setter.accept(RESET, Long.toString(r.resetAt().getEpochSecond()));
        if (!r.allowed()) setter.accept(RETRY_AFTER, Long.toString(r.retryAfterSeconds()));
    }
}
