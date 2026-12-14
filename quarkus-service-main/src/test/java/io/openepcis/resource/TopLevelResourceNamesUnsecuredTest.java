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

import io.quarkus.security.Authenticated;
import io.quarkus.security.PermissionsAllowed;
import jakarta.annotation.security.DenyAll;
import jakarta.annotation.security.RolesAllowed;
import java.lang.reflect.Method;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * GET / lists the names of the top-level resources before sign-in. The names are no data, so the
 * method that returns them must carry no security annotation: one that did made the anonymous
 * discovery of / answer 401.
 */
class TopLevelResourceNamesUnsecuredTest {

  private static final List<Class<? extends IsTopLevelResource>> RESOURCES =
      List.of(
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
  void namesNeedNoCredentials() throws NoSuchMethodException {
    for (final Class<? extends IsTopLevelResource> resource : RESOURCES) {
      final Method names = resource.getMethod("topLevelResourceNames");
      for (final Class<? extends java.lang.annotation.Annotation> secured :
          List.of(PermissionsAllowed.class, RolesAllowed.class, Authenticated.class, DenyAll.class)) {
        assertEquals(null, names.getAnnotation(secured),
            resource.getSimpleName() + ".topLevelResourceNames carries @" + secured.getSimpleName());
      }
    }
  }
}
