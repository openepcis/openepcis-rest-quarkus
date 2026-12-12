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
import io.openepcis.config.ApplicationConfigService;
import io.openepcis.constants.CBVVersion;
import io.openepcis.constants.EPCISFormat;
import io.openepcis.constants.EPCISVersion;
import io.openepcis.core.model.PaginationSupport;
import io.openepcis.custom.extension.cache.UserExtensionSchemaCache;
import io.openepcis.model.dto.EPCPageResult;
import io.openepcis.model.dto.QueryResult;
import io.openepcis.model.dto.TopLevelResource;
import io.openepcis.model.epcis.EPCISEvent;
import io.openepcis.model.epcis.EPCISQueryBody;
import io.openepcis.model.epcis.EPCISQueryDocument;
import io.openepcis.model.epcis.constants.CommonConstants;
import io.openepcis.model.epcis.constants.QueryParameterConstants;
import io.openepcis.model.epcis.exception.NotAcceptedException;
import io.openepcis.model.epcis.exception.QueryParameterException;
import io.openepcis.model.epcis.format.CBVFormat;
import io.openepcis.model.epcis.format.EPCFormat;
import io.openepcis.query.context.DefaultQueryContext;
import io.openepcis.query.context.DefaultSubscriptionContext;
import io.openepcis.query.context.QueryContext;
import io.openepcis.query.context.SubscriptionContext;
import io.openepcis.query.data.QueryParamName;
import io.openepcis.query.data.ValueType;
import io.openepcis.service.api.UserDetailsExtractor;
import io.openepcis.service.context.DefaultEPCISContext;
import io.openepcis.service.context.EPCISContext;
import io.openepcis.service.util.Constants;
import io.openepcis.service.util.QueryDocumentUtil;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.core.MultiMap;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServerRequest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.apache.commons.lang3.StringUtils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import static io.openepcis.repository.Constants.*;
import static io.openepcis.model.epcis.constants.CommonConstants.COLLECTION;

@ApplicationScoped
public class RestResourceUtil {
  public static final Set<String> EPC_FORMATS = Set.of(EPCFormat.values()).stream().map(EPCFormat::name).collect(Collectors.toSet());
  public static final Set<String> CBV_FORMATS = Set.of(CBVFormat.values()).stream().map(CBVFormat::name).collect(Collectors.toSet());
  public static final String FORMAT_NEXT_PAGE_TOKEN = "?nextPageToken=%s";
  private final ApplicationConfigService appConfigService;
  private final CaptureEventManagementService captureEventManagementService;
  private final UserExtensionSchemaCache userExtensionSchemaCache;
  private final UserDetailsExtractor userDetailsExtractor;
  @Inject
  HttpServerRequest request;
  @Context
  UriInfo uriInfo;
  @Context
  SecurityIdentity securityIdentity;

  public Response.ResponseBuilder addDiscoveryOptionHeaders(final Response.ResponseBuilder responseBuilder) {
    return addDiscoveryOptionHeaders(Optional.empty(), responseBuilder);
  }

  public Response.ResponseBuilder addDiscoveryOptionHeaders(final Optional<CaptureEventService> captureEventService, final Response.ResponseBuilder responseBuilder) {
    getDiscoverOptionHeaders(captureEventService).entrySet().stream().forEach(entry -> {
      responseBuilder.header(entry.getKey(), entry.getValue());
    });
    return responseBuilder;
  }

  public Map<String, String> getDiscoverOptionHeaders() {
    return getDiscoverOptionHeaders(Optional.empty());
  }

