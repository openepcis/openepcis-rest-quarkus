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
import static org.junit.jupiter.api.Assertions.assertFalse;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * An endpoint that answers application/problem+json must also produce application/json.
 *
 * <p>POST /capture and DELETE /queries/{name} produced only problem+json and ld+json, so a client
 * sending the common {@code Accept: application/json} got 406 although the capture or delete
 * itself would have worked (the epc.is MCP server's capture_events failed this way). The JSON
 * type is listed last, so a client accepting anything still gets problem+json first.
 */
class ProducesApplicationJsonTest {

  private static final List<Class<? extends Annotation>> VERBS =
      List.of(GET.class, POST.class, PUT.class, DELETE.class, PATCH.class);

  @Test
  void everyProblemJsonEndpointAlsoProducesApplicationJson() throws Exception {
    final List<Class<?>> resources = resourceClasses();
    assertFalse(resources.isEmpty(), "no resource classes found");
    final List<String> missing = new ArrayList<>();
    for (Class<?> type : resources) {
      for (Method m : type.getDeclaredMethods()) {
        final Produces produces = m.getAnnotation(Produces.class);
        if (produces == null || VERBS.stream().noneMatch(m::isAnnotationPresent)) {
          continue;
        }
        final List<String> types = Arrays.asList(produces.value());
        if (types.contains("application/problem+json") && !types.contains(MediaType.APPLICATION_JSON)) {
          missing.add(type.getSimpleName() + "#" + m.getName() + " " + types);
        }
      }
    }
    assertEquals(List.of(), missing);
  }

  /** Every class under io.openepcis.resource on the test class path (target/classes). */
  private static List<Class<?>> resourceClasses() throws IOException, URISyntaxException {
    final Path root = Path.of(ProducesApplicationJsonTest.class.getProtectionDomain().getCodeSource()
        .getLocation().toURI()).resolveSibling("classes");
    final Path pkg = root.resolve("io/openepcis/resource");
    final List<Class<?>> out = new ArrayList<>();
    try (Stream<Path> files = Files.walk(pkg)) {
      for (Path f : files.filter(p -> p.toString().endsWith(".class") && !p.toString().contains("$")).toList()) {
        final String name = root.relativize(f).toString().replace('/', '.').replaceAll("\\.class$", "");
        try {
          out.add(Class.forName(name, false, ProducesApplicationJsonTest.class.getClassLoader()));
        } catch (ClassNotFoundException | LinkageError e) {
          // not loadable without the application (generated or optional classes): not an endpoint we can check
        }
      }
    }
    return out;
  }
}
