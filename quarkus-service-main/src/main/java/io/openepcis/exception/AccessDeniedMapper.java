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

import io.openepcis.model.rest.ProblemResponseBody;
import io.openepcis.model.rest.exception.EpcisProblemTypes;
import io.openepcis.model.rest.exception.ProblemResponses;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.quarkus.vertx.http.runtime.security.ChallengeData;
import io.quarkus.vertx.http.runtime.security.HttpAuthenticator;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/**
 * Answers a request a resource refused for its identity with an EPCIS problem (EPCIS 2.0, 12.10).
 *
 * <p>Quarkus REST answers {@code @PermissionsAllowed} without credentials (401) and without the
 * permission (403) with status and challenge only, no body, so the client of an EPCIS repository
 * could not tell SecurityException from any other refusal. The challenge of the authentication
 * mechanism is kept: its WWW-Authenticate header, and for a browser its redirect to the login page.
 */
public class AccessDeniedMapper {

  @Inject CurrentVertxRequest currentRequest;

  @ServerExceptionMapper
  public Uni<Response> unauthorized(final UnauthorizedException exception, final HttpHeaders headers) {
    final RoutingContext context = currentRequest.getCurrent();
    final HttpAuthenticator authenticator = context == null ? null : context.get(HttpAuthenticator.class.getName());
    if (authenticator == null) {
      return Uni.createFrom().item(problem(Response.Status.UNAUTHORIZED, null, headers));
    }
    return authenticator.getChallenge(context).map(challenge -> problem(Response.Status.UNAUTHORIZED, challenge, headers));
  }

  @ServerExceptionMapper
  public Response forbidden(final ForbiddenException exception, final HttpHeaders headers) {
    return problem(Response.Status.FORBIDDEN, null, headers);
  }

  private static Response problem(final Response.Status status, final ChallengeData challenge, final HttpHeaders headers) {
    if (challenge != null && challenge.status != status.getStatusCode()) {
      // a browser sent to the login page: the mechanism's redirect, as before
      final Response.ResponseBuilder redirect = Response.status(challenge.status);
      challenge.getHeaders().forEach((name, value) -> redirect.header(name.toString(), value));
      return redirect.build();
    }
    final ProblemResponseBody body = new ProblemResponseBody();
    body.setType(EpcisProblemTypes.SECURITY_EXCEPTION);
    body.setTitle(status.getReasonPhrase());
    body.setStatus(status.getStatusCode());
    body.setDetail(status == Response.Status.UNAUTHORIZED
        ? "Authentication is required: send a bearer token, an API key or basic credentials."
        : "The account is authenticated but not permitted to do this.");
    final Response.ResponseBuilder response = Response.fromResponse(ProblemResponses.of(status, body, headers).toResponse());
    if (challenge != null) {
      challenge.getHeaders().forEach((name, value) -> response.header(name.toString(), value));
    }
    return response.build();
  }
}
