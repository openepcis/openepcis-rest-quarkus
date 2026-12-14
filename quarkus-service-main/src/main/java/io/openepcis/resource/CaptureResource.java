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

import jakarta.annotation.security.PermitAll;
import io.openepcis.capture.api.CaptureEventManagementService;
import io.openepcis.capture.api.CaptureEventService;
import io.openepcis.capture.context.CaptureContext;
import io.openepcis.constants.CBVVersion;
import io.openepcis.constants.EPCISFormat;
import io.openepcis.constants.EPCISVersion;
import io.openepcis.model.epcis.constants.CommonConstants;
import com.fasterxml.jackson.core.JsonProcessingException;
import io.openepcis.converter.exception.FormatConverterException;
import io.openepcis.model.epcis.exception.CaptureValidationException;
import io.openepcis.model.epcis.exception.EPCISException;
import javax.xml.stream.XMLStreamException;
import org.xml.sax.SAXException;
import io.openepcis.model.epcis.exception.UnsupportedMediaTypeException;
import io.openepcis.resource.specs.CaptureApi;
import io.quarkus.security.PermissionsAllowed;
import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.HttpServerRequest;
import jakarta.ws.rs.core.Response;
import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.Set;
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@SecurityRequirement(name = "apiKey")
@SecurityRequirement(name = "apiKeySecret")
@SecurityRequirement(name = "bearerAuth")
@SecurityRequirement(name = "oidc")
@SecurityRequirement(name = "basicAuth")
public class CaptureResource implements IsTopLevelResource, CaptureApi {
  static final Logger log = LoggerFactory.getLogger(CaptureResource.class);
  private final CaptureEventManagementService captureEventManagementService;
  private final CaptureContextUtil captureContextUtil;
  private final RestResourceUtil restResourceUtil;

  @PermitAll
  public Response captureCaptureIDOptions() {
    return Response.noContent().build();
  }

  @PermitAll
  public Response captureOptions() {
    final EPCISFormat format = restResourceUtil.epcisFormat().orElse(EPCISFormat.JSON_LD);
    final EPCISVersion version = restResourceUtil.epcisVersion().orElse(captureEventManagementService.getEPCISVersion());
    return Response.noContent().build();
  }

  @PermissionsAllowed("capture")
  public Uni<Response> capturePost(SecurityIdentity securityIdentity, HttpServerRequest request) {
    final CaptureContext ctx = captureContextUtil.createCaptureContext(securityIdentity);
    final Optional<CaptureEventService> captureEventService = captureEventManagementService.getCaptureEventService(ctx);
    if (captureEventService.isEmpty()) {
      throw new UnsupportedMediaTypeException("unable to find captureEventService for request");
    }
    // everything the answer needs from the request is read here, on the request's own thread;
    // the body may finish arriving on another one
    final String supportGS1Extensions = restResourceUtil.getSupportedGS1Extensions();
    final Optional<String> requestURL = restResourceUtil.getRequestURL();
    final String epcisVersion = restResourceUtil.responseEpcisVersion();
    final String cbvVersion = restResourceUtil.responseCbvVersion();
    final Uni<CaptureContext> uniContext = captureEventService.get().captureDocument(body(request), ctx);
    return uniContext.onItem().transform(captureContext -> {
      final Response.ResponseBuilder builder = Response.accepted();
      if (requestURL.isPresent()) {
        final String captureURL = String.format("%s/%s", requestURL.get(), captureContext.getCaptureID());
        builder.header(CommonConstants.LOCATION, captureURL).header(CommonConstants.GS1_EPCIS_VERSION, epcisVersion).header(CommonConstants.GS1_CBV_VERSION, cbvVersion).header(HeaderConstants.GS1_EXTENSIONS, supportGS1Extensions);
      }
      return builder.build();
    }).onFailure(CaptureResource::isFaultOfTheDocument).transform(ex -> new CaptureValidationException(ex.getMessage(), ex, false, true));
  }

  /**
   * A document that cannot be read (broken JSON or XML, a failed conversion) is the client's
   * fault, a 400 ValidationException. Every other failure reaches the exception mappers as it is,
   * so a fault of the server stays a 5xx. This used to answer every failure with 400 and a body
   * that was no problem response.
   */
  static boolean isFaultOfTheDocument(final Throwable failure) {
    for (Throwable t = failure; t != null; t = t.getCause() == t ? null : t.getCause()) {
      if (t instanceof EPCISException || t instanceof CaptureValidationException) {
        return false;
      }
      if (t instanceof JsonProcessingException || t instanceof FormatConverterException || t instanceof XMLStreamException || t instanceof SAXException) {
        return true;
      }
    }
    return false;
  }

  /**
   * The body as Vert.x delivers it. Read through an {@code InputStream} instead, RESTEasy Reactive
   * moves any body above its 10 KB input buffer to a blocking stream on a worker.
   */
  static Multi<ByteBuffer> body(HttpServerRequest request) {
    return io.vertx.mutiny.core.http.HttpServerRequest.newInstance(request).toMulti()
        .map(buffer -> ByteBuffer.wrap(buffer.getBytes()));
  }

  @Override
  public Set<String> topLevelResourceNames() {
    return Set.of("capture");
  }

  public CaptureResource(CaptureEventManagementService captureEventManagementService, CaptureContextUtil captureContextUtil, RestResourceUtil restResourceUtil) {
    this.captureEventManagementService = captureEventManagementService;
    this.captureContextUtil = captureContextUtil;
    this.restResourceUtil = restResourceUtil;
  }
}
