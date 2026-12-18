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

package org.amyth.core.annotation;

import org.amyth.core.api.KeyStrategy;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.concurrent.TimeUnit;

/**
 * Rate-limits a controller method (or every method of a controller class).
 *
 * <p>Each annotation is an independent rule with its own counters. The annotation is
 * {@link Repeatable repeatable}, so one endpoint can have several limits, for example a short
 * burst limit and a longer daily limit, or one limit per IP and one per user:</p>
 *
 * <pre>{@code
 * @RateLimit(name = "login-ip",    permits = 5,  window = 1, unit = TimeUnit.MINUTES)
 * @RateLimit(name = "login-email", permits = 10, window = 1, unit = TimeUnit.HOURS,
 *            key = "#request.getParameter('email')")
 * @PostMapping("/login")
 * public Token login(...) { ... }
 * }</pre>
 *
 * <p><b>Keys.</b> Requests are grouped by {@link #strategy()} (client IP by default) or by the SpEL
 * {@link #key()} expression. When the chosen value is missing (no header, no cookie, anonymous
 * user, empty SpEL result) the limiter falls back to the client IP, so one client can never
 * exhaust a shared "unknown" bucket for everyone. Values other than IPs and user IDs are hashed
 * before they are stored, so secrets such as API keys never reach the backing store.</p>
 *
 * <p>Method-level annotations replace class-level ones for that method.</p>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
@Repeatable(RateLimits.class)
public @interface RateLimit {

    /**
     * Name of this rule. Counters are kept per rule, so two endpoints never share a budget.
     * Defaults to {@code ClassName#methodName}. Give rules a name when you want stable metric
     * tags, or when several endpoints should deliberately share one budget.
     *
     * @return the rule name, or empty for the default
     */
    String name() default "";

    /**
     * Maximum number of requests allowed per key within the window.
     *
     * @return permitted requests per window
     */
    long permits() default 60;

    /**
     * Length of the window, in {@link #unit()}.
     *
     * @return the window length
     */
    long window() default 60;

    /**
     * Time unit of {@link #window()}.
     *
     * @return the unit
     */
    TimeUnit unit() default TimeUnit.SECONDS;

    /**
     * SpEL expression that produces the key, evaluated against {@code #request}
     * ({@code HttpServletRequest} in MVC, {@code ServerHttpRequest} in WebFlux).
     * Takes precedence over {@link #strategy()}.
     * Example: {@code "#request.getHeader('X-Api-Key')"}.
     *
     * @return the SpEL expression, or empty to use the strategy
     */
    String key() default "";

    /**
     * How requests are grouped when no {@link #key()} is given.
     *
     * @return the key strategy
     */
    KeyStrategy strategy() default KeyStrategy.IP;

    /**
     * Argument for the strategy: the header name for {@link KeyStrategy#HEADER}, the cookie name
     * for {@link KeyStrategy#COOKIE}.
     *
     * @return the strategy argument
     */
    String strategyArg() default "";

    /**
     * Whether to add {@code X-RateLimit-*} and {@code Retry-After} headers.
     *
     * @return true to send headers
     */
    boolean sendHeaders() default true;

    /**
     * HTTP status used when the limit is exceeded.
     *
     * @return the status code (default 429)
     */
    int httpStatus() default 429;
}
