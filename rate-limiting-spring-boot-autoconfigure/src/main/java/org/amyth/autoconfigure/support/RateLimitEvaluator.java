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

import org.amyth.autoconfigure.metrics.RateLimitMetrics;
import org.amyth.core.api.RateLimiter;
import org.amyth.core.model.HitResult;
import org.amyth.core.model.LimitRule;

import java.util.List;
import java.util.function.BiConsumer;

/**
 * Runs a request through one or more rules. Shared by the servlet and reactive integrations.
 */
public final class RateLimitEvaluator {

    /**
     * One rule to check.
     *
     * @param rule        the rule
     * @param key         the resolved key
     * @param sendHeaders whether this rule may expose headers
     * @param httpStatus  status on rejection
     */
    public record Check(LimitRule rule, String key, boolean sendHeaders, int httpStatus) {
    }

    /**
     * The decision.
     *
     * @param headerResult the result to expose in headers (most restrictive), or null
     * @param sendHeaders  whether headers should be written
     * @param rejection    set when the request is rejected
     */
    public record Outcome(HitResult headerResult, boolean sendHeaders, RateLimitRejection rejection) {

        /** @return true when the request must be rejected */
        public boolean rejected() {
            return rejection != null;
        }

        /**
         * Writes the rate-limit headers, if enabled.
         *
         * @param setter sets a response header
         */
        public void writeHeaders(BiConsumer<String, String> setter) {
            if (sendHeaders && headerResult != null) RateLimitHeaders.write(setter, headerResult);
        }
    }

    private final RateLimiter limiter;
    private final RateLimitMetrics metrics;
    private final boolean headersEnabled;

    /**
     * @param limiter        the limiter
     * @param metrics        the metrics
     * @param headersEnabled global header switch
     */
    public RateLimitEvaluator(RateLimiter limiter, RateLimitMetrics metrics, boolean headersEnabled) {
        this.limiter = limiter;
        this.metrics = metrics;
        this.headersEnabled = headersEnabled;
    }

    /**
     * Checks the rules in order and stops at the first rejection.
     *
     * @param checks the rules with their keys
     * @return the outcome
     */
    public Outcome evaluate(List<Check> checks) {
        HitResult shown = null;
        boolean send = false;
        for (Check c : checks) {
            HitResult r = limiter.hit(c.key(), c.rule());
            if (!r.allowed()) {
                metrics.blocked(c.rule().name());
                return new Outcome(r, headersEnabled && c.sendHeaders(),
                        new RateLimitRejection(c.rule().name(), c.httpStatus(), r));
            }
            metrics.allowed(c.rule().name());
            if (shown == null || r.remaining() < shown.remaining()) {
                shown = r;
                send = headersEnabled && c.sendHeaders();
            }
        }
        return new Outcome(shown, send, null);
    }
}
