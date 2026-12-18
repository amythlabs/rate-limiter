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

package org.amyth.autoconfigure.metrics;

import java.util.concurrent.atomic.AtomicLong;

/** Keeps totals in memory. Used when Micrometer isn't available. */
public class SimpleRateLimitMetrics implements RateLimitMetrics {

    private final String backend;
    private final AtomicLong allowed = new AtomicLong();
    private final AtomicLong blocked = new AtomicLong();
    private final AtomicLong storeErrors = new AtomicLong();

    /** @param backend the backend tag */
    public SimpleRateLimitMetrics(String backend) {
        this.backend = backend == null ? "unknown" : backend;
    }

    @Override
    public void allowed(String rule) {
        allowed.incrementAndGet();
    }

    @Override
    public void blocked(String rule) {
        blocked.incrementAndGet();
    }

    @Override
    public void storeError() {
        storeErrors.incrementAndGet();
    }

    @Override
    public long allowedTotal() {
        return allowed.get();
    }

    @Override
    public long blockedTotal() {
        return blocked.get();
    }

    @Override
    public long storeErrorTotal() {
        return storeErrors.get();
    }

    @Override
    public String backend() {
        return backend;
    }
}
