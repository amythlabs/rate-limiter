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

import org.amyth.autoconfigure.support.ProblemDetailBody;
import org.amyth.autoconfigure.support.RateLimitRejection;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;

/** Default: {@code 429} with an RFC 9457 problem body. */
public class DefaultReactiveRateLimitExceededHandler implements ReactiveRateLimitExceededHandler {

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, RateLimitRejection rejection) {
        ServerHttpResponse response = exchange.getResponse();
        if (response.isCommitted()) return Mono.empty();
        response.setStatusCode(HttpStatusCode.valueOf(rejection.httpStatus()));
        response.getHeaders().setContentType(MediaType.parseMediaType(ProblemDetailBody.CONTENT_TYPE));
        String body = ProblemDetailBody.json(rejection, exchange.getRequest().getPath().value());
        DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }
}
