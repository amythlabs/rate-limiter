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

import org.amyth.core.annotation.RateLimit;
import org.amyth.core.model.LimitRule;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.util.ClassUtils;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reads {@link RateLimit} annotations from handler methods once and caches the rules.
 * Method-level annotations replace class-level ones.
 */
public final class AnnotationRules {

    /**
     * A rule built from one annotation.
     *
     * @param rule       the rule
     * @param annotation the source annotation (strategy, key, headers, status)
     */
    public record AnnotatedRule(LimitRule rule, RateLimit annotation) {
    }

    private final Map<Method, List<AnnotatedRule>> cache = new ConcurrentHashMap<>();

    /**
     * Rules for a handler method.
     *
     * @param method   the handler method
     * @param beanType the controller class
     * @return the rules, empty when the method isn't rate-limited
     */
    public List<AnnotatedRule> forMethod(Method method, Class<?> beanType) {
        return cache.computeIfAbsent(method, m -> build(m, beanType));
    }

    private static List<AnnotatedRule> build(Method method, Class<?> beanType) {
        Class<?> type = ClassUtils.getUserClass(beanType);
        Set<RateLimit> found = AnnotatedElementUtils.findMergedRepeatableAnnotations(method, RateLimit.class);
        if (found.isEmpty()) {
            found = AnnotatedElementUtils.findMergedRepeatableAnnotations(type, RateLimit.class);
        }
        if (found.isEmpty()) return List.of();
        String base = type.getSimpleName() + "#" + method.getName();
        List<AnnotatedRule> rules = new ArrayList<>(found.size());
        int i = 0;
        for (RateLimit rl : found) {
            String name = !rl.name().isBlank() ? rl.name().trim() : (found.size() == 1 ? base : base + "#" + i);
            Duration window = Duration.of(rl.window(), rl.unit().toChronoUnit());
            rules.add(new AnnotatedRule(new LimitRule(name, rl.permits(), window), rl));
            i++;
        }
        return List.copyOf(rules);
    }
}
