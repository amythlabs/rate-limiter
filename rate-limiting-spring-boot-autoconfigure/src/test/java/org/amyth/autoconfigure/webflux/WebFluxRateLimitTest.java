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

package org.amyth.autoconfigure.webflux;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.web.reactive.server.WebTestClient;

/** Each test uses its own remote address, so counters never leak between tests. */
@SpringBootTest(classes = ReactiveTestBootApp.class, properties = {
        "spring.main.web-application-type=reactive",
        "ratelimit.backend=caffeine",
        "ratelimit.policies[0].name=api",
        "ratelimit.policies[0].paths=/api/**",
        "ratelimit.policies[0].permits=2"
})
class WebFluxRateLimitTest {

    @Autowired
    ApplicationContext context;

    WebTestClient client;

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(context).build();
    }

    private WebTestClient.RequestHeadersSpec<?> get(String ip, String path) {
        return client.get().uri(path).header("X-Test-Remote", ip);
    }

    @Test
    void limitsStreamsByIpWithProblemBody() {
        get("192.0.2.1", "/flux/sse").exchange().expectStatus().isOk()
                .expectHeader().valueEquals("X-RateLimit-Limit", "2")
                .expectHeader().valueEquals("X-RateLimit-Remaining", "1");
        get("192.0.2.1", "/flux/sse").exchange().expectStatus().isOk();
        get("192.0.2.1", "/flux/sse").exchange()
                .expectStatus().isEqualTo(429)
                .expectHeader().exists("Retry-After")
                .expectHeader().contentTypeCompatibleWith("application/problem+json")
                .expectBody().jsonPath("$.rule").isEqualTo("TestFluxController#sse");
        get("192.0.2.2", "/flux/sse").exchange().expectStatus().isOk();
    }

    @Test
    void endpointsDontShareCounters() {
        get("192.0.2.3", "/flux/sse").exchange().expectStatus().isOk();
        get("192.0.2.3", "/flux/sse").exchange().expectStatus().isOk();
        get("192.0.2.3", "/flux/sse").exchange().expectStatus().isEqualTo(429);
        get("192.0.2.3", "/flux/other").exchange().expectStatus().isOk();
    }

    @Test
    void forwardedHeadersAreIgnoredWithoutTrustedProxies() {
        for (int i = 0; i < 2; i++) {
            get("192.0.2.4", "/flux/other").header("X-Forwarded-For", "10.0.0." + i).exchange()
                    .expectStatus().isOk();
        }
        get("192.0.2.4", "/flux/other").header("X-Forwarded-For", "10.0.0.9").exchange()
                .expectStatus().isEqualTo(429);
    }

    @Test
    void keyExpressionPerHeaderValue() {
        get("192.0.2.5", "/flux/by-key").header("X-Api-Key", "A").exchange().expectStatus().isOk();
        get("192.0.2.5", "/flux/by-key").header("X-Api-Key", "A").exchange().expectStatus().isOk();
        get("192.0.2.5", "/flux/by-key").header("X-Api-Key", "A").exchange().expectStatus().isEqualTo(429);
        get("192.0.2.5", "/flux/by-key").header("X-Api-Key", "B").exchange().expectStatus().isOk();
    }

    @Test
    void userStrategyUsesPrincipal() {
        get("192.0.2.6", "/flux/user").header("X-Test-User", "alice").exchange().expectStatus().isOk();
        get("192.0.2.6", "/flux/user").header("X-Test-User", "alice").exchange().expectStatus().isEqualTo(429);
        get("192.0.2.6", "/flux/user").header("X-Test-User", "bob").exchange().expectStatus().isOk();
    }

    @Test
    void cookieStrategyFallsBackToIpWithoutCookie() {
        get("192.0.2.7", "/flux/cookie").cookie("SESSION", "s1").exchange().expectStatus().isOk();
        get("192.0.2.7", "/flux/cookie").cookie("SESSION", "s1").exchange().expectStatus().isEqualTo(429);
        get("192.0.2.7", "/flux/cookie").cookie("SESSION", "s2").exchange().expectStatus().isOk();
        get("192.0.2.7", "/flux/cookie").exchange().expectStatus().isOk();
        get("192.0.2.7", "/flux/cookie").exchange().expectStatus().isEqualTo(429);
    }

    @Test
    void policiesApplyToUnannotatedPaths() {
        get("192.0.2.8", "/api/open").exchange().expectStatus().isOk();
        get("192.0.2.8", "/api/open").exchange().expectStatus().isOk();
        get("192.0.2.8", "/api/open").exchange().expectStatus().isEqualTo(429)
                .expectBody().jsonPath("$.rule").isEqualTo("api");
    }

    @Test
    void unknownPathsPassThrough() {
        get("192.0.2.9", "/nope").exchange().expectStatus().isNotFound();
    }
}
