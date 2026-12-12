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

import static io.openepcis.resource.ParameterConstants.*;
import static org.junit.jupiter.api.Assertions.*;

import io.openepcis.model.epcis.exception.NotAcceptedException;
import org.junit.jupiter.api.Test;

/** EPCIS goes up to 2.0.1, which goes with CBV 2.0.0; there is no CBV 2.0.1. */
class Gs1VersionsTest {

  private static void cbvVersion(final String value) {
    Gs1Versions.requireVersion(HeaderConstants.GS1_CBV_VERSION, value, PUBLISHED_CBV_RELEASES, DEFAULT_CBV_MIN_PARAMETER_VALUE, DEFAULT_CBV_MAX_PARAMETER_VALUE);
  }

  private static void cbvRange(final String min, final String max) {
    Gs1Versions.requireRange(HeaderConstants.GS1_CBV_MIN, min, HeaderConstants.GS1_CBV_MAX, max, PUBLISHED_CBV_RELEASES, DEFAULT_CBV_MIN_PARAMETER_VALUE, DEFAULT_CBV_MAX_PARAMETER_VALUE);
  }

  private static void epcisVersion(final String value) {
    Gs1Versions.requireVersion(HeaderConstants.GS1_EPCIS_VERSION, value, PUBLISHED_EPCIS_RELEASES, DEFAULT_EPCIS_MIN_PARAMETER_VALUE, DEFAULT_EPCIS_MAX_PARAMETER_VALUE);
  }

  @Test
  void latestReleases() {
    assertEquals(CBV_RELEASE_2_0_0, PUBLISHED_CBV_RELEASES.get(PUBLISHED_CBV_RELEASES.size() - 1));
    assertEquals(EPCIS_RELEASE_2_0_1, PUBLISHED_EPCIS_RELEASES.get(PUBLISHED_EPCIS_RELEASES.size() - 1));
    assertFalse(PUBLISHED_CBV_RELEASES.contains("2.0.1"));
  }

  @Test
  void singleVersionsMustBePublishedAndSupported() {
    cbvVersion(CBV_RELEASE_2_0_0);
    cbvVersion(CBV_RELEASE_1_2_2);
    cbvVersion(null);
    assertThrows(NotAcceptedException.class, () -> cbvVersion("2.0.1"));
    assertThrows(NotAcceptedException.class, () -> cbvVersion("2.0"));
    assertThrows(NotAcceptedException.class, () -> cbvVersion(CBV_RELEASE_1_1_0));
    epcisVersion(EPCIS_RELEASE_2_0_1);
    epcisVersion(EPCIS_RELEASE_1_2_0);
    assertThrows(NotAcceptedException.class, () -> epcisVersion("2.1.0"));
    assertThrows(NotAcceptedException.class, () -> epcisVersion(EPCIS_RELEASE_1_1_0));
  }

  @Test
  void rangesMustOverlap() {
    cbvRange(CBV_RELEASE_1_0_0, null);
    cbvRange(CBV_RELEASE_1_1_0, CBV_RELEASE_2_0_0);
    cbvRange(null, CBV_RELEASE_1_2_2);
    assertThrows(NotAcceptedException.class, () -> cbvRange(CBV_RELEASE_1_0_0, CBV_RELEASE_1_1_0));
    assertThrows(NotAcceptedException.class, () -> cbvRange(CBV_RELEASE_2_0_0, CBV_RELEASE_1_2_2));
    assertThrows(NotAcceptedException.class, () -> cbvRange(null, "2.0.1"));
  }

  @Test
  void configurationOutsideThePublishedReleasesFailsTheStart() {
    Gs1Versions.requireConfigured("gs1.cbv", PUBLISHED_CBV_RELEASES, DEFAULT_CBV_VERSION_PARAMETER_VALUE, DEFAULT_CBV_MIN_PARAMETER_VALUE, DEFAULT_CBV_MAX_PARAMETER_VALUE);
    assertThrows(IllegalStateException.class, () -> Gs1Versions.requireConfigured("gs1.cbv", PUBLISHED_CBV_RELEASES, CBV_RELEASE_2_0_0, CBV_RELEASE_1_2_2, "2.0.1"));
    assertThrows(IllegalStateException.class, () -> Gs1Versions.requireConfigured("gs1.cbv", PUBLISHED_CBV_RELEASES, CBV_RELEASE_1_1_0, CBV_RELEASE_1_2_2, CBV_RELEASE_2_0_0));
  }
}
