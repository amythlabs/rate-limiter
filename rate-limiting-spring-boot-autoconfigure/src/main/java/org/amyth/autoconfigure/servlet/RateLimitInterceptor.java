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

package org.amyth.autoconfigure.servlet;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.amyth.autoconfigure.support.AnnotationRules;
import org.amyth.autoconfigure.support.AnnotationRules.AnnotatedRule;
import org.amyth.autoconfigure.support.RateLimitEvaluator;
import org.amyth.autoconfigure.support.RateLimitEvaluator.Check;
import org.amyth.autoconfigure.support.RateLimitEvaluator.Outcome;
import org.amyth.autoconfigure.support.RateLimitKeys;
import org.amyth.autoconfigure.support.SpelKeyEvaluator;
import org.amyth.core.annotation.RateLimit;
import org.amyth.core.net.ClientIpResolver;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.ArrayList;
import java.util.List;

/**
 * Applies {@link RateLimit} annotations on MVC handler methods. Runs after the servlet filter
 * chain, so the authenticated user (Spring Security) is available for
 * {@link org.amyth.core.api.KeyStrategy#USER}.
 */
public class RateLimitInterceptor implements HandlerInterceptor {

    private final AnnotationRules rules;
    private final RateLimitEvaluator evaluator;
    private final ClientIpResolver ipResolver;
    private final SpelKeyEvaluator spel;
    private final RateLimitExceededHandler exceededHandler;

    /**
     * @param rules           annotation rule cache
     * @param evaluator       the evaluator
     * @param ipResolver      client IP resolver
     * @param spel            SpEL key evaluator
     * @param exceededHandler writes rejections
     */
    public RateLimitInterceptor(AnnotationRules rules, RateLimitEvaluator evaluator, ClientIpResolver ipResolver,
                                SpelKeyEvaluator spel, RateLimitExceededHandler exceededHandler) {
        this.rules = rules;
        this.evaluator = evaluator;
        this.ipResolver = ipResolver;
        this.spel = spel;
        this.exceededHandler = exceededHandler;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if (!(handler instanceof HandlerMethod hm)) return true;
        List<AnnotatedRule> found = rules.forMethod(hm.getMethod(), hm.getBeanType());
        if (found.isEmpty()) return true;

        String ip = ServletRequests.clientIp(request, ipResolver);
        List<Check> checks = new ArrayList<>(found.size());
        for (AnnotatedRule ar : found) {
            RateLimit rl = ar.annotation();
            checks.add(new Check(ar.rule(), key(request, rl, ip), rl.sendHeaders(), rl.httpStatus()));
        }
        Outcome outcome = evaluator.evaluate(checks);
        outcome.writeHeaders(response::setHeader);
        if (outcome.rejected()) {
            exceededHandler.handle(request, response, outcome.rejection());
            return false;
        }
        return true;
    }

    private String key(HttpServletRequest request, RateLimit rl, String ip) {
        if (!rl.key().isBlank()) {
            return RateLimitKeys.forExpression(spel.evaluate(rl.key(), request), ip);
        }
        String raw = switch (rl.strategy()) {
            case IP, CUSTOM -> null;
            case HEADER -> ServletRequests.header(request, rl.strategyArg());
            case COOKIE -> ServletRequests.cookie(request, rl.strategyArg());
            case USER -> ServletRequests.user(request);
        };
        return RateLimitKeys.forStrategy(rl.strategy(), raw, ip);
    }
}
