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

package org.amyth.core.store.caffeine;

import org.amyth.core.model.WindowCounts;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class CaffeineRateLimitStoreTest {

    private static final Duration TTL = Duration.ofSeconds(2);

    @Test
    void acquiresUntilPermitsAreUsed() {
        CaffeineRateLimitStore store = new CaffeineRateLimitStore(1_000);
        assertThat(store.tryAcquire("c", "p", 1.0, 2, TTL)).isEqualTo(new WindowCounts(1, 0, true));
        assertThat(store.tryAcquire("c", "p", 1.0, 2, TTL)).isEqualTo(new WindowCounts(2, 0, true));
        assertThat(store.tryAcquire("c", "p", 1.0, 2, TTL)).isEqualTo(new WindowCounts(2, 0, false));
        assertThat(store.count("c")).isEqualTo(2);
    }

    @Test
    void previousWindowCountsWithItsWeight() {
        CaffeineRateLimitStore store = new CaffeineRateLimitStore(1_000);
        for (int i = 0; i < 4; i++) store.tryAcquire("p", "pp", 1.0, 10, TTL);
        // previous 4 * 0.5 = 2, so with permits 3 only one more fits
        assertThat(store.tryAcquire("c", "p", 0.5, 3, TTL).acquired()).isTrue();
        WindowCounts blocked = store.tryAcquire("c", "p", 0.5, 3, TTL);
        assertThat(blocked).isEqualTo(new WindowCounts(1, 4, false));
    }

    @Test
    void rejectedRequestOnEmptyKeyCreatesNothing() {
        CaffeineRateLimitStore store = new CaffeineRateLimitStore(1_000);
        for (int i = 0; i < 5; i++) store.tryAcquire("p", "pp", 1.0, 10, TTL);
        assertThat(store.tryAcquire("c", "p", 1.0, 5, TTL)).isEqualTo(new WindowCounts(0, 5, false));
        assertThat(store.count("c")).isZero();
    }

    @Test
    void countersExpireAfterTtlFromCreation() {
        TestTicker ticker = new TestTicker();
        CaffeineRateLimitStore store = new CaffeineRateLimitStore(100, ticker);
        store.tryAcquire("c", "p", 1.0, 10, TTL);
        ticker.advance(1500, TimeUnit.MILLISECONDS);
        store.tryAcquire("c", "p", 1.0, 10, TTL); // update must not extend the TTL
        assertThat(store.count("c")).isEqualTo(2);
        ticker.advance(600, TimeUnit.MILLISECONDS);
        store.cache().cleanUp();
        assertThat(store.count("c")).isZero();
    }

    @Test
    void concurrentAcquiresNeverExceedPermits() throws Exception {
        CaffeineRateLimitStore store = new CaffeineRateLimitStore(10_000);
        AtomicInteger acquired = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Callable<Void>> tasks = new ArrayList<>();
        for (int t = 0; t < 8; t++) {
            tasks.add(() -> {
                for (int i = 0; i < 200; i++) {
                    if (store.tryAcquire("c", "p", 1.0, 500, TTL).acquired()) acquired.incrementAndGet();
                }
                return null;
            });
        }
        for (Future<Void> f : pool.invokeAll(tasks)) f.get(10, TimeUnit.SECONDS);
        pool.shutdownNow();
        assertThat(acquired.get()).isEqualTo(500);
        assertThat(store.count("c")).isEqualTo(500);
    }
}
