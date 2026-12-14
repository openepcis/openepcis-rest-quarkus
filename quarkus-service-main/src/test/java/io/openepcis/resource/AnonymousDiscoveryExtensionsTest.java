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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.openepcis.custom.extension.cache.UserExtensionSchemaCache;
import io.openepcis.model.epcis.UserExtensionSchema;
import io.quarkus.security.identity.SecurityIdentity;
import java.util.List;
import org.junit.jupiter.api.Test;

/** An anonymous discovery learns the standard only, never the registered extensions. */
class AnonymousDiscoveryExtensionsTest {

  private static RestResourceUtil util(final boolean anonymous) {
    final UserExtensionSchema schema = new UserExtensionSchema();
    schema.setDefaultPrefix("tenantx");
    schema.setNamespace("https://example.com/tenant-x/");
    final UserExtensionSchemaCache cache = mock(UserExtensionSchemaCache.class);
    when(cache.getUserExtensionSchema()).thenReturn(List.of(schema));
    final RestResourceUtil util = new RestResourceUtil(null, null, cache, null);
    final SecurityIdentity identity = mock(SecurityIdentity.class);
    when(identity.isAnonymous()).thenReturn(anonymous);
    util.securityIdentity = identity;
    return util;
  }

  @Test
  void anonymousGetsNoRegisteredExtension() {
    assertEquals("", util(true).getSupportedGS1Extensions());
  }

  @Test
  void authenticatedGetsTheRegisteredExtensions() {
    assertEquals("tenantx=https://example.com/tenant-x/", util(false).getSupportedGS1Extensions());
  }
}
