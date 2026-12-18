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

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.amyth.core.net.ClientIpResolver;

import java.security.Principal;
import java.util.Collections;
import java.util.List;

/** Request helpers for the servlet integration. */
final class ServletRequests {

    private static final String IP_ATTRIBUTE = ServletRequests.class.getName() + ".clientIp";

    private ServletRequests() {
    }

    /** Client IP, resolved once per request and cached as a request attribute. */
    static String clientIp(HttpServletRequest request, ClientIpResolver resolver) {
        Object cached = request.getAttribute(IP_ATTRIBUTE);
        if (cached instanceof String s) return s;
        String ip = resolver.resolve(request.getRemoteAddr(), name -> {
            var values = request.getHeaders(name);
            return values == null ? List.of() : Collections.list(values);
        });
        request.setAttribute(IP_ATTRIBUTE, ip);
        return ip;
    }

    static String cookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null || name == null || name.isBlank()) return null;
        for (Cookie c : cookies) {
            if (name.equals(c.getName())) return c.getValue();
        }
        return null;
    }

    static String header(HttpServletRequest request, String name) {
        return name == null || name.isBlank() ? null : request.getHeader(name);
    }

    static String user(HttpServletRequest request) {
        Principal p = request.getUserPrincipal();
        return p == null ? null : p.getName();
    }

    /** Path within the application (context path removed). */
    static String path(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String context = request.getContextPath();
        if (uri == null) return "/";
        return context != null && !context.isEmpty() && uri.startsWith(context) ? uri.substring(context.length()) : uri;
    }
}
