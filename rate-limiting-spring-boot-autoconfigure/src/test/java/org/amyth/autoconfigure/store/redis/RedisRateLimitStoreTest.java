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

package org.amyth.autoconfigure.store.redis;

import org.amyth.core.model.WindowCounts;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Runs against a real Redis; skipped when Docker isn't available. */
class RedisRateLimitStoreTest {

    private static GenericContainer<?> redis;
    private static LettuceConnectionFactory factory;
    private static StringRedisTemplate template;

    @BeforeAll
    static void start() {
        assumeTrue(DockerClientFactory.instance().isDockerAvailable(), "Docker not available");
        redis = new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine")).withExposedPorts(6379);
        redis.start();
        factory = new LettuceConnectionFactory(redis.getHost(), redis.getMappedPort(6379));
        factory.afterPropertiesSet();
        factory.start();
        template = new StringRedisTemplate(factory);
    }

    @AfterAll
    static void stop() {
        if (factory != null) factory.destroy();
        if (redis != null) redis.stop();
    }

    private static String key() {
        return "{t:" + UUID.randomUUID() + "}:";
    }

    @Test
    void acquiresUntilPermitsAreUsedInOneRoundTrip() {
        RedisRateLimitStore store = new RedisRateLimitStore(template, "test:");
        String k = key();
        assertThat(store.tryAcquire(k + "1", k + "0", 1.0, 2, Duration.ofSeconds(10))).isEqualTo(new WindowCounts(1, 0, true));
        assertThat(store.tryAcquire(k + "1", k + "0", 1.0, 2, Duration.ofSeconds(10))).isEqualTo(new WindowCounts(2, 0, true));
        assertThat(store.tryAcquire(k + "1", k + "0", 1.0, 2, Duration.ofSeconds(10))).isEqualTo(new WindowCounts(2, 0, false));
        Long ttl = template.getExpire("test:" + k + "1", TimeUnit.MILLISECONDS);
        assertThat(ttl).isPositive().isLessThanOrEqualTo(10_000);
    }

    @Test
    void previousWindowIsWeighted() {
        RedisRateLimitStore store = new RedisRateLimitStore(template, "test:");
        String k = key();
        for (int i = 0; i < 4; i++) store.tryAcquire(k + "0", k + "-1", 1.0, 10, Duration.ofSeconds(10));
        assertThat(store.tryAcquire(k + "1", k + "0", 0.5, 3, Duration.ofSeconds(10)).acquired()).isTrue();
        assertThat(store.tryAcquire(k + "1", k + "0", 0.5, 3, Duration.ofSeconds(10))).isEqualTo(new WindowCounts(1, 4, false));
    }

    @Test
    void concurrentRequestsNeverOverAdmit() throws Exception {
        RedisRateLimitStore store = new RedisRateLimitStore(template, "test:");
        String k = key();
        AtomicInteger acquired = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Callable<Void>> tasks = new ArrayList<>();
        for (int t = 0; t < 8; t++) {
            tasks.add(() -> {
                for (int i = 0; i < 50; i++) {
                    if (store.tryAcquire(k + "1", k + "0", 1.0, 100, Duration.ofSeconds(10)).acquired()) {
                        acquired.incrementAndGet();
                    }
                }
                return null;
            });
        }
        for (Future<Void> f : pool.invokeAll(tasks)) f.get(30, TimeUnit.SECONDS);
        pool.shutdownNow();
        assertThat(acquired.get()).isEqualTo(100);
    }
}
