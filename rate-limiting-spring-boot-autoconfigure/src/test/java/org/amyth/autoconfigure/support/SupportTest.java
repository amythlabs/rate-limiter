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

import org.amyth.autoconfigure.RateLimitProperties;
import org.amyth.autoconfigure.metrics.SimpleRateLimitMetrics;
import org.amyth.core.api.KeyStrategy;
import org.amyth.core.model.HitResult;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SupportTest {

    @Test
    void keysFallBackToIpAndHashSecrets() {
        assertThat(RateLimitKeys.forStrategy(KeyStrategy.HEADER, null, "1.2.3.4")).isEqualTo("ip:1.2.3.4");
        assertThat(RateLimitKeys.forStrategy(KeyStrategy.USER, " ", "1.2.3.4")).isEqualTo("ip:1.2.3.4");
        assertThat(RateLimitKeys.forStrategy(KeyStrategy.USER, "alice", "1.2.3.4")).isEqualTo("user:alice");
        assertThat(RateLimitKeys.forStrategy(KeyStrategy.HEADER, "sk_secret", "1.2.3.4"))
                .startsWith("h:").doesNotContain("secret");
        assertThat(RateLimitKeys.forExpression(null, "1.2.3.4")).isEqualTo("ip:1.2.3.4");
        assertThat(RateLimitKeys.forExpression("v", "1.2.3.4")).startsWith("x:");
    }

    @Test
    void spelUsesRestrictedContextAndFallsBackOnError() {
        SpelKeyEvaluator spel = new SpelKeyEvaluator();
        assertThat(spel.evaluate("#request.toUpperCase()", "abc")).isEqualTo("ABC");
        assertThat(spel.evaluate("T(java.lang.Runtime).getRuntime()", "abc")).isNull();
        assertThat(spel.evaluate("#request.nope(", "abc")).isNull();
    }

    @Test
    void problemBodyIsValidJsonText() {
        HitResult r = new HitResult(false, 5, 0, Instant.EPOCH, Duration.ofSeconds(3));
        String json = ProblemDetailBody.json(new RateLimitRejection("a\"b", 429, r), "/x\n");
        assertThat(json).contains("\"status\":429", "\"rule\":\"a\\\"b\"", "\"instance\":\"/x\\n\"",
                "\"retryAfterSeconds\":3", "\"title\":\"Too Many Requests\"");
        assertThat(ProblemDetailBody.quote("\u0001\t\\")).isEqualTo("\"\\u0001\\t\\\\\"");
    }

    @Test
    void policyRegistryMatchesAndValidates() {
        RateLimitProperties.Policy p = new RateLimitProperties.Policy();
        p.setPaths(List.of("/api/**"));
        p.setExcludePaths(List.of("/api/health"));
        p.setPermits(10);
        PolicyRegistry registry = new PolicyRegistry(List.of(p));
        assertThat(registry.match("/api/users")).hasSize(1);
        assertThat(registry.match("/api/users").get(0).rule().name()).isEqualTo("policy-0");
        assertThat(registry.match("/api/health")).isEmpty();
        assertThat(registry.match("/other")).isEmpty();
        assertThat(registry.match("")).isEmpty();
        assertThat(registry.describe()).hasSize(1);
        assertThat(new PolicyRegistry(null).isEmpty()).isTrue();

        RateLimitProperties.Policy noPaths = new RateLimitProperties.Policy();
        noPaths.setPermits(1);
        assertThatThrownBy(() -> new PolicyRegistry(List.of(noPaths))).isInstanceOf(IllegalStateException.class);
        RateLimitProperties.Policy noWindow = new RateLimitProperties.Policy();
        noWindow.setPaths(List.of("/x"));
        noWindow.setPermits(1);
        noWindow.setWindow(Duration.ZERO);
        assertThatThrownBy(() -> new PolicyRegistry(List.of(noWindow))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void evaluatorReportsMostRestrictiveAndCountsMetrics() {
        SimpleRateLimitMetrics metrics = new SimpleRateLimitMetrics("caffeine");
        var store = new org.amyth.core.store.caffeine.CaffeineRateLimitStore(100);
        var limiter = new org.amyth.core.algo.SlidingWindowRateLimiter(store, null);
        RateLimitEvaluator evaluator = new RateLimitEvaluator(limiter, metrics, true);
        var wide = new RateLimitEvaluator.Check(new org.amyth.core.model.LimitRule("wide", 10, Duration.ofMinutes(1)), "k", true, 429);
        var narrow = new RateLimitEvaluator.Check(new org.amyth.core.model.LimitRule("narrow", 1, Duration.ofMinutes(1)), "k", true, 429);
        var first = evaluator.evaluate(List.of(wide, narrow));
        assertThat(first.rejected()).isFalse();
        assertThat(first.headerResult().limit()).isEqualTo(1);
        var second = evaluator.evaluate(List.of(wide, narrow));
        assertThat(second.rejected()).isTrue();
        assertThat(second.rejection().rule()).isEqualTo("narrow");
        assertThat(metrics.allowedTotal()).isEqualTo(3);
        assertThat(metrics.blockedTotal()).isEqualTo(1);
        new RateLimitEvaluator(limiter, metrics, false).evaluate(List.of(wide))
                .writeHeaders((n, v) -> { throw new AssertionError("headers disabled"); });
    }
}
