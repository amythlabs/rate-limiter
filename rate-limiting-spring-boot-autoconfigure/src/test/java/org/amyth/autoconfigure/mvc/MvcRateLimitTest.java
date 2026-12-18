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

package org.amyth.autoconfigure.mvc;

import org.amyth.autoconfigure.servlet.RateLimitPolicyFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Every test uses its own client IP (sent by the trusted proxy 127.0.0.1 in X-Forwarded-For), so
 * counters in the shared context never leak between tests.
 */
@SpringBootTest(properties = {
        "ratelimit.backend=caffeine",
        "ratelimit.client-ip.trusted-proxies=127.0.0.1/32",
        "ratelimit.policies[0].name=api",
        "ratelimit.policies[0].paths=/api/**",
        "ratelimit.policies[0].exclude-paths=/api/public/**",
        "ratelimit.policies[0].permits=2",
        "ratelimit.policies[0].window=1m"
})
class MvcRateLimitTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    RateLimitPolicyFilter policyFilter;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(policyFilter).build();
    }

    private static MockHttpServletRequestBuilder from(String clientIp, String path) {
        return get(path).header("X-Forwarded-For", clientIp);
    }

    @Test
    @DisplayName("Allows up to the limit, then 429 with headers and a problem body")
    void limitsByIp() throws Exception {
        for (int i = 3; i >= 1; i--) {
            mvc.perform(from("198.51.100.1", "/mvc/hello"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("X-RateLimit-Limit", "3"))
                    .andExpect(header().string("X-RateLimit-Remaining", String.valueOf(i - 1)));
        }
        mvc.perform(from("198.51.100.1", "/mvc/hello"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("X-RateLimit-Remaining", "0"))
                .andExpect(header().exists("Retry-After"))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.rule").value("TestMvcController#hello"))
                .andExpect(jsonPath("$.instance").value("/mvc/hello"));
    }

    @Test
    @DisplayName("Endpoints don't share counters")
    void separateCountersPerEndpoint() throws Exception {
        for (int i = 0; i < 3; i++) mvc.perform(from("198.51.100.2", "/mvc/hello")).andExpect(status().isOk());
        mvc.perform(from("198.51.100.2", "/mvc/hello")).andExpect(status().isTooManyRequests());
        mvc.perform(from("198.51.100.2", "/mvc/other")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Forged X-Forwarded-For from an untrusted client is ignored")
    void spoofedForwardedForIsIgnored() throws Exception {
        for (int i = 0; i < 3; i++) {
            mvc.perform(get("/mvc/hello").header("X-Forwarded-For", "10.9.9." + i)
                            .with(r -> { r.setRemoteAddr("203.0.113.50"); return r; }))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/mvc/hello").header("X-Forwarded-For", "10.9.9.99")
                        .with(r -> { r.setRemoteAddr("203.0.113.50"); return r; }))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("Different real clients behind the trusted proxy get separate buckets")
    void trustedProxyClientsAreSeparate() throws Exception {
        for (int i = 0; i < 3; i++) mvc.perform(from("198.51.100.3", "/mvc/hello")).andExpect(status().isOk());
        mvc.perform(from("198.51.100.3", "/mvc/hello")).andExpect(status().isTooManyRequests());
        mvc.perform(from("198.51.100.4", "/mvc/hello")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("SpEL keys are independent; a missing value falls back to the client IP")
    void keyExpression() throws Exception {
        String ip = "198.51.100.5";
        mvc.perform(from(ip, "/mvc/by-key").header("X-Api-Key", "A")).andExpect(status().isOk());
        mvc.perform(from(ip, "/mvc/by-key").header("X-Api-Key", "A")).andExpect(status().isOk());
        mvc.perform(from(ip, "/mvc/by-key").header("X-Api-Key", "A")).andExpect(status().isTooManyRequests());
        mvc.perform(from(ip, "/mvc/by-key").header("X-Api-Key", "B")).andExpect(status().isOk());
        // No header: keyed by IP, so other clients without the header are unaffected
        mvc.perform(from(ip, "/mvc/by-key")).andExpect(status().isOk());
        mvc.perform(from(ip, "/mvc/by-key")).andExpect(status().isOk());
        mvc.perform(from(ip, "/mvc/by-key")).andExpect(status().isTooManyRequests());
        mvc.perform(from("198.51.100.6", "/mvc/by-key")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("USER strategy keys by the authenticated principal")
    void perUser() throws Exception {
        String ip = "198.51.100.7";
        mvc.perform(from(ip, "/mvc/user").principal(() -> "alice")).andExpect(status().isOk());
        mvc.perform(from(ip, "/mvc/user").principal(() -> "alice")).andExpect(status().isOk());
        mvc.perform(from(ip, "/mvc/user").principal(() -> "alice")).andExpect(status().isTooManyRequests());
        mvc.perform(from(ip, "/mvc/user").principal(() -> "bob")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Repeated annotations are all enforced")
    void multipleLimits() throws Exception {
        String ip = "198.51.100.8";
        mvc.perform(from(ip, "/mvc/multi").header("X-Client", "c1")).andExpect(status().isOk());
        mvc.perform(from(ip, "/mvc/multi").header("X-Client", "c1"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.rule").value("multi-client"));
        mvc.perform(from(ip, "/mvc/multi").header("X-Client", "c2")).andExpect(status().isOk());
        mvc.perform(from(ip, "/mvc/multi").header("X-Client", "c3"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.rule").value("multi-ip"));
    }

    @Test
    @DisplayName("Class-level annotation applies to every method and shares a named budget")
    void classLevel() throws Exception {
        String ip = "198.51.100.9";
        mvc.perform(from(ip, "/mvc/class/a")).andExpect(status().isOk());
        mvc.perform(from(ip, "/mvc/class/a")).andExpect(status().isTooManyRequests());
        // methods without their own annotation inherit the class rule (same name, same budget)
        mvc.perform(from(ip, "/mvc/class/b")).andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("Custom status and no headers when sendHeaders=false")
    void quietRule() throws Exception {
        String ip = "198.51.100.10";
        mvc.perform(from(ip, "/mvc/quiet"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-RateLimit-Limit"));
        mvc.perform(from(ip, "/mvc/quiet"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().doesNotExist("Retry-After"));
    }

    @Test
    @DisplayName("Path policies limit un-annotated endpoints and honour exclusions")
    void policies() throws Exception {
        String ip = "198.51.100.11";
        mvc.perform(from(ip, "/api/open")).andExpect(status().isOk()).andExpect(header().string("X-RateLimit-Limit", "2"));
        mvc.perform(from(ip, "/api/open")).andExpect(status().isOk());
        mvc.perform(from(ip, "/api/open"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.rule").value("api"));
        for (int i = 0; i < 5; i++) mvc.perform(from(ip, "/api/public/info")).andExpect(status().isOk());
    }
}
