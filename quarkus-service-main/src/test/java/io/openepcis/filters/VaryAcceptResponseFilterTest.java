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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.openepcis.resource.specs.EventsApi;
import io.openepcis.resource.specs.QueryApi;
import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class VaryAcceptResponseFilterTest {

  private static Method method(final Class<?> type, final String name) {
    return Arrays.stream(type.getMethods()).filter(m -> m.getName().equals(name)).findFirst().orElseThrow();
  }

  private static jakarta.ws.rs.container.ResourceInfo info(final Class<?> type, final Method m) {
    return new jakarta.ws.rs.container.ResourceInfo() {
      @Override
      public Method getResourceMethod() {
        return m;
      }

      @Override
      public Class<?> getResourceClass() {
        return type;
      }
    };
  }

  @Test
  void anEventQueryIsNegotiated() {
    assertTrue(VaryAcceptResponseFilter.negotiated(info(EventsApi.class, method(EventsApi.class, "eventsGet"))));
  }

  @Test
  void anAnswerWithOneTypeIsNot() {
    assertFalse(VaryAcceptResponseFilter.negotiated(info(QueryApi.class, method(QueryApi.class, "queriesGet"))));
  }

  @Test
  void noMatchedMethodIsNoVary() {
    assertFalse(VaryAcceptResponseFilter.negotiated(null));
  }

  @Test
  void acceptIsAddedOnceToWhatVaryAlreadySays() {
    final var headers = new jakarta.ws.rs.core.MultivaluedHashMap<String, Object>();
    final var response = org.mockito.Mockito.mock(jakarta.ws.rs.container.ContainerResponseContext.class);
    org.mockito.Mockito.when(response.getHeaders()).thenReturn(headers);
    org.mockito.Mockito.when(response.getHeaderString("Vary")).thenAnswer(i -> headers.getFirst("Vary") == null ? null : String.valueOf(headers.getFirst("Vary")));
    headers.putSingle("Vary", "Origin");
    VaryAcceptResponseFilter.add(response);
    VaryAcceptResponseFilter.add(response);
    assertEquals("Origin, Accept", headers.getFirst("Vary"));
  }
}
