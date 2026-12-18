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

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.server.WebFilter;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.security.Principal;

@SpringBootApplication
public class ReactiveTestBootApp {

    /**
     * Test-only: sets the remote address from X-Test-Remote and the principal from X-Test-User,
     * which WebTestClient can't otherwise simulate.
     */
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    WebFilter testIdentityFilter() {
        return (exchange, chain) -> {
            String remote = exchange.getRequest().getHeaders().getFirst("X-Test-Remote");
            String user = exchange.getRequest().getHeaders().getFirst("X-Test-User");
            var builder = exchange.mutate();
            if (remote != null) {
                builder.request(r -> r.remoteAddress(new InetSocketAddress(remote, 40000)));
            }
            if (user != null) {
                Principal p = () -> user;
                builder.principal(Mono.just(p));
            }
            return chain.filter(builder.build());
        };
    }
}