  public Map<String, String> getDiscoverOptionHeaders(final Optional<CaptureEventService> captureEventService) {
    final Map<String, String> headers = new HashMap<>();
    headers.put(CommonConstants.GS1_EPCIS_VERSION, epcisVersionDefault());
    headers.put(CommonConstants.GS1_EPCIS_MIN, epcisVersionMin());
    headers.put(CommonConstants.GS1_EPCIS_MAX, epcisVersionMax());
    headers.put(CommonConstants.GS1_CBV_VERSION, cbvVersionDefault());
    headers.put(CommonConstants.GS1_CBV_MIN, cbvVersionMin());
    headers.put(CommonConstants.GS1_CBV_MAX, cbvVersionMax());
    headers.put(CommonConstants.GS1_EPC_FORMAT, String.join(",", EPC_FORMATS));
    // announced whatever the client sends: EPCIS 2.0 12.3 has OPTIONS name every supported header,
    // and a client learns from it that XML answers can carry CBV values as URN or Web URI
    headers.put(CommonConstants.GS1_CBV_XML_FORMAT, String.join(",", CBV_FORMATS));
    if (captureEventService.isPresent()) {
      final CaptureEventService eventService = captureEventService.get();
      headers.put(CommonConstants.GS1_EPCIS_Capture_Limit, eventService.getCaptureLimit().toString());
      headers.put(CommonConstants.GS1_EPCIS_Capture_File_Size_Limit, BigDecimal.valueOf(eventService.getCaptureFileSizeLimit()).setScale(0, RoundingMode.DOWN).toPlainString());
      // both rollback and proceed are supported, which the EPCIS OpenAPI announces as "all"
      headers.put(CommonConstants.GS1_Capture_Error_Behaviour, CommonConstants.CAPTURE_ERROR_BEHAVIOUR_ALL);
    }
    headers.put(HeaderConstants.GS1_EXTENSIONS, getSupportedGS1Extensions());
    headers.put(CommonConstants.GS1_Vendor_VERSION, appConfigService.gs1().vendor().version());
    return headers;
  }

  public Optional<String> getContentType() {
    return getRequest().map(r -> r.headers().get(HttpHeaders.CONTENT_TYPE));
  }

  public Optional<HttpServerRequest> getRequest() {
    return Optional.of(request);
  }

  public Optional<HttpMethod> getHttpMethod() {
    return getRequest().map(r -> r.method());
  }

  public Optional<String> getRequestURL() {
    return getRequest().map(r -> r.uri().toString());
  }

  public Optional<String> getAcceptHeader() {
    return getRequest().map(r -> r.headers().get(HttpHeaders.ACCEPT));
  }

  public Optional<Long> getContentLength() {
    final Optional<String> h = getRequest().map(r -> r.headers().get(HttpHeaders.CONTENT_LENGTH));
    return h.map(Long::parseLong);
  }

  /** Who is calling, as the edition's {@link UserDetailsExtractor} reads it. */
  public String getUserId(SecurityIdentity securityIdentity) {
    return userDetailsExtractor.getUserId(securityIdentity);
  }

  public static Set<String> getUserRoles(SecurityIdentity securityIdentity) {
    return securityIdentity.getRoles();
  }

  // The versions this server advertises and answers with. OPTIONS and every other response read
  // them here, and requests are checked against them here, so the two cannot drift apart.

  /** The EPCIS version answered when the client names none: the highest one supported, 2.0.1. */
  public String epcisVersionDefault() {
    return captureEventManagementService.getEPCISVersionMax().getVersion();
  }

  public String epcisVersionMin() {
    return captureEventManagementService.getEPCISVersionMin().getVersion();
  }

  public String epcisVersionMax() {
    return captureEventManagementService.getEPCISVersionMax().getVersion();
  }

  /** CBV 2.0.0, the latest CBV release, which EPCIS 2.0.1 goes with. */
  public String cbvVersionDefault() {
    return appConfigService.gs1().cbv().version();
  }

  public String cbvVersionMin() {
    return appConfigService.gs1().cbv().min();
  }

  public String cbvVersionMax() {
    return appConfigService.gs1().cbv().max();
  }

  /** A server configured with a CBV version GS1 never published does not start. */
  void checkConfiguredVersions(@Observes StartupEvent event) {
    Gs1Versions.requireConfigured("gs1.cbv", ParameterConstants.PUBLISHED_CBV_RELEASES, cbvVersionDefault(), cbvVersionMin(), cbvVersionMax());
    Gs1Versions.requireConfigured("EPCIS", ParameterConstants.PUBLISHED_EPCIS_RELEASES, epcisVersionDefault(), epcisVersionMin(), epcisVersionMax());
  }

