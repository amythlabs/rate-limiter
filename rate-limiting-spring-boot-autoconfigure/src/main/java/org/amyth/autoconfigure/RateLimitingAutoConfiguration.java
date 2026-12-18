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

import org.amyth.autoconfigure.actuator.RateLimitEndpoint;
import org.amyth.autoconfigure.metrics.RateLimitMetrics;
import org.amyth.autoconfigure.metrics.RateLimitMetricsBinder;
import org.amyth.autoconfigure.metrics.SimpleRateLimitMetrics;
import org.amyth.autoconfigure.reactive.DefaultReactiveRateLimitExceededHandler;
import org.amyth.autoconfigure.reactive.RateLimitAnnotationWebFilter;
import org.amyth.autoconfigure.reactive.RateLimitPolicyWebFilter;
import org.amyth.autoconfigure.reactive.ReactiveRateLimitExceededHandler;
import org.amyth.autoconfigure.servlet.DefaultRateLimitExceededHandler;
import org.amyth.autoconfigure.servlet.RateLimitExceededHandler;
import org.amyth.autoconfigure.servlet.RateLimitInterceptor;
import org.amyth.autoconfigure.servlet.RateLimitPolicyFilter;
import org.amyth.autoconfigure.servlet.RateLimitWebMvcConfigurer;
import org.amyth.autoconfigure.store.redis.RedisRateLimitStore;
import org.amyth.autoconfigure.support.AnnotationRules;
import org.amyth.autoconfigure.support.PolicyRegistry;
import org.amyth.autoconfigure.support.RateLimitEvaluator;
import org.amyth.autoconfigure.support.SpelKeyEvaluator;
import org.amyth.core.algo.SlidingWindowRateLimiter;
import org.amyth.core.api.RateLimitStore;
import org.amyth.core.api.RateLimiter;
import org.amyth.core.net.ClientIpResolver;
import org.amyth.core.store.ResilientRateLimitStore;
import org.amyth.core.store.caffeine.CaffeineRateLimitStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.actuate.autoconfigure.endpoint.condition.ConditionalOnAvailableEndpoint;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.reactive.result.method.annotation.RequestMappingHandlerMapping;

import java.time.Clock;
import java.util.Locale;

