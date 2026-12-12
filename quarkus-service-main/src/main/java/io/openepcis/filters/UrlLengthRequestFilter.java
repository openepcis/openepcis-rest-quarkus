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
package io.openepcis.filters;

import io.openepcis.model.rest.ProblemResponseBody;
import io.openepcis.model.rest.exception.EpcisProblemTypes;
import io.openepcis.model.rest.exception.ProblemResponses;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.PreMatching;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;
import java.net.URI;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Answers a request whose URL is longer than EPCIS allows with 414.
 *
 * <p>EPCIS 2.0 (12.8.5) limits the URL of a query to 2000 characters and names
 * URITooLongException (414) for a longer one, so a client learns to send the query as a named
 * query instead. The server took URLs of any length up to the HTTP layer's own limit and answered
 * them, so a client never learned that another repository would refuse the same request.
 */
@Provider
@PreMatching
public class UrlLengthRequestFilter implements ContainerRequestFilter {

  @ConfigProperty(name = "openepcis.rest.max-url-length", defaultValue = "2000")
  int maxUrlLength;

  /**
   * Query parameters that carry credentials (RFC 6750 access_token, capability links): they are
   * not part of the query, and a token alone can be longer than the limit.
   */
  @ConfigProperty(name = "openepcis.rest.url-length-ignored-params", defaultValue = "access_token")
  Set<String> ignoredParams;

  @Context HttpHeaders headers;

  @Override
  public void filter(final ContainerRequestContext requestContext) {
    final int length = queryUrlLength(requestContext.getUriInfo().getRequestUri(), ignoredParams);
    if (length <= maxUrlLength) {
      return;
    }
    final ProblemResponseBody body = new ProblemResponseBody();
    body.setType(EpcisProblemTypes.URI_TOO_LONG_EXCEPTION);
    body.setTitle(Response.Status.REQUEST_URI_TOO_LONG.getReasonPhrase());
    body.setStatus(Response.Status.REQUEST_URI_TOO_LONG.getStatusCode());
    body.setDetail("The URL has " + length + " characters, at most " + maxUrlLength
        + " are allowed. Send a query this long as a named query (POST /queries).");
    requestContext.abortWith(
        ProblemResponses.of(Response.Status.REQUEST_URI_TOO_LONG, body, headers).toResponse());
  }

  /**
   * The length of path and query as the client wrote them, without the credential parameters.
   * Scheme and host are left out: behind a proxy they are not the client's, and EPCIS sets the
   * limit for the query a client composes.
   */
  static int queryUrlLength(final URI uri, final Set<String> ignoredParams) {
    final String path = StringUtils.defaultString(uri.getRawPath());
    final String query = uri.getRawQuery();
    if (StringUtils.isEmpty(query)) {
      return path.length();
    }
    final String kept = Arrays.stream(query.split("&"))
        .filter(pair -> !ignoredParams.contains(StringUtils.substringBefore(pair, "=")))
        .collect(Collectors.joining("&"));
    return kept.isEmpty() ? path.length() : path.length() + 1 + kept.length();
  }
}