  /**
   * Refuses with 406 any GS1-EPCIS-* or GS1-CBV-* request header this server cannot serve. Called
   * before a request does anything, so that a refused request has changed nothing.
   */
  public void verifyVersionHeaders() {
    requestedEpcisVersion();
    requestedCbvVersion();
    Gs1Versions.requireRange(HeaderConstants.GS1_EPCIS_MIN, request.getHeader(HeaderConstants.GS1_EPCIS_MIN), HeaderConstants.GS1_EPCIS_MAX, request.getHeader(HeaderConstants.GS1_EPCIS_MAX), ParameterConstants.PUBLISHED_EPCIS_RELEASES, epcisVersionMin(), epcisVersionMax());
    Gs1Versions.requireRange(HeaderConstants.GS1_CBV_MIN, request.getHeader(HeaderConstants.GS1_CBV_MIN), HeaderConstants.GS1_CBV_MAX, request.getHeader(HeaderConstants.GS1_CBV_MAX), ParameterConstants.PUBLISHED_CBV_RELEASES, cbvVersionMin(), cbvVersionMax());
  }

  private Optional<String> requestedEpcisVersion() {
    return Gs1Versions.requireVersion(HeaderConstants.GS1_EPCIS_VERSION, request.getHeader(HeaderConstants.GS1_EPCIS_VERSION), ParameterConstants.PUBLISHED_EPCIS_RELEASES, epcisVersionMin(), epcisVersionMax());
  }

  private Optional<String> requestedCbvVersion() {
    return Gs1Versions.requireVersion(HeaderConstants.GS1_CBV_VERSION, request.getHeader(HeaderConstants.GS1_CBV_VERSION), ParameterConstants.PUBLISHED_CBV_RELEASES, cbvVersionMin(), cbvVersionMax());
  }

  /** The requested CBV version, else the default; 406 for one this server does not support. */
  public String responseCbvVersion() {
    return requestedCbvVersion().orElse(cbvVersionDefault());
  }

  /** The requested EPCIS version, else the default; 406 for one this server does not support. */
  public String responseEpcisVersion() {
    return requestedEpcisVersion().orElse(epcisVersionDefault());
  }

  public EPCISContext epcisContext() {
    verifyVersionHeaders();
    MultiMap requestHeaders = request.headers();
    Optional<String> epcisVersion = Optional.of(responseEpcisVersion());
    Optional<String> epcisVersionMin = Optional.ofNullable(requestHeaders.get(HeaderConstants.GS1_EPCIS_MIN)).or(() -> Optional.of(epcisVersionMin()));
    Optional<String> epcisVersionMax = Optional.ofNullable(requestHeaders.get(HeaderConstants.GS1_EPCIS_MAX)).or(() -> Optional.of(epcisVersionMax()));
    Optional<String> cbvVersion = Optional.of(responseCbvVersion());
    Optional<String> cbvVersionMin = Optional.ofNullable(requestHeaders.get(HeaderConstants.GS1_CBV_MIN)).or(() -> Optional.of(cbvVersionMin()));
    Optional<String> cbvVersionMax = Optional.ofNullable(requestHeaders.get(HeaderConstants.GS1_CBV_MAX)).or(() -> Optional.of(cbvVersionMax()));
    Optional<String> epcFormat = Objects.isNull(requestHeaders.get(HeaderConstants.GS1_EPC_FORMAT)) ? Optional.of(ParameterConstants.DEFAULT_EPC_FORMAT_PARAMETER_VALUE) : Optional.of(requestHeaders.get(HeaderConstants.GS1_EPC_FORMAT));
    final EPCISFormat epcisFormat = EPCISFormat.fromString(getAcceptHeader().orElse(getContentType().orElse(""))).orElse(EPCISFormat.JSON_LD);
    // GS1-CBV-XML-Format applies to XML only: "This option is not available for JSON/JSON-LD" (openapi)
    Optional<String> cbvFormat = Objects.isNull(requestHeaders.get(HeaderConstants.GS1_CBV_XML_FORMAT)) || !EPCISFormat.XML.equals(epcisFormat) ? Optional.of(ParameterConstants.DEFAULT_CBV_XML_FORMAT_PARAMETER_VALUE) : Optional.of(requestHeaders.get(HeaderConstants.GS1_CBV_XML_FORMAT));
    final EPCISContext epcisContext = new DefaultEPCISContext(epcisFormat.getMediaType(), epcisVersion, epcisVersionMin, epcisVersionMax, cbvVersion, cbvVersionMin, cbvVersionMax, epcFormat, cbvFormat);
    return epcisContext;
  }

