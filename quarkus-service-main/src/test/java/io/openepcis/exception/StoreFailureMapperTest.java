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
package io.openepcis.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.bucket4j.ConsumptionProbe;
import io.openepcis.model.rest.ProblemResponseBody;
import io.openepcis.ratelimit.exception.RateLimitExceededException;
import io.openepcis.ratelimit.exception.RateLimitExceptionMapper;
import io.openepcis.repository.config.RepositoryConfiguration;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.List;
import org.jboss.resteasy.reactive.RestResponse;
import org.junit.jupiter.api.Test;
import org.opensearch.client.opensearch._types.ErrorResponse;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.transport.TransportException;

/** 503 with Retry-After for an overloaded or unreachable store, the store's status otherwise, never its message. */
class StoreFailureMapperTest {

  private static final HttpHeaders JSON = (HttpHeaders) Proxy.newProxyInstance(HttpHeaders.class.getClassLoader(),
      new Class<?>[] {HttpHeaders.class}, (proxy, method, args) -> {
        if (method.getName().equals("getAcceptableMediaTypes")) {
          return List.of(MediaType.APPLICATION_JSON_TYPE);
        }
        throw new UnsupportedOperationException(method.getName());
      });

  private static StoreFailureMapper mapper(final Duration retryAfter) {
    final StoreFailureMapper mapper = new StoreFailureMapper();
    mapper.configuration = mock(RepositoryConfiguration.class, RETURNS_DEEP_STUBS);
    when(mapper.configuration.epcis().storeBusyRetryAfter()).thenReturn(retryAfter);
    return mapper;
  }

  private static OpenSearchException answer(final int status, final String type, final String reason) {
    return new OpenSearchException(ErrorResponse.of(r -> r.status(status).error(e -> e.type(type).reason(reason))));
  }

  @Test
  void anOverloadedStoreIs503WithRetryAfterInWholeSeconds() {
    final RestResponse<ProblemResponseBody> response = mapper(Duration.ofMillis(2500)).answer(
        answer(429, "rejected_execution_exception", "Trying to create too many Point In Time contexts on opensearch-epc-is:9200"), JSON);
    assertEquals(503, response.getStatus());
    assertEquals("3", response.getHeaderString("Retry-After"));
    assertEquals("application/problem+json", String.valueOf(response.getMediaType()));
    assertEquals("The event store is busy. Please retry in 3 seconds.", response.getEntity().getDetail());
  }

  @Test
  void anUnreachableStoreIs503Too() {
    final RestResponse<ProblemResponseBody> response = mapper(Duration.ofSeconds(5)).transport(
        new TransportException("Connection refused: opensearch-epc-is/10.96.0.12:9200"), JSON);
    assertEquals(503, response.getStatus());
    assertEquals("5", response.getHeaderString("Retry-After"));
    assertFalse(response.getEntity().getDetail().contains("opensearch-epc-is"), response.getEntity().getDetail());
  }

  @Test
  void anyOtherAnswerKeepsItsStatusButNotItsMessage() {
    final RestResponse<ProblemResponseBody> response = mapper(Duration.ofSeconds(5)).answer(
        answer(403, "security_exception", "no permissions for [indices:data/read/search] on epcis-event-2025-03"), JSON);
    assertEquals(403, response.getStatus());
    assertEquals(null, response.getHeaderString("Retry-After"));
    assertEquals("The event store refused the request (HTTP 403).", response.getEntity().getDetail());
  }

  @Test
  void aRateLimitIs429WithRetryAfterInWholeSeconds() {
    final RateLimitExceededException limited = new RateLimitExceededException(
        "limit", ConsumptionProbe.rejected(0, 2_500_000_000L, 2_500_000_000L), 100, "/events");
    final RestResponse<ProblemResponseBody> response = new RateLimitExceptionMapper().toResponse(limited, JSON);
    assertEquals(429, response.getStatus());
    assertEquals("3", response.getHeaderString("Retry-After"));
    assertEquals("application/problem+json", String.valueOf(response.getMediaType()));
  }
}
