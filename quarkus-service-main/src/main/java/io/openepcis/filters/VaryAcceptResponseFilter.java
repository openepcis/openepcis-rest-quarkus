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

import jakarta.ws.rs.Produces;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.HttpHeaders;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Optional;
import org.jboss.resteasy.reactive.server.ServerResponseFilter;

/**
 * {@code Vary: Accept} on every answer whose media type was chosen among several (RFC 9110,
 * section 12.5.5): an event query answers application/ld+json, application/json or XML for the
 * same URI, and a cache that does not know the choice followed Accept hands one client the
 * representation another asked for.
 */
public class VaryAcceptResponseFilter {

  static final String ACCEPT = "Accept";

  @ServerResponseFilter
  public void vary(final ContainerResponseContext response, final ResourceInfo resource) {
    if (negotiated(resource)) {
      add(response);
    }
  }

  /** Whether the matched method (or its class) offers more than one media type. */
  static boolean negotiated(final ResourceInfo resource) {
    if (resource == null || resource.getResourceMethod() == null) {
      return false;
    }
    return produces(resource.getResourceMethod(), resource.getResourceClass())
        .map(p -> Arrays.stream(p.value()).flatMap(v -> Arrays.stream(v.split(","))).count() > 1)
        .orElse(false);
  }

  /**
   * The effective @Produces as JAX-RS inherits it: the method's own, looked up on the class, its
   * superclasses and the interfaces they implement; only without one, the class-level annotation.
   */
  static Optional<Produces> produces(final Method method, final Class<?> type) {
    final java.util.List<Class<?>> types = hierarchy(type);
    for (Class<?> c : types) {
      try {
        final Produces p = c.getDeclaredMethod(method.getName(), method.getParameterTypes()).getAnnotation(Produces.class);
        if (p != null) {
          return Optional.of(p);
        }
      } catch (NoSuchMethodException notHere) {
        // not declared on this type
      }
    }
    return types.stream().map(c -> c.getAnnotation(Produces.class)).filter(java.util.Objects::nonNull).findFirst();
  }

  private static java.util.List<Class<?>> hierarchy(final Class<?> type) {
    final java.util.List<Class<?>> out = new java.util.ArrayList<>();
    for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
      out.add(c);
    }
    for (int i = 0; i < out.size(); i++) {
      for (Class<?> iface : out.get(i).getInterfaces()) {
        if (!out.contains(iface)) {
          out.add(iface);
        }
      }
    }
    return out;
  }

  /** Adds Accept to Vary once, keeping what is already there. */
  static void add(final ContainerResponseContext response) {
    final String current = response.getHeaderString(HttpHeaders.VARY);
    if (current == null || current.isBlank()) {
      response.getHeaders().putSingle(HttpHeaders.VARY, ACCEPT);
    } else if (Arrays.stream(current.split(",")).map(String::trim).noneMatch(v -> v.equalsIgnoreCase(ACCEPT) || v.equals("*"))) {
      response.getHeaders().putSingle(HttpHeaders.VARY, current + ", " + ACCEPT);
    }
  }
}
