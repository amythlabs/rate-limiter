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

/**
 * Receives rate-limit events. The default implementation publishes Micrometer counters when
 * Micrometer is on the classpath; otherwise it only keeps totals.
 */
public interface RateLimitMetrics {

    /** @param rule the rule that allowed a request */
    void allowed(String rule);

    /** @param rule the rule that rejected a request */
    void blocked(String rule);

    /** Called when the shared store failed and the fail mode was applied. */
    void storeError();

    /** @return requests allowed since start */
    long allowedTotal();

    /** @return requests rejected since start */
    long blockedTotal();

    /** @return store failures since start */
    long storeErrorTotal();

    /** @return the backend tag (caffeine or redis) */
    String backend();
}