  /**
   * The shape of something meant as an EPCIS filter.
   *
   * <p>Deliberately about the <em>shape</em> and not the list of known names:
   * whether a parameter was meant as a filter is visible from its operator
   * prefix, and that is what separates a typo worth refusing from a stray
   * redirect parameter worth ignoring.
   */
  private static final Pattern LOOKS_LIKE_A_FILTER =
      Pattern.compile("^(EQ|NEQ|GT|GE|LT|LE|EXISTS|MATCH|WD|HASATTR|EQATTR)(_INNER)?_.+");

  static boolean looksLikeAFilter(final String parameterName) {
    return parameterName != null && LOOKS_LIKE_A_FILTER.matcher(parameterName).matches();
  }

  public QueryContext queryContext() {
    try {
      final Map<String, Object> params = new HashMap<>();
      params.put(Constants.VISIBLE, true);
      uriInfo.getQueryParameters().entrySet().forEach(e -> {
        try {
          // List values are separated by "|" (EPCIS 2.0 12.8.5, openapi pipeDelimited), split later
          // by the query mapper. A comma is part of the value: TDS lets an EPC URN carry one raw, and
          // splitting at it tore such a value apart.
          List<String> values = List.copyOf(e.getValue());
          params.put(e.getKey(), getRequiredValueType(e.getKey(), values));
        } catch (IllegalArgumentException ex) {
          // Two very different things arrive here, and treating them alike was
          // the mistake. A parameter left over from an OIDC redirect (code,
          // state, session_state) has nothing to do with the query and must not
          // break it — that is what this catch was for. A misspelt *filter* is
          // the opposite case: dropping it answers the query as though no filter
          // had been asked for, and the caller cannot tell a full result from a
          // filtered one. Measured on a running repository: EQ_voelligerUnsinn=42
          // returned exactly the unfiltered set.
          if (looksLikeAFilter(e.getKey())) {
            throw new QueryParameterException(String.format(
                "'%s' is not an EPCIS query parameter. It was refused rather than ignored:"
                    + " ignoring it would have answered as though no filter had been given.",
                e.getKey()));
          }
        }
      });
      EPCISContext epcisContext = epcisContext();
      String gs1Extensions = request.getHeader(HeaderConstants.GS1_EXTENSIONS);
      if (StringUtils.isNotBlank(gs1Extensions)) {
        epcisContext.getGs1Extensions().set(Optional.of(gs1Extensions));
      }
      return new DefaultQueryContext(epcisContext, params);
    } catch (NotAcceptedException e) {
      // an unsupported GS1-* version is a 406 (EPCIS 2.0, 12.3), not a malformed query parameter
      throw e;
    } catch (RuntimeException e) {
      throw new QueryParameterException(e.getMessage(), e);
    }
  }

  @Deprecated
  public void verifyGS1Headers(String epcisVersion, Optional<String> epcisMin, Optional<String> epcisMax, Optional<String> cbvMin, Optional<String> cbvMax, Optional<String> cbvVersion) {
  }

  public void validateFormatOfGS1Headers(String epcisVersion, Optional<String> epcisMin, Optional<String> epcisMax, Optional<String> cbvMin, Optional<String> cbvMax, Optional<String> cbvVersion, Optional<String> epcFormat, Optional<String> cbvFormat) {
    final Map<String, String> headers = getHeadersMap(epcisVersion, epcisMin, epcisMax, cbvMin, cbvMax, cbvVersion);
    if (EPCISVersion.fromString(epcisVersion).isEmpty()) {
      throw new NotAcceptedException(String.format("GS1-EPCIS-Version shall be one of %s", String.join(",", Stream.of(EPCISVersion.values()).map(EPCISVersion::getVersion).toList())));
    }
    if (epcFormat.isPresent()) {
      try {
        EPCFormat.valueOf(epcFormat.get());
      } catch (IllegalArgumentException e) {
        throw new NotAcceptedException("Supported values for GS1-EPC-Format are: " + EPC_FORMATS);
      }
    }
    if (cbvFormat.isPresent()) {
      try {
        CBVFormat.valueOf(cbvFormat.get());
      } catch (IllegalArgumentException e) {
        throw new NotAcceptedException("Supported values for GS1-CBV-Format are: " + CBV_FORMATS);
      }
    }
  }

  public void isGs1CBVXmlFormatHeaderApplicable(Optional<String> cbvFormat, Optional<String> acceptHeader) {
    if (cbvFormat.isPresent() && (acceptHeader.isPresent() && !acceptHeader.get().toLowerCase().contains("/xml") && !acceptHeader.get().toLowerCase().contains("+xml"))) {
      throw new NotAcceptedException("GS1-CBV-XML-FORMAT header is applicable for application/xml contentType only.");
    }
  }

