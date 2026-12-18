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

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;

/**
 * Micrometer metrics:
 * <ul>
 *   <li>{@code ratelimit.allowed{rule,backend,algo}}</li>
 *   <li>{@code ratelimit.blocked{rule,backend,algo}}</li>
 *   <li>{@code ratelimit.store.errors{backend}}</li>
 * </ul>
 * The {@code rule} tag has one value per annotated rule or policy, so cardinality stays bounded.
 */
public class RateLimitMetricsBinder extends SimpleRateLimitMetrics implements MeterBinder {

    private static final String ALGO = "sliding_window_counter";

    private volatile MeterRegistry registry;

    /** @param backend the backend tag */
    public RateLimitMetricsBinder(String backend) {
        super(backend);
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        this.registry = registry;
        Counter.builder("ratelimit.store.errors").tag("backend", backend())
                .description("Rate-limit store failures handled by the fail mode").register(registry);
    }

    @Override
    public void allowed(String rule) {
        super.allowed(rule);
        count("ratelimit.allowed", "Requests allowed by rate limiting", rule);
    }

    @Override
    public void blocked(String rule) {
        super.blocked(rule);
        count("ratelimit.blocked", "Requests rejected by rate limiting", rule);
    }

    @Override
    public void storeError() {
        super.storeError();
        MeterRegistry r = registry;
        if (r != null) r.counter("ratelimit.store.errors", "backend", backend()).increment();
    }

    private void count(String name, String description, String rule) {
        MeterRegistry r = registry;
        if (r == null) return;
        Counter.builder(name).description(description)
                .tag("rule", rule).tag("backend", backend()).tag("algo", ALGO)
                .register(r).increment();
    }
}
