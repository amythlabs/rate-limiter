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

package org.amyth.core.api;

import org.amyth.core.model.WindowCounts;

import java.time.Duration;

/**
 * Storage for rate-limit counters (in-memory, Redis, ...).
 *
 * <p>The limiter uses the <em>sliding window counter</em> algorithm: one counter for the current
 * fixed window and one for the previous window, with the previous one weighted by how much of it
 * still overlaps the sliding window. A store must perform the whole check in <b>one atomic
 * operation</b> (one network round trip for remote stores):</p>
 * <ol>
 *   <li>read {@code current} and {@code previous};</li>
 *   <li>if {@code previous * previousWeight + current + 1 <= permits + 1e-9}, increment {@code current}
 *       (setting its time-to-live when it is created) and report {@code acquired = true};</li>
 *   <li>otherwise change nothing and report {@code acquired = false}.</li>
 * </ol>
 * Rejected requests are not counted, so a client that keeps retrying is let in again as soon as
 * the window has slid far enough.
 */
public interface RateLimitStore {

    /**
     * Atomically checks and, if allowed, consumes one permit.
     *
     * @param currentWindowKey  key of the current window's counter
     * @param previousWindowKey key of the previous window's counter
     * @param previousWeight    weight of the previous window, between 0 and 1
     * @param permits           permits allowed per sliding window
     * @param ttl               time-to-live for a newly created counter
     * @return the counters after the operation and whether a permit was acquired
     */
    WindowCounts tryAcquire(String currentWindowKey, String previousWindowKey,
                            double previousWeight, long permits, Duration ttl);
}
