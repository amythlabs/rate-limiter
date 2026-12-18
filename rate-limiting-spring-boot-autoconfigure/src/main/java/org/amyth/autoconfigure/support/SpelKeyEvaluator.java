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

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.SimpleEvaluationContext;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Evaluates {@code @RateLimit(key = ...)} expressions. Expressions are parsed once and run in a
 * restricted context: read-only data access plus instance methods on {@code #request}; no type
 * references, constructors or bean access.
 */
public final class SpelKeyEvaluator {

    private static final Log LOG = LogFactory.getLog(SpelKeyEvaluator.class);

    private final ExpressionParser parser = new SpelExpressionParser();
    private final Map<String, Expression> cache = new ConcurrentHashMap<>();
    private final Set<String> warned = ConcurrentHashMap.newKeySet();

    /**
     * Evaluates an expression.
     *
     * @param expression the SpEL expression
     * @param request    the request, available as {@code #request}
     * @return the result as text, or {@code null} if empty or the expression failed
     */
    public String evaluate(String expression, Object request) {
        try {
            Expression parsed = cache.computeIfAbsent(expression, parser::parseExpression);
            SimpleEvaluationContext context = SimpleEvaluationContext.forReadOnlyDataBinding()
                    .withInstanceMethods().build();
            context.setVariable("request", request);
            Object value = parsed.getValue(context);
            return value == null ? null : value.toString();
        } catch (RuntimeException e) {
            if (warned.add(expression)) {
                LOG.warn("Rate-limit key expression failed, falling back to client IP: " + expression, e);
            }
            return null;
        }
    }
}
