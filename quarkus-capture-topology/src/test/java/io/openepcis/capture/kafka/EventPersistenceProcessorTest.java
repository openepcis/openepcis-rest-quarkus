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
package io.openepcis.capture.kafka;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.openepcis.capture.context.message.EPCISValidationMessage;
import io.openepcis.capture.service.EPCISEventPersistenceService;
import io.openepcis.model.dto.CaptureStatusMessage;
import io.openepcis.model.dto.InvalidEPCISEventInfo;
import io.opentelemetry.api.trace.TracerProvider;
import io.smallrye.mutiny.Uni;
import io.smallrye.reactive.messaging.kafka.Record;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.eclipse.microprofile.reactive.messaging.Emitter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * A persistence failure must leave an error on the INVALID status it emits. Before, a failure
 * thrown outside the persistence service's own bookkeeping (JSON-LD expansion, mapping, an
 * OpenSearch timeout) emitted INVALID with an empty error list, and the job reported success.
 */
class EventPersistenceProcessorTest {

  private static final String DOCUMENT =
      """
      {"@context":["https://ref.gs1.org/standards/epcis/epcis-context.jsonld"],
       "type":"EPCISDocument","schemaVersion":"2.0","creationDate":"2026-12-14T00:00:00Z",
       "epcisBody":{"eventList":[{"type":"ObjectEvent","eventTime":"2026-12-14T00:00:00Z",
       "eventTimeZoneOffset":"+00:00","action":"OBSERVE","epcList":[]}]}}
      """;

  private EventPersistenceProcessor processor;
  private EPCISEventPersistenceService persistence;
  private Emitter<Record<String, CaptureStatusMessage>> emitter;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void setUp() {
    persistence = mock(EPCISEventPersistenceService.class);
    emitter = mock(Emitter.class);
    processor = new EventPersistenceProcessor();
    processor.objectMapper = new ObjectMapper();
    processor.tracer = TracerProvider.noop().get("test");
    processor.epcisEventPersistenceService = persistence;
    processor.captureStatusMessageEmitter = emitter;
  }

  private static EPCISValidationMessage message(final int eventIndex) {
    final EPCISValidationMessage message = new EPCISValidationMessage();
    message.setCaptureID("cap-1");
    message.setCaptureErrorBehaviour("rollback");
    message.setObjectNodeString(DOCUMENT);
    message.setEventIndex(eventIndex);
    message.setMetadata(Map.of());
    message.setErrors(new ArrayList<>());
    return message;
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  private CaptureStatusMessage emittedStatus() {
    final ArgumentCaptor<Record> captor = ArgumentCaptor.forClass(Record.class);
    verify(emitter, times(1)).send(captor.capture());
    return (CaptureStatusMessage) captor.getValue().value();
  }

  @Test
  void aFailureWithoutRejectionEmitsInvalidWithAnErrorForThatEvent() {
    when(persistence.persistEvent(
            any(), any(), any(), any(), any(), anyBoolean(), anyInt(), any(), anyBoolean(), any()))
        .thenReturn(Uni.createFrom().failure(new IllegalStateException("expansion failed")));

    final Record<String, EPCISValidationMessage> result =
        processor.persist(Record.of("cap-1", message(3)));

    final CaptureStatusMessage status = emittedStatus();
    assertEquals(CaptureStatusMessage.Type.INVALID, status.getType());
    assertEquals(1, status.getErrors().size());
    final InvalidEPCISEventInfo error = status.getErrors().get(0);
    assertEquals(500, error.getStatus());
    assertEquals(List.of(3), error.getSequenceInEPCISDoc());
    assertTrue(error.getDetail().contains("expansion failed"), error.getDetail());
    assertEquals(1, result.value().getErrors().size());
  }

  @Test
  void aRejectionRecordedByPersistenceIsReportedAsIsWithoutRetry() {
    final InvalidEPCISEventInfo rejection =
        new InvalidEPCISEventInfo("urn:test", "bad identifier", 400, "not GS1", List.of(0));
    when(persistence.persistEvent(
            any(), any(), any(), any(), any(), anyBoolean(), anyInt(), any(), anyBoolean(), any()))
        .thenAnswer(
            invocation -> {
              final List<InvalidEPCISEventInfo> infos = invocation.getArgument(4);
              infos.add(rejection);
              return Uni.createFrom().failure(new IllegalStateException("rejected"));
            });

    processor.persist(Record.of("cap-1", message(0)));

    final CaptureStatusMessage status = emittedStatus();
    assertEquals(CaptureStatusMessage.Type.INVALID, status.getType());
    assertEquals(List.of(rejection), status.getErrors());
    verify(persistence, times(1))
        .persistEvent(
            any(), any(), any(), any(), any(), anyBoolean(), anyInt(), any(), anyBoolean(), any());
  }
}
