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

import org.amyth.autoconfigure.support.RateLimitRejection;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Writes the response for a rejected request (WebFlux). Declare your own bean to change the
 * body. Rate-limit headers are already set.
 */
@FunctionalInterface
public interface ReactiveRateLimitExceededHandler {

    /**
     * Writes the rejection response.
     *
     * @param exchange  the exchange
     * @param rejection details of the rejection
     * @return completion
     */
    Mono<Void> handle(ServerWebExchange exchange, RateLimitRejection rejection);
}