  public Optional<String> getCBVFormatValue(Optional<String> cbvFormat) {
    return cbvFormat.isPresent() ? cbvFormat : Optional.empty();
  }

  public static Set<String> getEventAccessRoles(Set<String> userRoles) {
    return userRoles.stream().filter(role -> (role.contains(Constants.EVENT_ACCESS) || role.equalsIgnoreCase(Constants.QUERY_ROLE))).collect(Collectors.toSet());
  }

  protected Map<String, String> getHeadersMap(String epcisVersion, Optional<String> epcisMin, Optional<String> epcisMax, Optional<String> cbvMin, Optional<String> cbvMax, Optional<String> cbvVersion) {
    Map<String, String> headers = null;
    if (epcisMax.isPresent() && cbvMax.isEmpty()) {
      headers = Map.of(CommonConstants.GS1_EPCIS_VERSION, epcisVersion, CommonConstants.GS1_EPCIS_MIN, epcisMin.get(), CommonConstants.GS1_EPCIS_MAX, epcisMax.get(), CommonConstants.GS1_CBV_VERSION, cbvVersion.get());
    } else if (cbvMax.isPresent() && epcisMax.isEmpty()) {
      headers = Map.of(CommonConstants.GS1_EPCIS_VERSION, epcisVersion, CommonConstants.GS1_CBV_MIN, cbvMin.get(), CommonConstants.GS1_CBV_MAX, cbvMax.get(), CommonConstants.GS1_CBV_VERSION, cbvVersion.get());
    } else if (cbvMin.isPresent() && epcisMin.isPresent()) {
      headers = Map.of(CommonConstants.GS1_EPCIS_VERSION, epcisVersion, CommonConstants.GS1_EPCIS_MIN, epcisMin.get(), CommonConstants.GS1_EPCIS_MAX, epcisMax.get(), CommonConstants.GS1_CBV_MIN, cbvMin.get(), CommonConstants.GS1_CBV_MAX, cbvMax.get(), CommonConstants.GS1_CBV_VERSION, cbvVersion.get());
    } else if (cbvVersion.isEmpty()) {
      headers = Map.of(CommonConstants.GS1_EPCIS_VERSION, epcisVersion);
    } else {
      headers = Map.of(CommonConstants.GS1_EPCIS_VERSION, epcisVersion, CommonConstants.GS1_CBV_VERSION, cbvVersion.get());
    }
    return headers;
  }

  public String getNextPageLinkHeader() {
    final Optional<String> requestURL = getRequestURL();
    return requestURL.map(u -> u.indexOf('?') >= 0 ? u.substring(0, u.lastIndexOf('?')) : u).orElse(StringUtils.EMPTY);
  }

  public String createLinkHeader(final String uri, final String rel) {
    return "<" + uri + ">; rel=\"" + rel + "\"";
  }

  public Response.ResponseBuilder applyEPCISContext(final EPCISContext ctx, final Response.ResponseBuilder builder) {
    if (ctx.getEpcisVersion() != null) {
      builder.header(HeaderConstants.GS1_EPCIS_VERSION, ctx.getEpcisVersion().getVersion());
    }
    if (ctx.getEpcisVersionMin() != null) {
      builder.header(HeaderConstants.GS1_EPCIS_MIN, ctx.getEpcisVersionMin().getVersion());
    }
    if (ctx.getEpcisVersionMax() != null) {
      builder.header(HeaderConstants.GS1_EPCIS_MAX, ctx.getEpcisVersionMax().getVersion());
    }
    if (ctx.getCbvVersion() != null) {
      builder.header(HeaderConstants.GS1_CBV_VERSION, ctx.getCbvVersion().getVersion());
    }
    if (ctx.getCbvVersionMin() != null) {
      builder.header(HeaderConstants.GS1_CBV_MIN, ctx.getCbvVersionMin().getVersion());
    }
    if (ctx.getCbvVersionMax() != null) {
      builder.header(HeaderConstants.GS1_CBV_MAX, ctx.getCbvVersionMax().getVersion());
    }
    if (ctx.getFormatPreference() != null) {
      builder.header(HeaderConstants.GS1_EPC_FORMAT, ctx.getFormatPreference().getEpcFormat().name());
      if (ctx.getEpcisFormat().equals(EPCISFormat.XML)) {
        builder.header(HeaderConstants.GS1_CBV_XML_FORMAT, ctx.getFormatPreference().getCbvFormat().name());
      }
    }
    if (ctx.getGs1Extensions().get().isPresent()) {
      builder.header(HeaderConstants.GS1_EXTENSIONS, ctx.getGs1Extensions().get().get());
    }
    return builder;
  }

