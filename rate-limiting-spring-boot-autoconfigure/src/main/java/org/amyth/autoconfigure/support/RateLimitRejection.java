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

import org.amyth.core.model.HitResult;

/**
 * Details of a rejected request, passed to the exceeded handler.
 *
 * @param rule       name of the rule that rejected the request
 * @param httpStatus status to return
 * @param result     the limiter's decision (limit, reset, retry-after)
 */
public record RateLimitRejection(String rule, int httpStatus, HitResult result) {
}
