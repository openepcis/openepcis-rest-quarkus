# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), the versions follow the OpenEPCIS
platform release.

## [Unreleased]

### Fixed
- The WebSocket result channel (`websocket-subscription`, one consumer group per process) no
  longer commits offsets. Every restart used to leave an empty group behind for seven days,
  which lag monitoring reported as a consumer far behind.

### Removed
- `GET /events/aggregate`, `POST /events/validate` and `PUT /queries/{queryName}` leave the
  Community Edition; they are part of the Business edition. The aggregation itself stays in
  `openepcis-query`. `/userExtension/jsonSchema` stays: capture accepts an event with an
  extension of its own only once a JSON schema for that namespace is registered, and EPCIS 2.0
  allows such extensions. It is marked non-standard in the OpenAPI document.

### Added
- `NonStandardOperationsOASFilter`: every operation that the GS1 EPCIS 2.0 REST binding does not
  define is marked in the OpenAPI document, with "(non-standard)" in its summary, a note in its
  description and `x-openepcis-non-standard: true`. Decided by the standard's operation list, so
  an edition's own endpoints are marked without anyone remembering to.
- `ResourceExtension`: a resource that adds a method to a path another resource serves names
  that resource, and the `Allow` header of a discovery request on the path includes the method.

## [0.9.7] - 2026-12-15

EPCIS 2.0.1 conformance of the REST binding: discovery, media types, status codes, problem
bodies and notation headers.

### Added
- `GET /` is public and lists the top-level resources. `OPTIONS` on the documented resources
  answers 204 with `Allow` and the GS1 headers before sign-in. (#12, #15)
- 401 and 403 answer a problem of type `SecurityException`, also for a refused credential such
  as an invalid bearer token; `WWW-Authenticate` and the CORS headers are kept. (#12, #16)
- An overloaded or unreachable event store answers 503 with `Retry-After`; the message of the
  store is never sent to the client. (#11)
- `POST /capture` reads its body as a stream. A body that passes the capture file size limit
  while it arrives answers 413. (#9)
- CORS exposes `Allow`, `Retry-After`, `RateLimit-*`, `WWW-Authenticate` and the GS1 response
  headers. (#13)

### Changed
- `Accept: */*` or no `Accept` yields `application/json`; `application/ld+json` is offered where
  the document carries `@context`. Errors are `application/problem+json`, or
  `application/problem+xml` for clients that prefer XML. `Vary: Accept` wherever more than one
  type is offered. `GET /events/{eventID}` defaulted to XML before. (#10)
- Without `GS1-EPC-Format`, answers use GS1 Digital Links; subscriptions created without the
  header store the same default. Clients that expect URNs must send the header. (#13)
- Query values are split at `|` only (EPCIS 2.0 12.8.5). (#13)
- A CBV version other than 2.0.0 answers 406; `perPage` above the maximum and too many events
  answer 413; a request URI over the limit answers 414; an unknown value of
  `GS1-Capture-Error-Behaviour` answers 400. WebSocket subscriptions close with 4404 for an
  unknown query. (#12)

### Fixed
- A capture job is never reported as successful when an event was invalid. (#14)
- `Retry-After` on a 429 is given in whole seconds, and the body is a problem document. (#11)
- `DELETE /queries/{queryName}` and `POST /capture` with `Accept: application/json` no longer
  answer 406; `GET /eventTypes` without `Accept` no longer answers 501. (#10)
- `GET /` without credentials answered 401. (#15)

## [0.9.4]

First public release under Apache-2.0, as the REST application of the OpenEPCIS Community
Edition.

### Included
- `quarkus-service-main`: the EPCIS 2.0 REST resources, named queries, subscriptions, WebSocket
  delivery, rate limiting, EPCIS 1.2 XML on request through the version transformer.
- `quarkus-capture-topology`: the Kafka Streams capture pipeline and event persistence.
- `quarkus-rest-application`: the Community Edition application. No authentication, every
  request is an administrator; single-tenant; OpenSearch without its security plugin; local
  storage; JobRunr in memory. For trying OpenEPCIS out, not for production.
- EPCIS 1.2 XML through XSLT only; the SAX converter is not part of this edition.
- `CommunityEditionCaptureQueryTest`: capture, query and EPCIS 1.2 output end to end, without
  credentials.

### Fixed
- An unnamed event query, and `GET /events/{eventID}`, answer with `queryName`
  `SimpleEventQuery`.
- A rejected document no longer stops the capture stream: its job finishes as failed, a
  Streams thread that dies is replaced, and the processing and deserialization handlers log and
  continue.

### Not included
- Authentication of any kind, multi-tenancy, Keycloak API keys, capability tokens, Keycloak
  user management, onboarding, the files server, lot and serial master data, possession-bound
  capture. They live in the Business edition.
