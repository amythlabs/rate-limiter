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

package org.amyth.autoconfigure.servlet;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.amyth.autoconfigure.support.ProblemDetailBody;
import org.amyth.autoconfigure.support.RateLimitRejection;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Default: {@code 429} with an RFC 9457 problem body. */
public class DefaultRateLimitExceededHandler implements RateLimitExceededHandler {

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, RateLimitRejection rejection)
            throws IOException {
        if (response.isCommitted()) return;
        response.setStatus(rejection.httpStatus());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(ProblemDetailBody.CONTENT_TYPE);
        response.getWriter().write(ProblemDetailBody.json(rejection, request.getRequestURI()));
    }
}
