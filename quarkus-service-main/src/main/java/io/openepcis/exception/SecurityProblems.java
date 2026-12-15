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
import io.quarkus.vertx.http.runtime.security.ChallengeData;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;

/**
 * The EPCIS problem (EPCIS 2.0, 12.10) for a request refused for its identity: SecurityException,
 * negotiated as JSON or XML like every other problem. One answer for both places a refusal is
 * decided, the resource ({@link AccessDeniedMapper}) and the authentication of the HTTP layer
 * before it ({@link AuthenticationFailedHandler}).
 */
final class SecurityProblems {

  private SecurityProblems() {}

  /**
   * The problem for {@code status} (401 or 403) with the headers of the mechanism's {@code
   * challenge}, if any; a challenge with another status, a browser sent to the login page, is
   * answered with the mechanism's redirect as before.
   */
  static Response problem(final Response.Status status, final ChallengeData challenge, final HttpHeaders headers) {
    return problem(status, challenge, headers, status == Response.Status.UNAUTHORIZED
        ? "Authentication is required: send a bearer token, an API key or basic credentials."
        : "The account is authenticated but not permitted to do this.");
  }

  /** The 401 problem for credentials that were sent and refused, such as an invalid or expired token. */
  static Response refused(final HttpHeaders headers) {
    return problem(Response.Status.UNAUTHORIZED, null, headers,
        "The credentials sent were refused: the token or key is invalid or expired.");
  }

  private static Response problem(
      final Response.Status status, final ChallengeData challenge, final HttpHeaders headers, final String detail) {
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
    body.setDetail(detail);
    final Response.ResponseBuilder response = Response.fromResponse(ProblemResponses.of(status, body, headers).toResponse());
    if (challenge != null) {
      challenge.getHeaders().forEach((name, value) -> response.header(name.toString(), value));
    }
    return response.build();
  }
}
