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

package org.amyth.core.store;

import org.amyth.core.api.RateLimitStore;
import org.amyth.core.model.WindowCounts;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Wraps a shared store (for example Redis) so that an outage of that store never turns into
 * errors for every request. What happens while the primary store fails is set by
 * {@link FailMode}.
 */
public final class ResilientRateLimitStore implements RateLimitStore {

    /** Behaviour while the primary store is failing. */
    public enum FailMode {
        /** Keep limiting with the local fallback store (per instance). The default. */
        FALLBACK_LOCAL,
        /** Let every request through (fail open). */
        ALLOW,
        /** Reject every request (fail closed). */
        DENY
    }

    private static final System.Logger LOG = System.getLogger(ResilientRateLimitStore.class.getName());
    private static final long LOG_INTERVAL_NANOS = Duration.ofSeconds(30).toNanos();

    private final RateLimitStore primary;
    private final RateLimitStore fallback;
    private final FailMode failMode;
    private final Consumer<Throwable> onError;
    private final AtomicLong lastLogNanos = new AtomicLong(System.nanoTime() - LOG_INTERVAL_NANOS);

    /**
     * Creates the wrapper.
     *
     * @param primary  the shared store
     * @param fallback local store used with {@link FailMode#FALLBACK_LOCAL}
     * @param failMode behaviour while the primary fails
     * @param onError  called for every primary failure (metrics); may be {@code null}
     */
    public ResilientRateLimitStore(RateLimitStore primary, RateLimitStore fallback,
                                   FailMode failMode, Consumer<Throwable> onError) {
        this.primary = Objects.requireNonNull(primary, "primary");
        this.fallback = Objects.requireNonNull(fallback, "fallback");
        this.failMode = failMode == null ? FailMode.FALLBACK_LOCAL : failMode;
        this.onError = onError == null ? e -> { } : onError;
    }

    @Override
    public WindowCounts tryAcquire(String currentWindowKey, String previousWindowKey,
                                   double previousWeight, long permits, Duration ttl) {
        try {
            return primary.tryAcquire(currentWindowKey, previousWindowKey, previousWeight, permits, ttl);
        } catch (RuntimeException e) {
            onError.accept(e);
            logThrottled(e);
            return switch (failMode) {
                case FALLBACK_LOCAL -> fallback.tryAcquire(currentWindowKey, previousWindowKey, previousWeight, permits, ttl);
                case ALLOW -> new WindowCounts(0, 0, true);
                case DENY -> new WindowCounts(permits, 0, false);
            };
        }
    }

    private void logThrottled(RuntimeException e) {
        long now = System.nanoTime();
        long last = lastLogNanos.get();
        if (now - last >= LOG_INTERVAL_NANOS && lastLogNanos.compareAndSet(last, now)) {
            LOG.log(System.Logger.Level.WARNING,
                    "Rate-limit store failed; using fail mode " + failMode + ": " + e);
        }
    }
}
