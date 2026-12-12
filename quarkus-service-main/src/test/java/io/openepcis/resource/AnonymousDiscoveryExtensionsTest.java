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
