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

import java.util.List;

public interface ParameterConstants {
  // The releases GS1 has published (https://ref.gs1.org/standards/epcis/archive, checked
  // 2026-12-12). EPCIS 2.0.1 is the latest EPCIS release and goes with CBV 2.0.0, the latest CBV
  // release; there is no CBV 2.0.1. The lists hold what ref.gs1.org publishes, so CBV 1.2.0 and
  // 1.2.1, superseded by 1.2.2, are not in them.
  String EPCIS_RELEASE_1_0_0 = "1.0.0";
  String EPCIS_RELEASE_1_0_1 = "1.0.1";
  String EPCIS_RELEASE_1_1_0 = "1.1.0";
  String EPCIS_RELEASE_1_2_0 = "1.2.0";
  String EPCIS_RELEASE_2_0_0 = "2.0.0";
  String EPCIS_RELEASE_2_0_1 = "2.0.1";
  List<String> PUBLISHED_EPCIS_RELEASES = List.of(EPCIS_RELEASE_1_0_0, EPCIS_RELEASE_1_0_1, EPCIS_RELEASE_1_1_0, EPCIS_RELEASE_1_2_0, EPCIS_RELEASE_2_0_0, EPCIS_RELEASE_2_0_1);

  String CBV_RELEASE_1_0_0 = "1.0.0";
  String CBV_RELEASE_1_1_0 = "1.1.0";
  String CBV_RELEASE_1_2_2 = "1.2.2";
  String CBV_RELEASE_2_0_0 = "2.0.0";
  List<String> PUBLISHED_CBV_RELEASES = List.of(CBV_RELEASE_1_0_0, CBV_RELEASE_1_1_0, CBV_RELEASE_1_2_2, CBV_RELEASE_2_0_0);

  String DEFAULT_PER_PAGE_PARAMETER_VALUE = "30";
  String DEFAULT_EPCIS_VERSION_PARAMETER_VALUE = EPCIS_RELEASE_2_0_1;
  String DEFAULT_EPCIS_MIN_PARAMETER_VALUE = EPCIS_RELEASE_1_2_0;
  String DEFAULT_EPCIS_MAX_PARAMETER_VALUE = EPCIS_RELEASE_2_0_1;
  /** GS1-EPC-Format when absent: "If absent the default value is Always_GS1_Digital_Link" (openapi). */
  String DEFAULT_EPC_FORMAT_PARAMETER_VALUE = "Always_GS1_Digital_Link";
  /** GS1-CBV-XML-Format when absent, and for every JSON answer: CBV values as captured. */
  String DEFAULT_CBV_XML_FORMAT_PARAMETER_VALUE = "Never_Translates";
  String DEFAULT_CBV_VERSION_PARAMETER_VALUE = CBV_RELEASE_2_0_0;
  String DEFAULT_CBV_MIN_PARAMETER_VALUE = CBV_RELEASE_1_2_2;
  String DEFAULT_CBV_MAX_PARAMETER_VALUE = CBV_RELEASE_2_0_0;
}
