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

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.amyth.autoconfigure.support.PolicyRegistry;
import org.amyth.autoconfigure.support.PolicyRegistry.CompiledPolicy;
import org.amyth.autoconfigure.support.RateLimitEvaluator;
import org.amyth.autoconfigure.support.RateLimitEvaluator.Check;
import org.amyth.autoconfigure.support.RateLimitEvaluator.Outcome;
import org.amyth.autoconfigure.support.RateLimitKeys;
import org.amyth.core.net.ClientIpResolver;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Applies {@code ratelimit.policies} (path-based, per client IP). Runs early in the filter chain
 * (before Spring Security by default), so floods are rejected before authentication work.
 */
public class RateLimitPolicyFilter extends OncePerRequestFilter implements Ordered {

    private final PolicyRegistry policies;
    private final RateLimitEvaluator evaluator;
    private final ClientIpResolver ipResolver;
    private final RateLimitExceededHandler exceededHandler;
    private final int order;

    /**
     * @param policies        compiled policies
     * @param evaluator       the evaluator
     * @param ipResolver      client IP resolver
     * @param exceededHandler writes rejections
     * @param order           filter order
     */
    public RateLimitPolicyFilter(PolicyRegistry policies, RateLimitEvaluator evaluator, ClientIpResolver ipResolver,
                                 RateLimitExceededHandler exceededHandler, int order) {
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
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return policies.isEmpty() || CorsUtils.isPreFlightRequest(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        List<CompiledPolicy> matched = policies.match(ServletRequests.path(request));
        if (matched.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        String key = RateLimitKeys.ip(ServletRequests.clientIp(request, ipResolver));
        List<Check> checks = new ArrayList<>(matched.size());
        for (CompiledPolicy p : matched) {
            checks.add(new Check(p.rule(), key, true, p.httpStatus()));
        }
        Outcome outcome = evaluator.evaluate(checks);
        outcome.writeHeaders(response::setHeader);
        if (outcome.rejected()) {
            exceededHandler.handle(request, response, outcome.rejection());
            return;
        }
        chain.doFilter(request, response);
    }
}
