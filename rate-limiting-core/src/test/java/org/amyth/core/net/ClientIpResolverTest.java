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

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

class ClientIpResolverTest {

    private static Function<String, List<String>> headers(Map<String, List<String>> h) {
        return name -> h.entrySet().stream()
                .filter(e -> e.getKey().equalsIgnoreCase(name))
                .map(Map.Entry::getValue).findFirst().orElse(List.of());
    }

    @Test
    void ignoresForwardedHeadersByDefault() {
        ClientIpResolver r = ClientIpResolver.remoteAddressOnly();
        String ip = r.resolve("203.0.113.9", headers(Map.of("X-Forwarded-For", List.of("1.1.1.1"))));
        assertThat(ip).isEqualTo("203.0.113.9");
    }

    @Test
    void ignoresForwardedHeadersFromUntrustedPeers() {
        ClientIpResolver r = new ClientIpResolver(List.of("10.0.0.0/8"), null);
        assertThat(r.resolve("203.0.113.9", headers(Map.of("X-Forwarded-For", List.of("1.1.1.1")))))
                .isEqualTo("203.0.113.9");
    }

    @Test
    void readsXForwardedForRightToLeftSkippingTrustedProxies() {
        ClientIpResolver r = new ClientIpResolver(List.of("10.0.0.0/8", "172.16.0.0/12"), null);
        // client forged "6.6.6.6"; real client 198.51.100.7 was added by our first proxy
        var h = headers(Map.of("X-Forwarded-For", List.of("6.6.6.6, 198.51.100.7", "172.16.0.5")));
        assertThat(r.resolve("10.0.0.2", h)).isEqualTo("198.51.100.7");
    }

    @Test
    void fallsBackToRemoteWhenChainIsAllTrustedOrGarbage() {
        ClientIpResolver r = new ClientIpResolver(List.of("10.0.0.0/8"), null);
        assertThat(r.resolve("10.0.0.2", headers(Map.of("X-Forwarded-For", List.of("10.0.0.3")))))
                .isEqualTo("10.0.0.2");
        assertThat(r.resolve("10.0.0.2", headers(Map.of("X-Forwarded-For", List.of("evil, ")))))
                .isEqualTo("10.0.0.2");
        assertThat(r.resolve("10.0.0.2", headers(Map.of()))).isEqualTo("10.0.0.2");
    }

    @Test
    void usesSingleValueHeaderFromTrustedProxy() {
        ClientIpResolver r = new ClientIpResolver(List.of("172.16.0.0/12"), "CF-Connecting-IP");
        assertThat(r.resolve("172.18.0.3", headers(Map.of("CF-Connecting-IP", List.of("2001:DB8:0::1")))))
                .isEqualTo("2001:db8:0:0:0:0:0:1");
        assertThat(r.resolve("172.18.0.3", headers(Map.of("CF-Connecting-IP", List.of("not-an-ip")))))
                .isEqualTo("172.18.0.3");
    }

    @Test
    void normalisesPortsAndBrackets() {
        assertThat(ClientIpResolver.normalise("1.2.3.4:5678")).isEqualTo("1.2.3.4");
        assertThat(ClientIpResolver.normalise("[2001:db8::1]:443")).isEqualTo("2001:db8:0:0:0:0:0:1");
        assertThat(ClientIpResolver.normalise("[broken")).isNull();
        assertThat(ClientIpResolver.normalise(null)).isNull();
        assertThat(ClientIpResolver.remoteAddressOnly().resolve(null, h -> List.of())).isEqualTo("unknown");
    }
}
