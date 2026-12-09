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

import io.openepcis.model.epcis.exception.EPCISException;
import io.openepcis.model.epcis.exception.EPCISExceptionMapper;
import io.openepcis.model.rest.ProblemResponseBody;
import io.openepcis.model.rest.exception.ProblemResponses;
import io.openepcis.repository.config.RepositoryConfiguration;
import io.openepcis.repository.exception.StoreBusyException;
import io.openepcis.repository.opensearch.StoreFailures;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.HttpHeaders;
import org.jboss.resteasy.reactive.RestResponse;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.transport.TransportException;
import org.opensearch.client.transport.httpclient5.ResponseException;

/**
 * Answers a failure of the event store as HTTP: an overloaded or unreachable store as 503 with
 * {@code Retry-After} in seconds (RFC 9110, 10.2.3 and 15.6.4), any other refusal with the store's
 * status. What a failure means is decided by {@link StoreFailures}; a raw client exception that
 * reaches the edge untranslated goes through it here, so no path answers with the store's own
 * message, which names hosts, URIs and indices.
 */
public class StoreFailureMapper {

  private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(StoreFailureMapper.class);

  @Inject
  RepositoryConfiguration configuration;

  @ServerExceptionMapper
  public RestResponse<ProblemResponseBody> busy(final StoreBusyException exception, final HttpHeaders headers) {
    log.warn("event store busy, answering 503: {}", String.valueOf(exception.getCause()));
    final ProblemResponseBody body = new ProblemResponseBody();
    body.setType("epcisException:" + StoreBusyException.class.getSimpleName());
    body.title("Service Unavailable");
    body.setStatus(503);
    body.setDetail(exception.getMessage());
    final RestResponse<ProblemResponseBody> problem = ProblemResponses.of(RestResponse.Status.SERVICE_UNAVAILABLE, body, headers);
    return RestResponse.ResponseBuilder.fromResponse(problem)
        .header("Retry-After", Long.toString(StoreBusyException.seconds(exception.getRetryAfter())))
        .build();
  }

  @ServerExceptionMapper
  public RestResponse<ProblemResponseBody> answer(final ResponseException exception, final HttpHeaders headers) {
    return untranslated(exception, headers);
  }

  @ServerExceptionMapper
  public RestResponse<ProblemResponseBody> answer(final OpenSearchException exception, final HttpHeaders headers) {
    return untranslated(exception, headers);
  }

  @ServerExceptionMapper
  public RestResponse<ProblemResponseBody> transport(final TransportException exception, final HttpHeaders headers) {
    return untranslated(exception, headers);
  }

  /** The store's answer as the repository reports it; no answer at all means it was not reachable. */
  private RestResponse<ProblemResponseBody> untranslated(final Exception exception, final HttpHeaders headers) {
    final Throwable translated = StoreFailures.translate(exception, configuration.epcis().storeBusyRetryAfter());
    if (translated instanceof StoreBusyException busy) {
      return busy(busy, headers);
    }
    if (translated instanceof EPCISException refused) {
      log.warn("event store refused a request: {}", exception.toString());
      return new EPCISExceptionMapper().mapException(refused, headers);
    }
    return busy(new StoreBusyException(configuration.epcis().storeBusyRetryAfter(), exception), headers);
  }

}
