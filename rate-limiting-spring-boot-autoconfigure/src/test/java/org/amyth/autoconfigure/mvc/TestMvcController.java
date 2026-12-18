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

package org.amyth.autoconfigure.mvc;

import org.amyth.core.annotation.RateLimit;
import org.amyth.core.api.KeyStrategy;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.TimeUnit;

@RestController
class TestMvcController {

    @RateLimit(permits = 3, window = 1, unit = TimeUnit.MINUTES)
    @GetMapping("/mvc/hello")
    String hello() {
        return "hello";
    }

    @RateLimit(permits = 3, window = 1, unit = TimeUnit.MINUTES)
    @GetMapping("/mvc/other")
    String other() {
        return "other";
    }

    @RateLimit(permits = 2, window = 1, unit = TimeUnit.MINUTES, key = "#request.getHeader('X-Api-Key')")
    @GetMapping("/mvc/by-key")
    String byKey() {
        return "ok";
    }

    @RateLimit(permits = 2, window = 1, unit = TimeUnit.MINUTES, strategy = KeyStrategy.USER)
    @GetMapping("/mvc/user")
    String user() {
        return "ok";
    }

    @RateLimit(name = "multi-ip", permits = 3, window = 1, unit = TimeUnit.MINUTES)
    @RateLimit(name = "multi-client", permits = 1, window = 1, unit = TimeUnit.MINUTES,
            strategy = KeyStrategy.HEADER, strategyArg = "X-Client")
    @GetMapping("/mvc/multi")
    String multi() {
        return "ok";
    }

    @RateLimit(permits = 1, window = 1, unit = TimeUnit.MINUTES, sendHeaders = false, httpStatus = 503)
    @GetMapping("/mvc/quiet")
    String quiet() {
        return "ok";
    }

    @GetMapping("/api/open")
    String open() {
        return "open";
    }

    @GetMapping("/api/public/info")
    String publicInfo() {
        return "public";
    }
}