  public Response.ResponseBuilder linkNextPage(final PaginationSupport paginationSupport, EPCISContext ctx, final Response.ResponseBuilder builder) {
    return linkNextPage(paginationSupport, applyEPCISContext(ctx, builder));
  }

  public Response.ResponseBuilder linkNextPage(final PaginationSupport paginationSupport, final Response.ResponseBuilder builder) {
    if (StringUtils.isNotEmpty(paginationSupport.getRel()) && paginationSupport.getRel().equals(NEXT)) {
      // The next page keeps the client's perPage, as the Link example of the EPCIS OpenAPI does:
      // the token alone fell back to the default page size from the second page on.
      final String perPage = request.getParam(QueryParameterConstants.PER_PAGE);
      final String nextPage = String.format(FORMAT_NEXT_PAGE_TOKEN, paginationSupport.getNextPageToken())
          + (StringUtils.isNumeric(perPage) ? "&" + QueryParameterConstants.PER_PAGE + "=" + perPage : "");
      builder.header(LINK, createLinkHeader(getNextPageLinkHeader().concat(nextPage), NEXT));
      builder.header(GS1_NEXT_PAGE_TOKEN_EXPIRES, paginationSupport.getTokenExpiryTime().toString());
    }
    return builder;
  }

  /** The requested EPCIS version; empty if none, 406 for one this server does not support. */
  public Optional<EPCISVersion> epcisVersion() {
    return requestedEpcisVersion().flatMap(EPCISVersion::fromString);
  }

  /** The requested CBV version; empty if none, 406 for one this server does not support. */
  public Optional<CBVVersion> cbvVersion() {
    return requestedCbvVersion().flatMap(CBVVersion::fromString);
  }

  public String getSupportedGS1Extensions() {
    // an anonymous discovery learns the standard only: the registered extensions name the
    // namespaces of the repository's users
    if (securityIdentity == null || securityIdentity.isAnonymous()) {
      return gs1ExtensionsHeader(java.util.List.of());
    }
    return gs1ExtensionsHeader(
        userExtensionSchemaCache.getUserExtensionSchema().stream()
            .map(schema -> Map.entry(schema.getDefaultPrefix(), schema.getNamespace()))
            .toList());
  }

  /**
   * The GS1-Extensions header: prefix=namespace pairs, each prefix once. A namespace may be known
   * under an alias as well (the ref.openepcis.io namespaces behind the ref.openepcis.org ones share
   * their prefixes); a prefix can only stand for one namespace, so the first one named wins.
   */
  static String gs1ExtensionsHeader(final java.util.List<Map.Entry<String, String>> prefixedNamespaces) {
    final Map<String, String> byPrefix = new java.util.LinkedHashMap<>();
    for (final Map.Entry<String, String> entry : prefixedNamespaces) {
      if (entry.getKey() != null && entry.getValue() != null) {
        byPrefix.putIfAbsent(entry.getKey(), entry.getValue());
      }
    }
    return byPrefix.entrySet().stream()
        .map(e -> e.getKey() + "=" + e.getValue())
        .collect(Collectors.joining(","));
  }

  public Optional<EPCISFormat> epcisFormat() {
    return EPCISFormat.fromString(getContentType().orElse(""));
  }

