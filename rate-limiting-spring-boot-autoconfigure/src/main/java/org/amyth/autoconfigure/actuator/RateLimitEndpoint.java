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

package org.amyth.autoconfigure.actuator;

import org.amyth.autoconfigure.metrics.RateLimitMetrics;
import org.amyth.autoconfigure.support.PolicyRegistry;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** {@code /actuator/ratelimit}: totals and configured policies. */
@Endpoint(id = "ratelimit")
public class RateLimitEndpoint {

    private final RateLimitMetrics metrics;
    private final PolicyRegistry policies;

    /**
     * @param metrics  the metrics
     * @param policies the configured policies
     */
    public RateLimitEndpoint(RateLimitMetrics metrics, PolicyRegistry policies) {
        this.metrics = metrics;
        this.policies = policies;
    }

    /** @return a summary */
    @ReadOperation
    public Map<String, Object> info() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("time", Instant.now().toString());
        out.put("backend", metrics.backend());
        out.put("algo", "sliding_window_counter");
        out.put("allowedTotal", metrics.allowedTotal());
        out.put("blockedTotal", metrics.blockedTotal());
        out.put("storeErrorTotal", metrics.storeErrorTotal());
        out.put("policies", policies.describe());
        return out;
    }
}
