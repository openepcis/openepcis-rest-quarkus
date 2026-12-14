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

import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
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
 * A credential the HTTP layer already refused never gets here: {@link AuthenticationFailedHandler}
 * answers it with the same problem.
 */
public class AccessDeniedMapper {

  @Inject CurrentVertxRequest currentRequest;

  @ServerExceptionMapper
  public Uni<Response> unauthorized(final UnauthorizedException exception, final HttpHeaders headers) {
    final RoutingContext context = currentRequest.getCurrent();
    final HttpAuthenticator authenticator = context == null ? null : context.get(HttpAuthenticator.class.getName());
    if (authenticator == null) {
      return Uni.createFrom().item(SecurityProblems.problem(Response.Status.UNAUTHORIZED, null, headers));
    }
    return authenticator.getChallenge(context).map(challenge -> SecurityProblems.problem(Response.Status.UNAUTHORIZED, challenge, headers));
  }

  @ServerExceptionMapper
  public Response forbidden(final ForbiddenException exception, final HttpHeaders headers) {
    return SecurityProblems.problem(Response.Status.FORBIDDEN, null, headers);
  }
}
