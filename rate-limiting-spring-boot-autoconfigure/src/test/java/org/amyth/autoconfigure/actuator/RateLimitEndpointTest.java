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

import org.amyth.autoconfigure.RateLimitProperties;
import org.amyth.autoconfigure.metrics.SimpleRateLimitMetrics;
import org.amyth.autoconfigure.support.PolicyRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitEndpointTest {

    @Test
    void reportsTotalsAndPolicies() {
        SimpleRateLimitMetrics metrics = new SimpleRateLimitMetrics("redis");
        metrics.allowed("r");
        metrics.allowed("r");
        metrics.blocked("r");
        metrics.storeError();

        RateLimitProperties.Policy policy = new RateLimitProperties.Policy();
        policy.setName("api");
        policy.setPaths(List.of("/api/**"));
        policy.setPermits(300);

        Map<String, Object> info = new RateLimitEndpoint(metrics, new PolicyRegistry(List.of(policy))).info();

        assertThat(info).containsEntry("backend", "redis")
                .containsEntry("algo", "sliding_window_counter")
                .containsEntry("allowedTotal", 2L)
                .containsEntry("blockedTotal", 1L)
                .containsEntry("storeErrorTotal", 1L)
                .containsKey("time");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> policies = (List<Map<String, Object>>) info.get("policies");
        assertThat(policies).singleElement().satisfies(p -> {
            assertThat(p).containsEntry("name", "api").containsEntry("permits", 300L);
            assertThat(p.get("paths")).isEqualTo(List.of("/api/**"));
        });
    }
}
