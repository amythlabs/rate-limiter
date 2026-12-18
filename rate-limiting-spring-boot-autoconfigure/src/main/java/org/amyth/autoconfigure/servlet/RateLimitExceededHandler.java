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
import org.amyth.autoconfigure.support.RateLimitRejection;

import java.io.IOException;

/**
 * Writes the response for a rejected request (servlet stack). Declare your own bean to change
 * the body, for example to match your API's error format. Rate-limit headers are already set.
 */
@FunctionalInterface
public interface RateLimitExceededHandler {

    /**
     * Writes the rejection response.
     *
     * @param request   the request
     * @param response  the response
     * @param rejection details of the rejection
     * @throws IOException if writing fails
     */
    void handle(HttpServletRequest request, HttpServletResponse response, RateLimitRejection rejection)
            throws IOException;
}
