/*
 * Copyright 2022-2026 benelog GmbH & Co. KG
 *
 *     Licensed under the Apache License, Version 2.0 (the "License");
 *     you may not use this file except in compliance with the License.
 *     You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 *     Unless required by applicable law or agreed to in writing, software
 *     distributed under the License is distributed on an "AS IS" BASIS,
 *     WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *     See the License for the specific language governing permissions and
 *     limitations under the License.
 */
package io.openepcis.ratelimit.exception;

import io.openepcis.model.rest.ProblemResponseBody;
import io.openepcis.model.rest.exception.ProblemResponses;
import jakarta.ws.rs.core.HttpHeaders;
import org.jboss.resteasy.reactive.RestResponse;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/**
 * Answers a client over its rate limit: 429 with problem details and {@code Retry-After} in whole
 * seconds, rounded up (RFC 9110, 10.2.3: delay-seconds is a non-negative integer, so "2.5
 * seconds" is no Retry-After a client can read).
 */
public class RateLimitExceptionMapper {

  @ServerExceptionMapper
  public RestResponse<ProblemResponseBody> toResponse(final RateLimitExceededException exception, final HttpHeaders headers) {
    final long nanos = exception.getConsumptionProbe().getNanosToWaitForRefill();
    final long retryAfter = Math.max(1, (nanos + 999_999_999L) / 1_000_000_000L);
    final ProblemResponseBody body =
        ProblemResponseBody.fromException(exception, RestResponse.Status.TOO_MANY_REQUESTS)
            .detail("You have exceeded the allowed number of requests. Please retry in " + retryAfter + " seconds.")
            .instance(exception.getUrlEndpoint());
    return RestResponse.ResponseBuilder.fromResponse(ProblemResponses.of(RestResponse.Status.TOO_MANY_REQUESTS, body, headers))
        .header("RateLimit-Endpoint", exception.getUrlEndpoint())
        .header("RateLimit-Limit", exception.getPermittedUses())
        .header("RateLimit-Remaining", exception.getConsumptionProbe().getRemainingTokens())
        .header("Retry-After", Long.toString(retryAfter))
        .build();
  }
}
