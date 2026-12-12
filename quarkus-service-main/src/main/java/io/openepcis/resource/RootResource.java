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

import static io.openepcis.model.epcis.constants.CommonConstants.COLLECTION;

import io.openepcis.model.dto.TopLevelResource;
import io.openepcis.model.epcis.constants.CommonConstants;
import jakarta.annotation.security.PermitAll;
import jakarta.enterprise.inject.Instance;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.OPTIONS;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The root of the EPCIS REST binding (EPCIS 2.0, 12.7.4): GET lists the top-level resources this
 * repository serves, OPTIONS answers the discovery request with the GS1 headers and Allow.
 *
 * <p>Neither existed: GET / answered 404, and OPTIONS / matched no method, so its 204 carried the
 * 404's problem content type and no Allow header. The members come from every resource that
 * declares itself top-level ({@link IsTopLevelResource}), so an edition that adds one lists it here
 * without touching this class.
 */
@Path("/")
@Tag(name = "Discovery", description = "Endpoints to obtain information about the endpoint, such as EPCIS and CBV versions or custom vocabularies.")
public class RootResource {

  private final Instance<IsTopLevelResource> topLevelResources;
  private final RestResourceUtil restResourceUtil;

  public RootResource(final Instance<IsTopLevelResource> topLevelResources, final RestResourceUtil restResourceUtil) {
    this.topLevelResources = topLevelResources;
    this.restResourceUtil = restResourceUtil;
  }

  @GET
  // a plain list of resource names, no JSON-LD document (the OpenAPI names no media type for /)
  @Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
  // the names of the resources are no data; a browser sent to / after logout must not land on the login again
  @PermitAll
  @Operation(summary = "Returns the list of top level resources available for this EPCIS repository.")
  @APIResponse(responseCode = "200", description = "Returns all supported EPCIS top-level resources.")
  public TopLevelResource topLevelResources() {
    restResourceUtil.verifyVersionHeaders();
    final List<String> members = topLevelResources.stream()
        .flatMap(resource -> resource.topLevelResourceNames().stream())
        .distinct()
        .sorted()
        .toList();
    return new TopLevelResource(COLLECTION, members, List.of(CommonConstants.EPCIS_DEFAULT_NAMESPACE));
  }

  @OPTIONS
  // discovery before sign-in: Allow and the GS1 headers only, the same for every caller, and the
  // registered extensions only once authenticated (RestResourceUtil.getSupportedGS1Extensions)
  @PermitAll
  @Operation(summary = "Query server settings, EPCIS version(s) and related vocabularies/standards.")
  @APIResponse(responseCode = "204", description = "The GS1 discovery headers and Allow.")
  public Response discovery() {
    // the headers are added by RootDiscoveryResponseFilter, as for every other resource
    return Response.noContent().build();
  }
}
