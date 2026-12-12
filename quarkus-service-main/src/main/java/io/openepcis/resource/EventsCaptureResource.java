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

import io.openepcis.capture.api.CaptureEventManagementService;
import io.openepcis.capture.api.CaptureEventService;
import io.openepcis.capture.context.CaptureContext;
import io.openepcis.constants.CBVVersion;
import io.openepcis.constants.EPCISVersion;
import io.openepcis.model.epcis.EPCISEvent;
import io.openepcis.model.epcis.constants.CommonConstants;
import io.openepcis.resource.specs.EventsCaptureApi;
import io.quarkus.security.PermissionsAllowed;
import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.Optional;
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement;

@SecurityRequirement(name = "apiKey")
@SecurityRequirement(name = "apiKeySecret")
@SecurityRequirement(name = "bearerAuth")
@SecurityRequirement(name = "oidc")
@SecurityRequirement(name = "basicAuth")
public class EventsCaptureResource implements EventsCaptureApi {
  private final CaptureEventManagementService captureEventManagementService;
  private final RestResourceUtil restResourceUtil;
  private final CaptureContextUtil captureContextUtil;

  @PermissionsAllowed("capture")
  public Uni<Response> postEvent(SecurityIdentity securityIdentity, String epcisDocumentStr) {
    final CaptureContext ctx = captureContextUtil.createCaptureContext(securityIdentity);
    final Optional<CaptureEventService> captureEventService = captureEventManagementService.getCaptureEventService(ctx);
    final Uni<EPCISEvent> epcisEvent = captureEventService.get().captureSingleEvent(epcisDocumentStr, ctx);
    final String supportGS1Extensions = restResourceUtil.getSupportedGS1Extensions();
    final String epcisVersionHeader = restResourceUtil.responseEpcisVersion();
    final String cbvVersionHeader = restResourceUtil.responseCbvVersion();
    try {
      return epcisEvent.onItem().transform(event -> {
        try {
          final Response.ResponseBuilder builder = restResourceUtil.getRequestURL().isPresent() && event != null ? Response.created(new URI(String.format("%s/%s", restResourceUtil.getRequestURL().get(), event.getEventID()))) : Response.serverError();
          builder.header(CommonConstants.GS1_EPCIS_Capture_Limit, String.valueOf(captureEventService.get().getCaptureLimit()));
          builder.header(CommonConstants.GS1_EPCIS_Capture_File_Size_Limit, String.valueOf(captureEventService.get().getCaptureFileSizeLimit()));
          builder.header(CommonConstants.GS1_EPCIS_VERSION, epcisVersionHeader).header(CommonConstants.GS1_CBV_VERSION, cbvVersionHeader).header(HeaderConstants.GS1_EXTENSIONS, supportGS1Extensions);
          builder.entity(event);
          return builder.build();
        } catch (java.net.URISyntaxException e) {
          // the exception mappers answer with a problem response; an exception as the entity
          // went out serialised, stack trace included
          throw new IllegalStateException("cannot build the Location of event " + event.getEventID(), e);
        }
      });
    } catch (RuntimeException e) {
      return Uni.createFrom().failure(e);
    }
  }

  public EventsCaptureResource(CaptureEventManagementService captureEventManagementService, RestResourceUtil restResourceUtil, CaptureContextUtil captureContextUtil) {
    this.captureEventManagementService = captureEventManagementService;
    this.restResourceUtil = restResourceUtil;
    this.captureContextUtil = captureContextUtil;
  }
}
