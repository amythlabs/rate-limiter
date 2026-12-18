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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CidrRangeTest {

    @Test
    void ipv4Ranges() {
        CidrRange r = CidrRange.parse("172.16.0.0/12");
        assertThat(r.contains("172.16.0.1")).isTrue();
        assertThat(r.contains("172.31.255.255")).isTrue();
        assertThat(r.contains("172.32.0.0")).isFalse();
        assertThat(CidrRange.parse("10.1.2.3").contains("10.1.2.3")).isTrue();
        assertThat(CidrRange.parse("0.0.0.0/0").contains("8.8.8.8")).isTrue();
        assertThat(r.toString()).isEqualTo("172.16.0.0/12");
    }

    @Test
    void ipv6Ranges() {
        CidrRange r = CidrRange.parse("2001:db8::/32");
        assertThat(r.contains("2001:db8:1::5")).isTrue();
        assertThat(r.contains("2001:db9::1")).isFalse();
        assertThat(r.contains("10.0.0.1")).isFalse();
    }

    @Test
    void neverResolvesHostnamesAndRejectsGarbage() {
        assertThat(CidrRange.parseLiteral("localhost")).isNull();
        assertThat(CidrRange.parseLiteral("example.com")).isNull();
        assertThat(CidrRange.parseLiteral("1.2.3")).isNull();
        assertThat(CidrRange.parseLiteral("1.2.3.256")).isNull();
        assertThat(CidrRange.parseLiteral("")).isNull();
        assertThat(CidrRange.parseLiteral(null)).isNull();
        assertThat(CidrRange.parse("10.0.0.0/8").contains("not-an-ip")).isFalse();
        assertThatThrownBy(() -> CidrRange.parse("nope/8")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CidrRange.parse("10.0.0.0/33")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CidrRange.parse("10.0.0.0/x")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void parsesBracketedAndZonedIpv6() {
        assertThat(CidrRange.parseLiteral("[::1]")).hasSize(16);
        assertThat(CidrRange.parseLiteral("fe80::1%eth0")).hasSize(16);
    }
}
