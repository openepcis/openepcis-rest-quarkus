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
package io.openepcis.ce;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.startsWith;

import io.netty.handler.codec.http.HttpHeaderNames;
import io.openepcis.model.rest.exception.EpcisProblemTypes;
import io.openepcis.model.rest.exception.ProblemResponses;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.ws.rs.core.MediaType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

/**
 * A credential the HTTP layer refuses (proactive authentication, before any resource) is answered
 * with the EPCIS problem SecurityException (EPCIS 2.0, 12.10), with the challenge of the mechanism
 * and the CORS headers kept. {@link RejectingBearerAuthenticationMechanism} refuses every bearer
 * token, as the OIDC mechanism refuses an invalid one.
 */
@QuarkusTest
@QuarkusTestResource(OpenSearchTestResource.class)
@QuarkusTestResource(KafkaTestResource.class)
@EnabledIf("io.openepcis.ce.CommunityEditionCaptureQueryTest#dockerAvailable")
class AuthenticationFailedProblemTest {

  private static final String ORIGIN = "https://client.example.org";
  private static final String INVALID_TOKEN = RejectingBearerAuthenticationMechanism.SCHEME + " " + RejectingBearerAuthenticationMechanism.REJECTED_TOKEN;

  @Test
  @DisplayName("an invalid bearer token gets 401 with a SecurityException problem and the challenge")
  void invalidBearerTokenGetsProblem() {
    given()
        .header(HttpHeaderNames.AUTHORIZATION.toString(), INVALID_TOKEN)
        .header(HttpHeaderNames.ORIGIN.toString(), ORIGIN)
        .when()
        .get("/events")
        .then()
        .statusCode(401)
        .contentType(startsWith(ProblemResponses.PROBLEM_JSON))
        .header(HttpHeaderNames.WWW_AUTHENTICATE.toString(), equalTo(RejectingBearerAuthenticationMechanism.CHALLENGE))
        .header(HttpHeaderNames.ACCESS_CONTROL_ALLOW_ORIGIN.toString(), equalTo(ORIGIN))
        .header(HttpHeaderNames.VARY.toString(), containsStringIgnoringCase(HttpHeaderNames.ACCEPT.toString()))
        .body("type", endsWith(":" + EpcisProblemTypes.SECURITY_EXCEPTION))
        .body("status", equalTo(401))
        .body("title", equalTo("Unauthorized"))
        .body("detail", containsString("refused"));
  }

  @Test
  @DisplayName("a client that asks for XML gets the problem as XML")
  void invalidBearerTokenGetsXmlProblem() {
    given()
        .header(HttpHeaderNames.AUTHORIZATION.toString(), INVALID_TOKEN)
        .accept(MediaType.APPLICATION_XML)
        .when()
        .get("/events")
        .then()
        .statusCode(401)
        .contentType(startsWith(ProblemResponses.PROBLEM_XML))
        .header(HttpHeaderNames.WWW_AUTHENTICATE.toString(), equalTo(RejectingBearerAuthenticationMechanism.CHALLENGE))
        .body(containsString("EPCISException"))
        .body(containsString(EpcisProblemTypes.SECURITY_EXCEPTION));
  }

  @Test
  @DisplayName("without credentials nothing changes: the Community Edition lets every caller in")
  void noTokenAsBefore() {
    given()
        .header(HttpHeaderNames.ORIGIN.toString(), ORIGIN)
        .when()
        .get("/events")
        .then()
        .statusCode(200)
        .header(HttpHeaderNames.ACCESS_CONTROL_ALLOW_ORIGIN.toString(), equalTo(ORIGIN));
  }
}
