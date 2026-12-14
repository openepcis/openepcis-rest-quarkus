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
   * HATEOAS: every member GET / lists answers OPTIONS, and the HTTP permission 'discovery' opens
   * OPTIONS on /* to a client without credentials.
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
    // the permission sits on /*: a per-resource path would shadow capture/query/admin for every method
    assertTrue(config.contains("discovery:\n          paths: /*\n          policy: permit\n          methods: OPTIONS"),
        "the permission 'discovery' does not open OPTIONS on /*");
    for (final String member : members) {
      assertTrue(optionsPaths.contains("/" + member), "GET / lists " + member + " but no OPTIONS /" + member + ": " + optionsPaths);
    }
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
