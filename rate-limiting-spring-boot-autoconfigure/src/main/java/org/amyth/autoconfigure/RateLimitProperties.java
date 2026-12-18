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

import org.amyth.core.store.ResilientRateLimitStore.FailMode;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Settings under the {@code ratelimit} prefix.
 *
 * <pre>{@code
 * ratelimit:
 *   backend: redis                 # caffeine (default) | redis
 *   fail-mode: fallback-local      # what to do when Redis fails: fallback-local | allow | deny
 *   client-ip:
 *     trusted-proxies: [10.0.0.0/8, 172.16.0.0/12]
 *     header: X-Forwarded-For      # or CF-Connecting-IP, X-Real-IP
 *   policies:                      # path-based limits, applied before Spring Security
 *     - name: api
 *       paths: ["/api/**"]
 *       permits: 300
 *       window: 1m
 * }</pre>
 */
@ConfigurationProperties("ratelimit")
public class RateLimitProperties {

    /** Where counters are stored. */
    public enum Backend {
        /** In-memory (per instance). */
        CAFFEINE,
        /** Redis, shared by all instances. */
        REDIS
    }

    /** Whether rate limiting is active. */
    private boolean enabled = true;

    /** Counter store. */
    private Backend backend = Backend.CAFFEINE;

    /** Behaviour when the Redis backend fails. */
    private FailMode failMode = FailMode.FALLBACK_LOCAL;

    /** Maximum counters held in memory (Caffeine backend and Redis fallback). */
    private long caffeineMaxSize = 200_000;

    /** Prefix for Redis keys. */
    private String redisKeyPrefix = "rl:";

    /** Global switch for X-RateLimit-* and Retry-After headers. */
    private boolean sendHeaders = true;

    /** Order of the policy filter; the default runs before Spring Security (-100). */
    private int filterOrder = -110;

    /** How the client IP is determined. */
    private ClientIp clientIp = new ClientIp();

    /** Path-based limits keyed by client IP. */
    private List<Policy> policies = new ArrayList<>();

    /** Client IP settings. */
    public static class ClientIp {

        /**
         * CIDR ranges of proxies allowed to set the client-IP header (load balancer, reverse
         * proxy, CDN). Empty means proxy headers are ignored and the remote address is used.
         */
        private List<String> trustedProxies = new ArrayList<>();

        /** Header with the client IP, read only from trusted proxies. Defaults to X-Forwarded-For. */
        private String header = "X-Forwarded-For";

        /** @return trusted proxy ranges */
        public List<String> getTrustedProxies() {
            return trustedProxies;
        }

        /** @param trustedProxies trusted proxy ranges */
        public void setTrustedProxies(List<String> trustedProxies) {
            this.trustedProxies = trustedProxies;
        }

        /** @return the client-IP header */
        public String getHeader() {
            return header;
        }

        /** @param header the client-IP header */
        public void setHeader(String header) {
            this.header = header;
        }
    }

    /** A path-based limit, keyed by client IP. */
    public static class Policy {

        /** Rule name (metrics tag and counter namespace). Defaults to policy-N. */
        private String name;

        /** Ant-style path patterns this policy applies to, e.g. /api/**. */
        private List<String> paths = new ArrayList<>();

        /** Paths excluded from this policy. */
        private List<String> excludePaths = new ArrayList<>();

        /** Requests allowed per window. */
        private long permits;

        /** Window length. */
        private Duration window = Duration.ofMinutes(1);

        /** Status returned when the limit is exceeded. */
        private int httpStatus = 429;

        /** @return the name */
        public String getName() {
            return name;
        }

        /** @param name the name */
        public void setName(String name) {
            this.name = name;
        }

        /** @return the path patterns */
        public List<String> getPaths() {
            return paths;
        }

        /** @param paths the path patterns */
        public void setPaths(List<String> paths) {
            this.paths = paths;
        }

        /** @return excluded path patterns */
        public List<String> getExcludePaths() {
            return excludePaths;
        }

        /** @param excludePaths excluded path patterns */
        public void setExcludePaths(List<String> excludePaths) {
            this.excludePaths = excludePaths;
        }

        /** @return permits per window */
        public long getPermits() {
            return permits;
        }

        /** @param permits permits per window */
        public void setPermits(long permits) {
            this.permits = permits;
        }

        /** @return the window */
        public Duration getWindow() {
            return window;
        }

        /** @param window the window */
        public void setWindow(Duration window) {
            this.window = window;
        }

        /** @return the rejection status */
        public int getHttpStatus() {
            return httpStatus;
        }

        /** @param httpStatus the rejection status */
        public void setHttpStatus(int httpStatus) {
            this.httpStatus = httpStatus;
        }
    }

    /** @return whether rate limiting is enabled */
    public boolean isEnabled() {
        return enabled;
    }

    /** @param enabled whether rate limiting is enabled */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** @return the backend */
    public Backend getBackend() {
        return backend;
    }

    /** @param backend the backend */
    public void setBackend(Backend backend) {
        this.backend = backend;
    }

    /** @return the fail mode */
    public FailMode getFailMode() {
        return failMode;
    }

    /** @param failMode the fail mode */
    public void setFailMode(FailMode failMode) {
        this.failMode = failMode;
    }

    /** @return max in-memory counters */
    public long getCaffeineMaxSize() {
        return caffeineMaxSize;
    }

    /** @param caffeineMaxSize max in-memory counters */
    public void setCaffeineMaxSize(long caffeineMaxSize) {
        this.caffeineMaxSize = caffeineMaxSize;
    }

    /** @return the Redis key prefix */
    public String getRedisKeyPrefix() {
        return redisKeyPrefix;
    }

    /** @param redisKeyPrefix the Redis key prefix */
    public void setRedisKeyPrefix(String redisKeyPrefix) {
        this.redisKeyPrefix = redisKeyPrefix;
    }

    /** @return whether headers are sent */
    public boolean isSendHeaders() {
        return sendHeaders;
    }

    /** @param sendHeaders whether headers are sent */
    public void setSendHeaders(boolean sendHeaders) {
        this.sendHeaders = sendHeaders;
    }

    /** @return the policy filter order */
    public int getFilterOrder() {
        return filterOrder;
    }

    /** @param filterOrder the policy filter order */
    public void setFilterOrder(int filterOrder) {
        this.filterOrder = filterOrder;
    }

    /** @return client IP settings */
    public ClientIp getClientIp() {
        return clientIp;
    }

    /** @param clientIp client IP settings */
    public void setClientIp(ClientIp clientIp) {
        this.clientIp = clientIp;
    }

    /** @return the policies */
    public List<Policy> getPolicies() {
        return policies;
    }

    /** @param policies the policies */
    public void setPolicies(List<Policy> policies) {
        this.policies = policies;
    }
}
