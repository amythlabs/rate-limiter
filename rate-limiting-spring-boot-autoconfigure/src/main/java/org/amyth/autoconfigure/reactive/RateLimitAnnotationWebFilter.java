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

package org.amyth.autoconfigure.reactive;

import org.amyth.autoconfigure.support.AnnotationRules;
import org.amyth.autoconfigure.support.AnnotationRules.AnnotatedRule;
import org.amyth.autoconfigure.support.RateLimitEvaluator;
import org.amyth.autoconfigure.support.RateLimitEvaluator.Check;
import org.amyth.autoconfigure.support.RateLimitKeys;
import org.amyth.autoconfigure.support.SpelKeyEvaluator;
import org.amyth.core.annotation.RateLimit;
import org.amyth.core.api.KeyStrategy;
import org.amyth.core.net.ClientIpResolver;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.Ordered;
import org.springframework.web.cors.reactive.CorsUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.reactive.result.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.security.Principal;
import java.util.ArrayList;
import java.util.List;

/**
 * Applies {@link RateLimit} annotations on WebFlux handler methods. The handler is found through
 * the application's {@link RequestMappingHandlerMapping}, so every mapping feature (path
 * variables, consumes/produces, headers) works. Runs after Spring Security by default, so the
 * authenticated principal is available for {@link KeyStrategy#USER}.
 */
public class RateLimitAnnotationWebFilter implements WebFilter, Ordered {

    private final ObjectProvider<RequestMappingHandlerMapping> handlerMapping;
    private final AnnotationRules rules;
    private final RateLimitEvaluator evaluator;
    private final ClientIpResolver ipResolver;
    private final SpelKeyEvaluator spel;
    private final ReactiveRateLimitExceededHandler exceededHandler;
    private final int order;

    /**
     * @param handlerMapping  the application's request mapping (looked up lazily)
     * @param rules           annotation rule cache
     * @param evaluator       the evaluator
     * @param ipResolver      client IP resolver
     * @param spel            SpEL key evaluator
     * @param exceededHandler writes rejections
     * @param order           filter order
     */
    public RateLimitAnnotationWebFilter(ObjectProvider<RequestMappingHandlerMapping> handlerMapping,
                                        AnnotationRules rules, RateLimitEvaluator evaluator,
                                        ClientIpResolver ipResolver, SpelKeyEvaluator spel,
                                        ReactiveRateLimitExceededHandler exceededHandler, int order) {
        this.handlerMapping = handlerMapping;
        this.rules = rules;
        this.evaluator = evaluator;
        this.ipResolver = ipResolver;
        this.spel = spel;
        this.exceededHandler = exceededHandler;
        this.order = order;
    }

    @Override
    public int getOrder() {
        return order;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        RequestMappingHandlerMapping mapping = handlerMapping.getIfAvailable();
        if (mapping == null || CorsUtils.isPreFlightRequest(exchange.getRequest())) {
            return chain.filter(exchange);
        }
        return mapping.getHandler(exchange)
                .onErrorResume(e -> Mono.empty())
                .flatMap(handler -> handler instanceof HandlerMethod hm
                        ? Mono.just(rules.forMethod(hm.getMethod(), hm.getBeanType()))
                        : Mono.<List<AnnotatedRule>>empty())
                .filter(found -> !found.isEmpty())
                .flatMap(found -> checks(exchange, found))
                .flatMap(checks -> Mono.fromCallable(() -> evaluator.evaluate(checks))
                        .subscribeOn(Schedulers.boundedElastic()))
                .flatMap(outcome -> {
                    outcome.writeHeaders((name, value) -> exchange.getResponse().getHeaders().set(name, value));
                    return outcome.rejected()
                            ? exceededHandler.handle(exchange, outcome.rejection()).thenReturn(Boolean.FALSE)
                            : Mono.just(Boolean.TRUE);
                })
                .defaultIfEmpty(Boolean.TRUE)
                .flatMap(proceed -> proceed ? chain.filter(exchange) : Mono.<Void>empty());
    }

    private Mono<List<Check>> checks(ServerWebExchange exchange, List<AnnotatedRule> found) {
        boolean needsUser = found.stream().anyMatch(ar ->
                ar.annotation().key().isBlank() && ar.annotation().strategy() == KeyStrategy.USER);
        Mono<String> user = needsUser
                ? exchange.getPrincipal().map(Principal::getName).defaultIfEmpty("")
                : Mono.just("");
        return user.map(userName -> {
            String ip = ReactiveRequests.clientIp(exchange, ipResolver);
            List<Check> checks = new ArrayList<>(found.size());
            for (AnnotatedRule ar : found) {
                RateLimit rl = ar.annotation();
                checks.add(new Check(ar.rule(), key(exchange, rl, ip, userName), rl.sendHeaders(), rl.httpStatus()));
            }
            return checks;
        });
    }

    private String key(ServerWebExchange exchange, RateLimit rl, String ip, String userName) {
        if (!rl.key().isBlank()) {
            return RateLimitKeys.forExpression(spel.evaluate(rl.key(), exchange.getRequest()), ip);
        }
        String raw = switch (rl.strategy()) {
            case IP, CUSTOM -> null;
            case HEADER -> ReactiveRequests.header(exchange.getRequest(), rl.strategyArg());
            case COOKIE -> ReactiveRequests.cookie(exchange.getRequest(), rl.strategyArg());
            case USER -> userName;
        };
        return RateLimitKeys.forStrategy(rl.strategy(), raw, ip);
    }
}
