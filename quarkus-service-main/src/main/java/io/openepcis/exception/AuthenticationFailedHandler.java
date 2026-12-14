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

import com.fasterxml.jackson.databind.ObjectMapper;
import io.openepcis.model.epcis.util.EPCISNamespacePrefixMapper;
import io.openepcis.model.rest.exception.ProblemResponses;
import io.quarkus.security.AuthenticationFailedException;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import java.io.ByteArrayOutputStream;
import org.eclipse.persistence.jaxb.MarshallerProperties;
import org.jboss.resteasy.reactive.server.jaxrs.HttpHeadersImpl;

/**
 * Answers a credential the HTTP layer refused, such as an invalid or expired bearer token, with the
 * EPCIS problem SecurityException (EPCIS 2.0, 12.10), as {@link AccessDeniedMapper} answers a
 * request without credentials.
 *
 * <p>Proactive authentication fails before a resource is matched, so no exception mapper runs: the
 * client got 401 with the challenge and an empty body. This is the route failure handler the
 * Quarkus guide on proactive authentication recommends for it: the authentication mechanism has
 * already set the status and its challenge headers (WWW-Authenticate with the protected resource
 * metadata), and the CORS filter its headers, when the failure arrives here, so only the body is
 * added. A challenge with another status, the redirect of a browser to the login page, is left as
 * the mechanism made it.
 */
@ApplicationScoped
public class AuthenticationFailedHandler {

  private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AuthenticationFailedHandler.class);

  @Inject ObjectMapper objectMapper;

  @Inject JAXBContext jaxbContext;

  void init(@Observes final Router router) {
    router.route().failureHandler(this::handle);
  }

  void handle(final RoutingContext context) {
    final HttpServerResponse response = context.response();
    if (!(context.failure() instanceof AuthenticationFailedException) || response.ended() || response.headWritten() || !isUnauthorized(response.getStatusCode())) {
      context.next();
      return;
    }
    final Response problem =
        SecurityProblems.problem(Response.Status.UNAUTHORIZED, null, new HttpHeadersImpl(context.request().headers()));
    final Buffer body;
    try {
      body = Buffer.buffer(serialize(problem));
    } catch (Exception e) {
      log.warn("could not write the problem for a failed authentication", e);
      context.next();
      return;
    }
    response.setStatusCode(problem.getStatus());
    // the challenge headers stay; the problem adds its Content-Type and Vary
    problem.getStringHeaders().forEach((name, values) -> values.forEach(value -> {
      if (HttpHeaders.CONTENT_TYPE.equalsIgnoreCase(name)) {
        response.headers().set(name, value);
      } else {
        response.headers().add(name, value);
      }
    }));
    response.end(body);
  }

  /** 401 from the mechanism's challenge, or no status at all from a mechanism without challenge. */
  private static boolean isUnauthorized(final int status) {
    return status == Response.Status.UNAUTHORIZED.getStatusCode() || status == Response.Status.OK.getStatusCode();
  }

  private byte[] serialize(final Response problem) throws Exception {
    final MediaType type = problem.getMediaType();
    if (type != null && MediaType.valueOf(ProblemResponses.PROBLEM_XML).isCompatible(type)) {
      final Marshaller marshaller = jaxbContext.createMarshaller();
      marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, true);
      marshaller.setProperty(MarshallerProperties.NAMESPACE_PREFIX_MAPPER, EPCISNamespacePrefixMapper.EPCIS_NAMESPACE_MAP);
      final ByteArrayOutputStream out = new ByteArrayOutputStream();
      marshaller.marshal(problem.getEntity(), out);
      return out.toByteArray();
    }
    return objectMapper.writeValueAsBytes(problem.getEntity());
  }
}
