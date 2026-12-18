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

package org.amyth.autoconfigure.reactive;

import org.amyth.core.net.ClientIpResolver;
import org.springframework.http.HttpCookie;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.server.ServerWebExchange;

import java.net.InetSocketAddress;

/** Request helpers for the reactive integration. */
final class ReactiveRequests {

    private static final String IP_ATTRIBUTE = ReactiveRequests.class.getName() + ".clientIp";

    private ReactiveRequests() {
    }

    /** Client IP, resolved once per exchange and cached as an attribute. */
    static String clientIp(ServerWebExchange exchange, ClientIpResolver resolver) {
        Object cached = exchange.getAttributes().get(IP_ATTRIBUTE);
        if (cached instanceof String s) return s;
        ServerHttpRequest request = exchange.getRequest();
        InetSocketAddress remote = request.getRemoteAddress();
        String remoteIp = remote == null ? null
                : remote.getAddress() != null ? remote.getAddress().getHostAddress() : remote.getHostString();
        String ip = resolver.resolve(remoteIp, name -> request.getHeaders().getOrEmpty(name));
        exchange.getAttributes().put(IP_ATTRIBUTE, ip);
        return ip;
    }

    static String header(ServerHttpRequest request, String name) {
        return name == null || name.isBlank() ? null : request.getHeaders().getFirst(name);
    }

    static String cookie(ServerHttpRequest request, String name) {
        if (name == null || name.isBlank()) return null;
        HttpCookie c = request.getCookies().getFirst(name);
        return c == null ? null : c.getValue();
    }
}
