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

import io.openepcis.model.epcis.exception.NotAcceptedException;
import java.util.List;
import java.util.Optional;

/**
 * Checks the GS1-EPCIS-* and GS1-CBV-* request headers (EPCIS 2.0, 12.3) against the releases GS1
 * has published ({@link ParameterConstants#PUBLISHED_EPCIS_RELEASES},
 * {@link ParameterConstants#PUBLISHED_CBV_RELEASES}) and the range this server supports. What
 * cannot be served is refused with 406 before anything is done.
 *
 * <p>The event hash generator knows a CBV "2.0.1" of its own; it names a hash variant, not a CBV
 * release, and never passes these checks.
 */
public final class Gs1Versions {

  private Gs1Versions() {}

  /**
   * A single version (GS1-EPCIS-Version, GS1-CBV-Version): a published release within [min, max].
   * Empty if the header is absent.
   */
  public static Optional<String> requireVersion(final String header, final String value, final List<String> published, final String min, final String max) {
    if (value == null || value.isBlank()) {
      return Optional.empty();
    }
    final String version = value.trim();
    if (!published.contains(version) || compare(version, min) < 0 || compare(version, max) > 0) {
      throw new NotAcceptedException(header + ": " + version + " is not supported. This server supports the published releases from " + min + " to " + max + ".");
    }
    return Optional.of(version);
  }

  /**
   * A client's range (GS1-*-Min, GS1-*-Max): each bound a published release, min not above max,
   * and the range overlapping [serverMin, serverMax]. A missing bound is open.
   */
  public static void requireRange(final String minHeader, final String minValue, final String maxHeader, final String maxValue, final List<String> published, final String serverMin, final String serverMax) {
    final Optional<String> min = published(minHeader, minValue, published);
    final Optional<String> max = published(maxHeader, maxValue, published);
    if (min.isPresent() && max.isPresent() && compare(min.get(), max.get()) > 0) {
      throw new NotAcceptedException(minHeader + " " + min.get() + " is above " + maxHeader + " " + max.get() + ".");
    }
    if (min.isPresent() && compare(min.get(), serverMax) > 0 || max.isPresent() && compare(max.get(), serverMin) < 0) {
      throw new NotAcceptedException("The requested range " + min.orElse("") + ".." + max.orElse("") + " does not overlap the supported range " + serverMin + ".." + serverMax + ".");
    }
  }

  /**
   * Fails the start of a server configured outside the published releases, so that a version GS1
   * never published (such as CBV 2.0.1) cannot be advertised.
   */
  public static void requireConfigured(final String what, final List<String> published, final String version, final String min, final String max) {
    for (final String v : List.of(version, min, max)) {
      if (!published.contains(v)) {
        throw new IllegalStateException(what + " is configured as " + version + " (" + min + ".." + max + "), but " + v + " is not a published release " + published + ".");
      }
    }
    if (compare(min, version) > 0 || compare(version, max) > 0) {
      throw new IllegalStateException(what + " " + version + " is outside its configured range " + min + ".." + max + ".");
    }
  }

  private static Optional<String> published(final String header, final String value, final List<String> published) {
    if (value == null || value.isBlank()) {
      return Optional.empty();
    }
    if (!published.contains(value.trim())) {
      throw new NotAcceptedException(header + ": " + value.trim() + " is not a published release " + published + ".");
    }
    return Optional.of(value.trim());
  }

  /** Compares two published releases; only called with values from the published lists. */
  static int compare(final String a, final String b) {
    final String[] x = a.split("\\.");
    final String[] y = b.split("\\.");
    for (int i = 0; i < Math.max(x.length, y.length); i++) {
      final int p = i < x.length ? Integer.parseInt(x[i]) : 0;
      final int q = i < y.length ? Integer.parseInt(y[i]) : 0;
      if (p != q) {
        return Integer.compare(p, q);
      }
    }
    return 0;
  }
}
