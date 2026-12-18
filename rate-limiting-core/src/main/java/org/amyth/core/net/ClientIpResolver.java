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

package org.amyth.core.net;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Works out the real client IP without trusting anything a client can forge.
 *
 * <p>By default the connection's remote address is used and all headers are ignored. Proxy
 * headers are only read when the request comes from a <b>trusted proxy</b> (your load balancer,
 * reverse proxy or CDN):</p>
 * <ul>
 *   <li>{@code X-Forwarded-For}: entries are read from right to left, skipping trusted proxies;
 *       the first untrusted entry is the client. The left-most entries are never trusted blindly,
 *       because a client can put anything there.</li>
 *   <li>any other header (for example {@code CF-Connecting-IP} or {@code X-Real-IP}): its value
 *       is used when it is a valid IP literal.</li>
 * </ul>
 */
public final class ClientIpResolver {

    private static final String XFF = "X-Forwarded-For";

    private final List<CidrRange> trustedProxies;
    private final String header;

    /**
     * Creates a resolver.
     *
     * @param trustedProxies CIDR ranges of trusted proxies; empty means headers are never used
     * @param header         header carrying the client IP when the request comes from a trusted
     *                       proxy, or {@code null}/blank for {@code X-Forwarded-For}
     */
    public ClientIpResolver(List<String> trustedProxies, String header) {
        List<CidrRange> ranges = new ArrayList<>();
        if (trustedProxies != null) {
            for (String p : trustedProxies) {
                if (p != null && !p.isBlank()) ranges.add(CidrRange.parse(p));
            }
        }
        this.trustedProxies = List.copyOf(ranges);
        this.header = header == null || header.isBlank() ? XFF : header.trim();
    }

    /**
     * A resolver that only uses the remote address.
     *
     * @return the resolver
     */
    public static ClientIpResolver remoteAddressOnly() {
        return new ClientIpResolver(List.of(), null);
    }

    /**
     * Resolves the client IP.
     *
     * @param remoteAddress the connection's remote address
     * @param headerValues  returns all values of a header (empty list when absent)
     * @return the client IP, or {@code "unknown"}
     */
    public String resolve(String remoteAddress, Function<String, List<String>> headerValues) {
        String remote = normalise(remoteAddress);
        if (remote == null) return "unknown";
        if (trustedProxies.isEmpty() || !isTrusted(remote)) return remote;

        List<String> values = headerValues.apply(header);
        if (values == null || values.isEmpty()) return remote;

        if (XFF.equalsIgnoreCase(header)) {
            List<String> hops = new ArrayList<>();
            for (String v : values) {
                for (String part : v.split(",")) {
                    String t = part.trim();
                    if (!t.isEmpty()) hops.add(t);
                }
            }
            for (int i = hops.size() - 1; i >= 0; i--) {
                String hop = normalise(hops.get(i));
                if (hop == null) return remote; // garbage in the chain: don't guess
                if (!isTrusted(hop)) return hop;
            }
            return remote;
        }
        String value = normalise(values.get(values.size() - 1));
        return value != null ? value : remote;
    }

    private boolean isTrusted(String ip) {
        for (CidrRange r : trustedProxies) {
            if (r.contains(ip)) return true;
        }
        return false;
    }

    /** Returns a canonical literal, or {@code null} if it is not an IP. */
    static String normalise(String candidate) {
        if (candidate == null) return null;
        String s = candidate.trim();
        // "1.2.3.4:5678" (IPv4 with port) — strip the port
        int colon = s.indexOf(':');
        if (colon > 0 && s.indexOf(':', colon + 1) < 0 && s.indexOf('.') > 0) s = s.substring(0, colon);
        // "[2001:db8::1]:443" — strip brackets and port
        if (s.startsWith("[")) {
            int end = s.indexOf(']');
            if (end < 0) return null;
            s = s.substring(1, end);
        }
        byte[] bytes = CidrRange.parseLiteral(s);
        if (bytes == null) return null;
        try {
            // getByAddress never does a DNS lookup; it gives one canonical text form per address.
            return InetAddress.getByAddress(bytes).getHostAddress();
        } catch (UnknownHostException e) {
            return null;
        }
    }
}
