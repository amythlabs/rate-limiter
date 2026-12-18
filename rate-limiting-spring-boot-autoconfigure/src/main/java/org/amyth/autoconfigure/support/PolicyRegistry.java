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
import org.amyth.core.model.LimitRule;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Path-based policies from {@code ratelimit.policies}, compiled once at startup.
 * Invalid configuration fails the application start with a clear message.
 */
public final class PolicyRegistry {

    /**
     * A compiled policy.
     *
     * @param rule       the rule (name, permits, window)
     * @param include    paths it applies to
     * @param exclude    paths it skips
     * @param httpStatus status on rejection
     */
    public record CompiledPolicy(LimitRule rule, List<PathPattern> include, List<PathPattern> exclude, int httpStatus) {

        boolean matches(PathContainer path) {
            for (PathPattern p : exclude) {
                if (p.matches(path)) return false;
            }
            for (PathPattern p : include) {
                if (p.matches(path)) return true;
            }
            return false;
        }
    }

    private final List<CompiledPolicy> policies;

    /**
     * Compiles the policies.
     *
     * @param configured policies from configuration (may be null)
     */
    public PolicyRegistry(List<RateLimitProperties.Policy> configured) {
        List<CompiledPolicy> out = new ArrayList<>();
        if (configured != null) {
            PathPatternParser parser = PathPatternParser.defaultInstance;
            for (int i = 0; i < configured.size(); i++) {
                RateLimitProperties.Policy p = configured.get(i);
                String name = p.getName() == null || p.getName().isBlank() ? "policy-" + i : p.getName().trim();
                if (p.getPaths() == null || p.getPaths().isEmpty()) {
                    throw new IllegalStateException("ratelimit.policies[" + i + "] (" + name + ") needs at least one path");
                }
                if (p.getPermits() < 1) {
                    throw new IllegalStateException("ratelimit.policies[" + i + "] (" + name + ") needs permits >= 1");
                }
                if (p.getWindow() == null || p.getWindow().toMillis() < 1) {
                    throw new IllegalStateException("ratelimit.policies[" + i + "] (" + name + ") needs a positive window");
                }
                List<PathPattern> include = p.getPaths().stream().map(parser::parse).toList();
                List<PathPattern> exclude = p.getExcludePaths() == null ? List.of()
                        : p.getExcludePaths().stream().map(parser::parse).toList();
                out.add(new CompiledPolicy(new LimitRule(name, p.getPermits(), p.getWindow()),
                        include, exclude, p.getHttpStatus()));
            }
        }
        this.policies = List.copyOf(out);
    }

    /** @return true when no policies are configured */
    public boolean isEmpty() {
        return policies.isEmpty();
    }

    /**
     * Policies that apply to a path.
     *
     * @param path the path within the application, e.g. {@code /api/users}
     * @return matching policies, in configuration order
     */
    public List<CompiledPolicy> match(String path) {
        if (policies.isEmpty()) return List.of();
        PathContainer container = PathContainer.parsePath(path == null || path.isEmpty() ? "/" : path);
        List<CompiledPolicy> out = new ArrayList<>(1);
        for (CompiledPolicy p : policies) {
            if (p.matches(container)) out.add(p);
        }
        return out;
    }

    /** @return a description of the policies for the actuator endpoint */
    public List<Map<String, Object>> describe() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (CompiledPolicy p : policies) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", p.rule().name());
            m.put("permits", p.rule().permits());
            m.put("window", p.rule().window().toString());
            m.put("paths", p.include().stream().map(PathPattern::getPatternString).toList());
            m.put("excludePaths", p.exclude().stream().map(PathPattern::getPatternString).toList());
            out.add(m);
        }
        return out;
    }
}