/**
 * Auto-configuration for rate limiting.
 *
 * <p>Every optional integration (Redis, Micrometer, Actuator, MVC, WebFlux) lives in its own
 * nested configuration guarded by {@code @ConditionalOnClass}, so a missing optional library never
 * breaks the application. Nested configurations are registered before the outer bean methods,
 * which lets the outer {@code @ConditionalOnMissingBean} defaults step aside.</p>
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "ratelimit", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitingAutoConfiguration {

    /** Order of the annotation WebFilter: after Spring Security's WebFilterChainProxy (-100). */
    static final int ANNOTATION_WEB_FILTER_ORDER = 0;

    /** Creates the auto-configuration. */
    public RateLimitingAutoConfiguration() {
    }

    /* ---------- Redis (only when Spring Data Redis is present) ---------- */

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.data.redis.core.StringRedisTemplate")
    static class RedisStoreConfiguration {

        @Bean
        @ConditionalOnMissingBean
        RedisRateLimitStoreFactory redisRateLimitStoreFactory(ObjectProvider<StringRedisTemplate> templates,
                                                              RateLimitProperties props) {
            return () -> new RedisRateLimitStore(templates.getObject(), props.getRedisKeyPrefix());
        }
    }

    /* ---------- Metrics (Micrometer when present) ---------- */

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "io.micrometer.core.instrument.MeterRegistry")
    static class MicrometerConfiguration {

        @Bean
        @ConditionalOnMissingBean(RateLimitMetrics.class)
        RateLimitMetricsBinder rateLimitMetrics(RateLimitProperties props) {
            return new RateLimitMetricsBinder(backendTag(props));
        }
    }

    @Bean
    @ConditionalOnMissingBean(RateLimitMetrics.class)
    RateLimitMetrics simpleRateLimitMetrics(RateLimitProperties props) {
        return new SimpleRateLimitMetrics(backendTag(props));
    }

    /* ---------- Core beans ---------- */

    @Bean
    @ConditionalOnMissingBean
    ClientIpResolver rateLimitClientIpResolver(RateLimitProperties props) {
        return new ClientIpResolver(props.getClientIp().getTrustedProxies(), props.getClientIp().getHeader());
    }

    @Bean
    @ConditionalOnMissingBean(RateLimitStore.class)
    RateLimitStore rateLimitStore(RateLimitProperties props,
                                  ObjectProvider<RedisRateLimitStoreFactory> redisFactory,
                                  RateLimitMetrics metrics) {
        RateLimitStore local = new CaffeineRateLimitStore(props.getCaffeineMaxSize());
        if (props.getBackend() != RateLimitProperties.Backend.REDIS) {
            return local;
        }
        RedisRateLimitStoreFactory factory = redisFactory.getIfAvailable();
        if (factory == null) {
            throw new IllegalStateException("ratelimit.backend=REDIS but Spring Data Redis is not on the classpath. "
                    + "Add spring-boot-starter-data-redis and configure spring.data.redis.*");
        }
        return new ResilientRateLimitStore(factory.create(), local, props.getFailMode(), e -> metrics.storeError());
    }

    @Bean
    @ConditionalOnMissingBean(RateLimiter.class)
    RateLimiter rateLimiter(RateLimitStore store) {
        return new SlidingWindowRateLimiter(store, Clock.systemUTC());
    }

    @Bean
    @ConditionalOnMissingBean
    PolicyRegistry rateLimitPolicyRegistry(RateLimitProperties props) {
        return new PolicyRegistry(props.getPolicies());
    }

    @Bean
    @ConditionalOnMissingBean
    AnnotationRules rateLimitAnnotationRules() {
        return new AnnotationRules();
    }

    @Bean
    @ConditionalOnMissingBean
    SpelKeyEvaluator rateLimitSpelKeyEvaluator() {
        return new SpelKeyEvaluator();
    }

    @Bean
    @ConditionalOnMissingBean
    RateLimitEvaluator rateLimitEvaluator(RateLimiter limiter, RateLimitMetrics metrics, RateLimitProperties props) {
        return new RateLimitEvaluator(limiter, metrics, props.isSendHeaders());
    }

    /* ---------- Spring MVC ---------- */

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnClass(name = "org.springframework.web.servlet.config.annotation.WebMvcConfigurer")
    static class ServletConfiguration {

        @Bean
        @ConditionalOnMissingBean
        RateLimitExceededHandler rateLimitExceededHandler() {
            return new DefaultRateLimitExceededHandler();
        }

        @Bean
        RateLimitInterceptor rateLimitInterceptor(AnnotationRules rules, RateLimitEvaluator evaluator,
                                                  ClientIpResolver ipResolver, SpelKeyEvaluator spel,
                                                  RateLimitExceededHandler handler) {
            return new RateLimitInterceptor(rules, evaluator, ipResolver, spel, handler);
        }

        @Bean
        RateLimitWebMvcConfigurer rateLimitWebMvcConfigurer(RateLimitInterceptor interceptor) {
            return new RateLimitWebMvcConfigurer(interceptor);
        }

        @Bean
        RateLimitPolicyFilter rateLimitPolicyFilter(PolicyRegistry policies, RateLimitEvaluator evaluator,
                                                    ClientIpResolver ipResolver, RateLimitExceededHandler handler,
                                                    RateLimitProperties props) {
            return new RateLimitPolicyFilter(policies, evaluator, ipResolver, handler, props.getFilterOrder());
        }
    }

    /* ---------- Spring WebFlux ---------- */

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
    @ConditionalOnClass(name = {
            "org.springframework.web.server.WebFilter",
            "reactor.core.publisher.Mono",
            "org.springframework.web.reactive.result.method.annotation.RequestMappingHandlerMapping"
    })
    static class ReactiveConfiguration {

        @Bean
        @ConditionalOnMissingBean
        ReactiveRateLimitExceededHandler reactiveRateLimitExceededHandler() {
            return new DefaultReactiveRateLimitExceededHandler();
        }

        @Bean
        RateLimitPolicyWebFilter rateLimitPolicyWebFilter(PolicyRegistry policies, RateLimitEvaluator evaluator,
                                                          ClientIpResolver ipResolver,
                                                          ReactiveRateLimitExceededHandler handler,
                                                          RateLimitProperties props) {
            return new RateLimitPolicyWebFilter(policies, evaluator, ipResolver, handler, props.getFilterOrder());
        }

        @Bean
        RateLimitAnnotationWebFilter rateLimitAnnotationWebFilter(
                @Qualifier("requestMappingHandlerMapping") ObjectProvider<RequestMappingHandlerMapping> mapping,
                AnnotationRules rules, RateLimitEvaluator evaluator, ClientIpResolver ipResolver,
                SpelKeyEvaluator spel, ReactiveRateLimitExceededHandler handler) {
            return new RateLimitAnnotationWebFilter(mapping, rules, evaluator, ipResolver, spel, handler,
                    ANNOTATION_WEB_FILTER_ORDER);
        }
    }

    /* ---------- Actuator ---------- */

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = {
            "org.springframework.boot.actuate.endpoint.annotation.Endpoint",
            "org.springframework.boot.actuate.autoconfigure.endpoint.condition.ConditionalOnAvailableEndpoint"
    })
    static class ActuatorConfiguration {

        @Bean
        @ConditionalOnMissingBean
        @ConditionalOnAvailableEndpoint(endpoint = RateLimitEndpoint.class)
        RateLimitEndpoint rateLimitEndpoint(RateLimitMetrics metrics, PolicyRegistry policies) {
            return new RateLimitEndpoint(metrics, policies);
        }
    }

    static String backendTag(RateLimitProperties props) {
        return props.getBackend().name().toLowerCase(Locale.ROOT);
    }
}
