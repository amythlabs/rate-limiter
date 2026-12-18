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
import java.time.Instant;

/**
 * Decision for one request.
 *
 * @param allowed    whether the request may proceed
 * @param limit      permits per window for the rule
 * @param remaining  permits left right now (never negative)
 * @param resetAt    when the current fixed window ends
 * @param retryAfter for a rejected request, how long until a retry is expected to succeed;
 *                   {@link Duration#ZERO} when allowed
 */
public record HitResult(boolean allowed, long limit, long remaining, Instant resetAt, Duration retryAfter) {

    /**
     * Retry-After in whole seconds, rounded up, at least 1 for rejected requests.
     *
     * @return seconds to wait
     */
    public long retryAfterSeconds() {
        if (allowed) return 0;
        long ms = retryAfter.toMillis();
        return Math.max(1, (ms + 999) / 1000);
    }
}