  public Object getRequiredValueType(String paramName, List<String> valueList) {
    if (StringUtils.contains(paramName, "perPage") || StringUtils.contains(paramName, "nextPageToken") || StringUtils.contains(paramName, "INNER") || StringUtils.contains(paramName, "ILMD") || StringUtils.defaultString(paramName).matches("^(EXISTS|LE|EQ|LT|GT|GE)_[a-z][a-zA-Z0-9]*\\:[a-zA-Z0-9\\.\\:]+$") || StringUtils.defaultString(paramName).matches("^(EQ|EQ_INNER)_(readPoint|bizLocation)_[a-z][a-zA-Z0-9]*\\:\\w+$")) {
      return valueList;
    } else if (StringUtils.defaultString(paramName).matches("^EQ_(bizTransaction|destination|source)_.+$")) {
      // the type is the rest of the name: owning_party, a URN, a Web URI or a user-defined URI (EPCIS 2.0, 8.2.7.1)
      return valueList;
    } else if (StringUtils.defaultString(paramName).matches("^(LE|EQ|LT|GT|GE)_(value|minValue|maxValue|meanValue|quantity)_[A-Z0-9]{2,4}$") || StringUtils.defaultString(paramName).matches("^(EXISTS|LE|EQ|LT|GT|GE)_(SENSORELEMENT|SENSORMETADATA|SENSORREPORT)_[a-z][a-zA-Z0-9]*\\:\\w+$")) {
      return valueList;
    } else if (valueList.size() == 1 && valueList.toString().contains("|")) {
      return valueList.get(0);
    }
    ValueType valueType = QueryParamName.ofName(paramName).getValueType();
    return switch (valueType) {
      case LONG, STRING, DATE_TIME, FLOAT, BOOLEAN -> valueList.get(0);
      case STRING_LIST, PAIR -> valueList;
    };
  }

  public SubscriptionContext subscriptionContext() {
    return this.subscriptionContext(securityIdentity);
  }

  public SubscriptionContext subscriptionContext(SecurityIdentity securityIdentity) {
    try {
      return new DefaultSubscriptionContext(getUserId(securityIdentity), RestResourceUtil.getUserInfo(userDetailsExtractor.getUserId(securityIdentity)), RestResourceUtil.getDefault(userDetailsExtractor.getDefaultGroup(securityIdentity)));
    } catch (RuntimeException e) {
      throw new QueryParameterException(e.getMessage(), e);
    }
  }

  private static String getDefault(String defaultGroup) {
    return defaultGroup;
  }

  private static String getUserInfo(String userId) {
    return userId;
  }

  public EPCPageResult createTopLevelResourcePageResult() {
    final EPCPageResult response = new EPCPageResult();
    response.setContextInfo(List.of(CommonConstants.EPCIS_DEFAULT_NAMESPACE));
    response.setType(COLLECTION);
    return response;
  }

  public Response buildResponse(QueryResult response, QueryContext ctx, String supportGS1Extensions, String fieldName) {
    final EPCISQueryDocument queryDocument = new EPCISQueryDocument(new EPCISQueryBody(response.getQueryResults()), Optional.of(ctx.getEpcisVersion().getVersion()));
    QueryDocumentUtil.updateContextOfQueryDocument(queryDocument, ctx.getGs1Extensions().get());
    final List<String> member = extractMember(response, fieldName);
    final TopLevelResource topLevelResource = new TopLevelResource(COLLECTION, member, queryDocument.getContext());
    final Response.ResponseBuilder builder = Response.ok(topLevelResource);
    builder.header(HeaderConstants.GS1_EXTENSIONS, supportGS1Extensions);
    return linkNextPage(response, ctx, builder).build();
  }

  private List<String> extractMember(QueryResult response, String fieldName) {
    final List<? extends EPCISEvent> events = response.getQueryResults().getResultsBody().getEventList();
    if (events.isEmpty()) {
      return Collections.emptyList();
    }
    switch (fieldName) {
    case "bizStep": 
      return events.stream().map(EPCISEvent::getBizStep).filter(Objects::nonNull).toList();
    case "bizLocation": 
      return events.stream().filter(event -> event.getBizLocation() != null).map(event -> event.getBizLocation().getId().toString()).toList();
    case "readPoint": 
      return events.stream().filter(event -> event.getReadPoint() != null).map(event -> event.getReadPoint().getId().toString()).toList();
    case "disposition": 
      return events.stream().map(EPCISEvent::getDisposition).filter(Objects::nonNull).toList();
    default: 
      throw new IllegalArgumentException("Invalid field name: " + fieldName);
    }
  }

  public RestResourceUtil(ApplicationConfigService appConfigService, CaptureEventManagementService captureEventManagementService, UserExtensionSchemaCache userExtensionSchemaCache, UserDetailsExtractor userDetailsExtractor) {
    this.appConfigService = appConfigService;
    this.captureEventManagementService = captureEventManagementService;
    this.userExtensionSchemaCache = userExtensionSchemaCache;
    this.userDetailsExtractor = userDetailsExtractor;
  }
}
