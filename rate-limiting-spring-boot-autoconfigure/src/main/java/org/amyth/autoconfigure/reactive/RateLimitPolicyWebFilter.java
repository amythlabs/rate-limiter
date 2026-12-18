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

import org.amyth.autoconfigure.support.PolicyRegistry;
import org.amyth.autoconfigure.support.PolicyRegistry.CompiledPolicy;
import org.amyth.autoconfigure.support.RateLimitEvaluator;
import org.amyth.autoconfigure.support.RateLimitEvaluator.Check;
import org.amyth.autoconfigure.support.RateLimitKeys;
import org.amyth.core.net.ClientIpResolver;
import org.springframework.core.Ordered;
import org.springframework.web.cors.reactive.CorsUtils;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.ArrayList;
import java.util.List;

/**
 * Applies {@code ratelimit.policies} in WebFlux. Runs before Spring Security by default. Store
 * calls run on the bounded-elastic scheduler so a remote store never blocks an event-loop thread.
 */
public class RateLimitPolicyWebFilter implements WebFilter, Ordered {

    private final PolicyRegistry policies;
    private final RateLimitEvaluator evaluator;
    private final ClientIpResolver ipResolver;
    private final ReactiveRateLimitExceededHandler exceededHandler;
    private final int order;

    /**
     * @param policies        compiled policies
     * @param evaluator       the evaluator
     * @param ipResolver      client IP resolver
     * @param exceededHandler writes rejections
     * @param order           filter order
     */
    public RateLimitPolicyWebFilter(PolicyRegistry policies, RateLimitEvaluator evaluator, ClientIpResolver ipResolver,
                                    ReactiveRateLimitExceededHandler exceededHandler, int order) {
        this.policies = policies;
        this.evaluator = evaluator;
        this.ipResolver = ipResolver;
        this.exceededHandler = exceededHandler;
        this.order = order;
    }

    @Override
    public int getOrder() {
        return order;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        if (policies.isEmpty() || CorsUtils.isPreFlightRequest(exchange.getRequest())) {
            return chain.filter(exchange);
        }
        List<CompiledPolicy> matched =
                policies.match(exchange.getRequest().getPath().pathWithinApplication().value());
        if (matched.isEmpty()) return chain.filter(exchange);

        String key = RateLimitKeys.ip(ReactiveRequests.clientIp(exchange, ipResolver));
        List<Check> checks = new ArrayList<>(matched.size());
        for (CompiledPolicy p : matched) {
            checks.add(new Check(p.rule(), key, true, p.httpStatus()));
        }
        return Mono.fromCallable(() -> evaluator.evaluate(checks))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMap(outcome -> {
                    outcome.writeHeaders((name, value) -> exchange.getResponse().getHeaders().set(name, value));
                    return outcome.rejected()
                            ? exceededHandler.handle(exchange, outcome.rejection())
                            : chain.filter(exchange);
                });
    }
}
