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

package org.amyth.autoconfigure.support;

import org.springframework.http.HttpStatus;

/**
 * Builds the default RFC 9457 problem body for a rejection, without depending on a JSON library:
 * <pre>{"type":"about:blank","title":"Too Many Requests","status":429,
 *  "detail":"Rate limit exceeded. Try again in 12 seconds.","instance":"/api/x",
 *  "rule":"login-ip","retryAfterSeconds":12}</pre>
 */
public final class ProblemDetailBody {

    /** Media type of the body. */
    public static final String CONTENT_TYPE = "application/problem+json";

    private ProblemDetailBody() {
    }

    /**
     * Builds the body.
     *
     * @param rejection the rejection
     * @param instance  the request path
     * @return JSON text
     */
    public static String json(RateLimitRejection rejection, String instance) {
        HttpStatus status = HttpStatus.resolve(rejection.httpStatus());
        String title = status != null ? status.getReasonPhrase() : "Too Many Requests";
        long retry = rejection.result().retryAfterSeconds();
        return "{\"type\":\"about:blank\""
                + ",\"title\":" + quote(title)
                + ",\"status\":" + rejection.httpStatus()
                + ",\"detail\":" + quote("Rate limit exceeded. Try again in " + retry + " seconds.")
                + ",\"instance\":" + quote(instance == null ? "" : instance)
                + ",\"rule\":" + quote(rejection.rule())
                + ",\"retryAfterSeconds\":" + retry
                + "}";
    }

    static String quote(String s) {
        StringBuilder b = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
                }
            }
        }
        return b.append('"').toString();
    }
}
