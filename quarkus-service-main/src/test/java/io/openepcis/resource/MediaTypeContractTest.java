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
package io.openepcis.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.OPTIONS;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The media types every endpoint offers, as HTTP content negotiation (RFC 9110), JSON-LD 1.1
 * (W3C) and problem details (RFC 9457) require, and as the GS1 EPCIS 2.0 OpenAPI lists them.
 *
 * <ul>
 *   <li>A JSON-LD document (an answer with {@code @context}: the event queries and the top-level
 *       collections) offers {@code application/json} first, the type the GS1 EPCIS 2.0 OpenAPI
 *       lists, so a client that accepts anything (or sends no Accept) gets what the standard
 *       promises; {@code application/ld+json} follows for a client that asks for JSON-LD.
 *   <li>An answer without {@code @context} never claims {@code application/ld+json}.
 *   <li>Every endpoint offers {@code application/json}: a GS1 client asking for it never gets 406.
 *   <li>No endpoint offers {@code application/problem+json} for its success: a problem is an
 *       error answer, typed by the exception mappers, never a representation to negotiate.
 *   <li>OPTIONS has no body, so it offers and consumes nothing: any Accept gets its Allow header.
 * </ul>
 */
class MediaTypeContractTest {

  static final String LD_JSON = "application/ld+json";
  static final String PROBLEM_JSON = "application/problem+json";
  static final List<Class<? extends Annotation>> VERBS =
      List.of(GET.class, POST.class, PUT.class, DELETE.class, PATCH.class);

  /** The answers with @context: event query documents and the top-level collections. */
  static boolean jsonLdDocument(final Class<?> type, final Method m) {
    if (!m.isAnnotationPresent(GET.class)) {
      return false;
    }
    final String path = m.isAnnotationPresent(Path.class) ? m.getAnnotation(Path.class).value() : "";
    final String name = type.getSimpleName();
    return name.endsWith("TopLevelApi")
        || (name.equals("EventsApi") && (path.equals("events") || path.equals("events/{eventID}")))
        || (name.equals("QueryApi") && path.equals("{queryName}/events"));
  }

  record Endpoint(Class<?> type, Method method, List<String> produces) {
    @Override
    public String toString() {
      return type.getSimpleName() + "#" + method.getName() + " " + produces;
    }
  }

  static List<Endpoint> endpoints() throws Exception {
    final List<Endpoint> out = new ArrayList<>();
    for (Class<?> type : resourceTypes()) {
      for (Method m : type.getDeclaredMethods()) {
        if (VERBS.stream().anyMatch(m::isAnnotationPresent) && m.isAnnotationPresent(Produces.class)) {
          out.add(new Endpoint(type, m, Arrays.stream(m.getAnnotation(Produces.class).value())
              .flatMap(v -> Arrays.stream(v.split(","))).map(String::trim).toList()));
        }
      }
    }
    assertTrue(out.size() > 30, "expected the EPCIS endpoints, found " + out.size());
    return out;
  }

  @Test
  void jsonLdDocumentsOfferJsonFirstAndJsonLdSecond() throws Exception {
    final List<String> wrong = new ArrayList<>();
    for (Endpoint e : endpoints()) {
      if (jsonLdDocument(e.type(), e.method())
          && !(e.produces().size() >= 2 && e.produces().get(0).equals(MediaType.APPLICATION_JSON)
              && e.produces().get(1).equals(LD_JSON))) {
        wrong.add(e.toString());
      }
    }
    assertEquals(List.of(), wrong);
  }

  @Test
  void onlyJsonLdDocumentsClaimJsonLd() throws Exception {
    assertEquals(List.of(), endpoints().stream()
        .filter(e -> !jsonLdDocument(e.type(), e.method()) && e.produces().contains(LD_JSON))
        .map(Endpoint::toString).toList());
  }

  @Test
  void everyEndpointOffersApplicationJson() throws Exception {
    assertEquals(List.of(), endpoints().stream()
        .filter(e -> !e.produces().contains(MediaType.APPLICATION_JSON))
        .map(Endpoint::toString).toList());
  }

  @Test
  void noSuccessIsNegotiatedAsProblemJson() throws Exception {
    assertEquals(List.of(), endpoints().stream()
        .filter(e -> e.produces().contains(PROBLEM_JSON))
        .map(Endpoint::toString).toList());
  }

  @Test
  void optionsOffersAndConsumesNothing() throws Exception {
    final List<String> wrong = new ArrayList<>();
    for (Class<?> type : resourceTypes()) {
      for (Method m : type.getDeclaredMethods()) {
        if (m.isAnnotationPresent(OPTIONS.class)
            && (m.isAnnotationPresent(Produces.class) || m.isAnnotationPresent(Consumes.class))) {
          wrong.add(type.getSimpleName() + "#" + m.getName());
        }
      }
    }
    assertEquals(List.of(), wrong);
  }

  /** Every class under io.openepcis.resource in target/classes. */
  static List<Class<?>> resourceTypes() throws Exception {
    final java.nio.file.Path root = java.nio.file.Path.of(MediaTypeContractTest.class.getProtectionDomain()
        .getCodeSource().getLocation().toURI()).resolveSibling("classes");
    final List<Class<?>> out = new ArrayList<>();
    try (Stream<java.nio.file.Path> files = Files.walk(root.resolve("io/openepcis/resource"))) {
      for (java.nio.file.Path f : files.filter(p -> p.toString().endsWith(".class") && !p.toString().contains("$")).toList()) {
        final String name = root.relativize(f).toString().replace('/', '.').replaceAll("\\.class$", "");
        try {
          out.add(Class.forName(name, false, MediaTypeContractTest.class.getClassLoader()));
        } catch (ClassNotFoundException | LinkageError notLoadable) {
          // generated or optional classes that need the application: no endpoints to check
        }
      }
    }
    return out;
  }
}
