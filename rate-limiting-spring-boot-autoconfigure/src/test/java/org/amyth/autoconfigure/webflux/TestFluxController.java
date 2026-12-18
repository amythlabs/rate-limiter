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

package org.amyth.autoconfigure.webflux;

import org.amyth.core.annotation.RateLimit;
import org.amyth.core.api.KeyStrategy;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

@RestController
class TestFluxController {

    @RateLimit(permits = 2, window = 1, unit = TimeUnit.MINUTES)
    @GetMapping(value = "/flux/sse", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    Flux<ServerSentEvent<String>> sse() {
        return Flux.interval(Duration.ofMillis(20)).take(3)
                .map(i -> ServerSentEvent.builder("tick-" + i).event("tick").build());
    }

    @RateLimit(permits = 2, window = 1, unit = TimeUnit.MINUTES)
    @GetMapping("/flux/other")
    Mono<String> other() {
        return Mono.just("other");
    }

    @RateLimit(permits = 2, window = 1, unit = TimeUnit.MINUTES,
            key = "#request.getHeaders().getFirst('X-Api-Key')")
    @GetMapping("/flux/by-key")
    Mono<String> byKey() {
        return Mono.just("ok");
    }

    @RateLimit(permits = 1, window = 1, unit = TimeUnit.MINUTES, strategy = KeyStrategy.USER)
    @GetMapping("/flux/user")
    Mono<String> user() {
        return Mono.just("ok");
    }

    @RateLimit(permits = 1, window = 1, unit = TimeUnit.MINUTES,
            strategy = KeyStrategy.COOKIE, strategyArg = "SESSION")
    @GetMapping("/flux/cookie")
    Mono<String> cookie() {
        return Mono.just("ok");
    }

    @GetMapping("/api/open")
    Mono<String> open() {
        return Mono.just("open");
    }
}
