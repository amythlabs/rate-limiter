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
import java.util.Objects;

/**
 * An IPv4 or IPv6 address range in CIDR notation ({@code 10.0.0.0/8}, {@code 2001:db8::/32}),
 * or a single address. Parsing never performs DNS lookups.
 */
public final class CidrRange {

    private final byte[] network;
    private final int prefixBits;
    private final String text;

    private CidrRange(byte[] network, int prefixBits, String text) {
        this.network = network;
        this.prefixBits = prefixBits;
        this.text = text;
    }

    /**
     * Parses a CIDR range or a single address.
     *
     * @param cidr the range, e.g. {@code 172.16.0.0/12}
     * @return the range
     * @throws IllegalArgumentException if it is not a valid IP literal / range
     */
    public static CidrRange parse(String cidr) {
        Objects.requireNonNull(cidr, "cidr");
        String s = cidr.trim();
        int slash = s.indexOf('/');
        String addr = slash < 0 ? s : s.substring(0, slash);
        byte[] bytes = parseLiteral(addr);
        if (bytes == null) throw new IllegalArgumentException("Not an IP address: " + cidr);
        int bits = bytes.length * 8;
        int prefix = bits;
        if (slash >= 0) {
            try {
                prefix = Integer.parseInt(s.substring(slash + 1));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Bad prefix length: " + cidr, e);
            }
            if (prefix < 0 || prefix > bits) throw new IllegalArgumentException("Bad prefix length: " + cidr);
        }
        return new CidrRange(bytes, prefix, s);
    }

    /**
     * Whether an address literal is inside this range. Invalid input returns false.
     *
     * @param address an IP literal
     * @return true if contained
     */
    public boolean contains(String address) {
        byte[] candidate = parseLiteral(address);
        if (candidate == null || candidate.length != network.length) return false;
        int full = prefixBits / 8;
        for (int i = 0; i < full; i++) {
            if (candidate[i] != network[i]) return false;
        }
        int rest = prefixBits % 8;
        if (rest == 0) return true;
        int mask = (0xFF << (8 - rest)) & 0xFF;
        return (candidate[full] & mask) == (network[full] & mask);
    }

    /**
     * Parses an IP literal without DNS. IPv4-mapped IPv6 addresses become IPv4.
     *
     * @param literal the text
     * @return the address bytes, or {@code null} if it is not an IP literal
     */
    public static byte[] parseLiteral(String literal) {
        if (literal == null) return null;
        String s = literal.trim();
        if (s.startsWith("[") && s.endsWith("]")) s = s.substring(1, s.length() - 1);
        int zone = s.indexOf('%');
        if (zone >= 0) s = s.substring(0, zone);
        if (s.isEmpty()) return null;
        if (s.indexOf(':') < 0) return parseIpv4(s);
        // Only hex digits, ':' and '.' (embedded IPv4) are allowed, so no DNS lookup can happen.
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            boolean ok = ch == ':' || ch == '.' || Character.digit(ch, 16) >= 0;
            if (!ok) return null;
        }
        try {
            return InetAddress.getByName(s).getAddress();
        } catch (UnknownHostException | RuntimeException e) {
            return null;
        }
    }

    private static byte[] parseIpv4(String s) {
        String[] parts = s.split("\\.", -1);
        if (parts.length != 4) return null;
        byte[] out = new byte[4];
        for (int i = 0; i < 4; i++) {
            String p = parts[i];
            if (p.isEmpty() || p.length() > 3) return null;
            int v = 0;
            for (int j = 0; j < p.length(); j++) {
                char ch = p.charAt(j);
                if (ch < '0' || ch > '9') return null;
                v = v * 10 + (ch - '0');
            }
            if (v > 255) return null;
            out[i] = (byte) v;
        }
        return out;
    }

    @Override
    public String toString() {
        return text;
    }
}
