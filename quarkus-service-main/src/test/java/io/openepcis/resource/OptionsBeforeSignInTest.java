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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.security.Authenticated;
import io.quarkus.security.PermissionsAllowed;
import jakarta.annotation.security.DenyAll;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.OPTIONS;
import jakarta.ws.rs.Path;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * OPTIONS answers Allow and the GS1 headers only, so a client can scan the repository before it
 * has credentials: every OPTIONS method, in the API interfaces and in their implementations, is
 * open to every caller.
 */
class OptionsBeforeSignInTest {

  private static final List<Class<?>> RESOURCES =
      List.of(
          RootResource.class,
          BizLocationsTopLevelResource.class,
          BizStepsTopLevelResource.class,
          CaptureResource.class,
          DispositionsTopLevelResource.class,
          EPCsTopLevelResource.class,
          EventsResource.class,
          EventTypesTopLevelResource.class,
          QueriesResource.class,
          ReadPointsTopLevelResource.class);

  @Test
  void everyOptionsMethodIsOpen() {
    final List<String> checked = new ArrayList<>();
    for (final Class<?> resource : RESOURCES) {
      for (final Class<?> type : types(resource)) {
        for (final Method method : type.getDeclaredMethods()) {
          if (!method.isAnnotationPresent(OPTIONS.class) && !isOptionsImplementation(resource, method)) {
            continue;
          }
          final String name = type.getSimpleName() + "." + method.getName();
          checked.add(name);
          assertTrue(method.isAnnotationPresent(PermitAll.class), name + " is not @PermitAll");
          for (final Class<? extends java.lang.annotation.Annotation> secured :
              List.of(PermissionsAllowed.class, RolesAllowed.class, Authenticated.class, DenyAll.class)) {
            assertFalse(method.isAnnotationPresent(secured), name + " carries @" + secured.getSimpleName());
          }
        }
      }
    }
    assertTrue(checked.size() > 20, "OPTIONS methods found: " + checked);
  }

  /**
   * HATEOAS: every member GET / lists answers OPTIONS; the HTTP permission 'discovery' opens OPTIONS
   * on it and below it, and capture/query/admin name the same paths so they still decide every other
   * method there.
   */
  @Test
  void everyListedMemberAnswersOptions() throws Exception {
    final Set<String> optionsPaths = new HashSet<>();
    for (final Class<?> resource : RESOURCES) {
      for (final Class<?> type : types(resource)) {
        final Path base = type.getAnnotation(Path.class);
        for (final Method method : type.getDeclaredMethods()) {
          if (method.isAnnotationPresent(OPTIONS.class)) {
            final Path sub = method.getAnnotation(Path.class);
            optionsPaths.add(normalize((base == null ? "" : base.value()) + "/" + (sub == null ? "" : sub.value())));
          }
        }
      }
    }
    final String config =
        Files.readString(java.nio.file.Path.of("../quarkus-rest-application/src/main/resources/application.yml"));
    final List<String> members = new ArrayList<>();
    for (final Class<?> resource : RESOURCES) {
      if (IsTopLevelResource.class.isAssignableFrom(resource)) {
        final IsTopLevelResource bean =
            (IsTopLevelResource) Mockito.mock(resource, Mockito.CALLS_REAL_METHODS);
        members.addAll(bean.topLevelResourceNames());
      }
    }
    assertTrue(members.size() >= 9, "members: " + members);
    final String discovery = block(config, "discovery");
    assertTrue(discovery.contains("methods: OPTIONS") && discovery.contains("policy: permit"), discovery);
    for (final String member : members) {
      assertTrue(optionsPaths.contains("/" + member), "GET / lists " + member + " but no OPTIONS /" + member + ": " + optionsPaths);
      for (final String path : List.of("- \"/" + member + "\"", "- \"/" + member + "/*\"")) {
        assertTrue(discovery.contains(path), "'discovery' does not open OPTIONS " + path);
        // the longest path wins: without the same path the method-less permissions would not decide GET/POST there
        for (final String permission : List.of("capture", "query", "admin")) {
          assertTrue(block(config, permission).contains(path), "'" + permission + "' lacks " + path);
        }
      }
    }
  }

  /** The lines of one permission under quarkus.http.auth.permission, up to the next permission. */
  private static String block(final String config, final String permission) {
    final int start = config.indexOf("\n        " + permission + ":\n");
    assertTrue(start >= 0, "no permission " + permission);
    // the next key at the same depth (eight spaces) or shallower ends the block
    final java.util.regex.Matcher next =
        java.util.regex.Pattern.compile("\n {0,8}\\S").matcher(config);
    final int end = next.find(start + 1) ? next.start() : config.length();
    return config.substring(start, end);
  }

  private static String normalize(final String path) {
    final String collapsed = ("/" + path).replaceAll("/+", "/");
    return collapsed.length() > 1 && collapsed.endsWith("/") ? collapsed.substring(0, collapsed.length() - 1) : collapsed;
  }

  private static List<Class<?>> types(final Class<?> resource) {
    final List<Class<?>> types = new ArrayList<>(List.of(resource));
    types.addAll(List.of(resource.getInterfaces()));
    return types;
  }

  /** A method that implements an interface method annotated with OPTIONS. */
  private static boolean isOptionsImplementation(final Class<?> resource, final Method method) {
    if (method.getDeclaringClass() != resource) {
      return false;
    }
    for (final Class<?> api : resource.getInterfaces()) {
      try {
        if (api.getMethod(method.getName(), method.getParameterTypes()).isAnnotationPresent(OPTIONS.class)) {
          return true;
        }
      } catch (final NoSuchMethodException ignored) {
        // not part of this interface
      }
    }
    return false;
  }
}
