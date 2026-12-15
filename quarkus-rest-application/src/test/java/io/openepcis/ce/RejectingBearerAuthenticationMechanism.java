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
package io.openepcis.ce;

import io.netty.handler.codec.http.HttpHeaderNames;
import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.identity.IdentityProviderManager;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.request.AuthenticationRequest;
import io.quarkus.vertx.http.runtime.security.ChallengeData;
import io.quarkus.vertx.http.runtime.security.HttpAuthenticationMechanism;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Set;

/**
 * Stands in for the OIDC bearer mechanism of the Business edition: a request with the bearer
 * token {@value #REJECTED_TOKEN} fails authentication in the HTTP layer (proactive authentication), and the challenge names the
 * protected resource metadata (RFC 9728) as the OIDC mechanism does. Every other request, any
 * other bearer token included, is left to the open access of the Community Edition, so the bean
 * changes nothing for the other tests of this module.
 */
@ApplicationScoped
public class RejectingBearerAuthenticationMechanism implements HttpAuthenticationMechanism {

  static final String SCHEME = "Bearer";
  static final String REJECTED_TOKEN = "invalid";
  static final String CHALLENGE = SCHEME + " resource_metadata=\"http://localhost/.well-known/oauth-protected-resource\"";

  @Override
  public Uni<SecurityIdentity> authenticate(final RoutingContext context, final IdentityProviderManager identityProviderManager) {
    if (!hasRejectedToken(context)) {
      return Uni.createFrom().nullItem();
    }
    return Uni.createFrom().failure(new AuthenticationFailedException("invalid bearer token"));
  }

  @Override
  public Uni<ChallengeData> getChallenge(final RoutingContext context) {
    if (!hasRejectedToken(context)) {
      return Uni.createFrom().nullItem();
    }
    return Uni.createFrom().item(new ChallengeData(401, HttpHeaderNames.WWW_AUTHENTICATE, CHALLENGE));
  }

  @Override
  public Set<Class<? extends AuthenticationRequest>> getCredentialTypes() {
    return Set.of();
  }

  /** Ahead of the open access mechanism, which accepts every request. */
  @Override
  public int getPriority() {
    return DEFAULT_PRIORITY + 1;
  }

  private static boolean hasRejectedToken(final RoutingContext context) {
    final String authorization = context.request().getHeader(HttpHeaderNames.AUTHORIZATION);
    return authorization != null && authorization.regionMatches(true, 0, SCHEME + " ", 0, SCHEME.length() + 1)
        && REJECTED_TOKEN.equals(authorization.substring(SCHEME.length() + 1).trim());
  }
}
