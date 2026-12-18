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

package org.amyth.autoconfigure;

import org.amyth.autoconfigure.metrics.RateLimitMetrics;
import org.amyth.autoconfigure.metrics.RateLimitMetricsBinder;
import org.amyth.autoconfigure.reactive.RateLimitAnnotationWebFilter;
import org.amyth.autoconfigure.reactive.RateLimitPolicyWebFilter;
import org.amyth.autoconfigure.servlet.DefaultRateLimitExceededHandler;
import org.amyth.autoconfigure.servlet.RateLimitExceededHandler;
import org.amyth.autoconfigure.servlet.RateLimitInterceptor;
import org.amyth.autoconfigure.servlet.RateLimitPolicyFilter;
import org.amyth.autoconfigure.support.PolicyRegistry;
import org.amyth.core.api.RateLimitStore;
import org.amyth.core.api.RateLimiter;
import org.amyth.core.store.ResilientRateLimitStore;
import org.amyth.core.store.caffeine.CaffeineRateLimitStore;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class AutoConfigurationTest {

    private final WebApplicationContextRunner servlet = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RateLimitingAutoConfiguration.class));

    @Test
    void defaultsToCaffeineAndMicrometerMetrics() {
        servlet.run(ctx -> {
            assertThat(ctx).hasSingleBean(RateLimiter.class);
            assertThat(ctx.getBean(RateLimitStore.class)).isInstanceOf(CaffeineRateLimitStore.class);
            assertThat(ctx).hasSingleBean(RateLimitMetrics.class);
            assertThat(ctx.getBean(RateLimitMetrics.class)).isInstanceOf(RateLimitMetricsBinder.class);
            assertThat(ctx.getBean(RateLimitExceededHandler.class)).isInstanceOf(DefaultRateLimitExceededHandler.class);
            assertThat(ctx).hasSingleBean(RateLimitInterceptor.class);
            assertThat(ctx).hasSingleBean(RateLimitPolicyFilter.class);
            assertThat(ctx.getBean(PolicyRegistry.class).isEmpty()).isTrue();
        });
    }

    @Test
    void canBeDisabled() {
        servlet.withPropertyValues("ratelimit.enabled=false")
                .run(ctx -> assertThat(ctx).doesNotHaveBean(RateLimiter.class));
    }

    @Test
    void redisBackendIsWrappedForResilience() {
        servlet.withPropertyValues("ratelimit.backend=redis")
                // Template with a connection factory that is never started: nothing connects to Redis here.
                .withBean(StringRedisTemplate.class, () -> new StringRedisTemplate(new LettuceConnectionFactory()))
                .run(ctx -> assertThat(ctx.getBean(RateLimitStore.class)).isInstanceOf(ResilientRateLimitStore.class));
    }

    @Test
    void userBeansReplaceDefaults() {
        RateLimitExceededHandler custom = (req, res, rej) -> res.setStatus(418);
        servlet.withBean(RateLimitExceededHandler.class, () -> custom)
                .run(ctx -> assertThat(ctx.getBean(RateLimitExceededHandler.class)).isSameAs(custom));
    }

    @Test
    void invalidPolicyFailsStartup() {
        servlet.withPropertyValues("ratelimit.policies[0].paths=/x/**", "ratelimit.policies[0].permits=0")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void reactiveAppsGetWebFilters() {
        new ReactiveWebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RateLimitingAutoConfiguration.class))
                .run(ctx -> {
                    assertThat(ctx).hasSingleBean(RateLimitPolicyWebFilter.class);
                    assertThat(ctx).hasSingleBean(RateLimitAnnotationWebFilter.class);
                    assertThat(ctx).doesNotHaveBean(RateLimitInterceptor.class);
                });
    }

    @Test
    void nonWebAppsGetOnlyCoreBeans() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RateLimitingAutoConfiguration.class))
                .run(ctx -> {
                    assertThat(ctx).hasSingleBean(RateLimiter.class);
                    assertThat(ctx).doesNotHaveBean(RateLimitInterceptor.class);
                    assertThat(ctx).doesNotHaveBean(RateLimitPolicyWebFilter.class);
                });
    }
}
