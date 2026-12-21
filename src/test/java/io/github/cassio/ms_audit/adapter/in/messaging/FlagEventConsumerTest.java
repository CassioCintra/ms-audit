package io.github.cassio.ms_audit.adapter.in.messaging;

import tools.jackson.databind.ObjectMapper;
import io.github.cassio.ms_audit.adapter.in.messaging.dto.FlagEventDto;
import io.github.cassio.ms_audit.application.port.in.SaveAuditEventUseCase;
import io.github.cassio.ms_audit.domain.audit.AuditEvent;
import io.github.cassio.ms_audit.domain.audit.AuditSource;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.record.TimestampType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.listener.adapter.ConsumerRecordMetadata;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class FlagEventConsumerTest {

    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final ConsumerRecordMetadata ORIGIN = new ConsumerRecordMetadata(
            new RecordMetadata(new TopicPartition("flag.events", 0), 42, 0, 1_766_000_000_000L, 0, 0), TimestampType.CREATE_TIME);

    @Mock
    private SaveAuditEventUseCase saveAuditEventUseCase;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private FlagEventConsumer consumer;

    @Test
    void shouldSaveAuditEventWithCorrectFieldsWhenFlagEventReceived() {
        FlagEventDto event = new FlagEventDto(
                null, null, null, WORKSPACE, "my-flag", "billing", "BOOLEAN", null,
                Map.of("prod", true), null, List.of("tag1"), null, null,
                true, "CREATED", "user-123", "Ana Lima");


        consumer.consume(event, ORIGIN);

        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(saveAuditEventUseCase).save(captor.capture());

        AuditEvent saved = captor.getValue();
        assertThat(saved.getSource()).isEqualTo(AuditSource.FLAG_EVENT);
        assertThat(saved.getWorkspaceId()).isEqualTo(WORKSPACE);
        assertThat(saved.getAction()).isEqualTo("CREATED");
        assertThat(saved.getActorId()).isEqualTo("user-123");
        assertThat(saved.getActorName()).isEqualTo("Ana Lima");
        assertThat(saved.getResourceId()).isEqualTo("my-flag");
        assertThat(saved.getOccurredAt()).isEqualTo(Instant.ofEpochMilli(1_766_000_000_000L));
        assertThat(saved.getPayload()).doesNotContainKeys("eventId", "occurredAt", "correlator", "environment");
    }

    @Test
    void shouldSaveAuditEventForDeletedAction() {
        FlagEventDto event = new FlagEventDto(
                null, null, null, WORKSPACE, "old-flag", "orders", "BOOLEAN", null,
                Map.of(), null, List.of(), null, null,
                false, "DELETED", "admin-456", null);


        consumer.consume(event, ORIGIN);

        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(saveAuditEventUseCase).save(captor.capture());

        assertThat(captor.getValue().getAction()).isEqualTo("DELETED");
        assertThat(captor.getValue().getActorId()).isEqualTo("admin-456");
        assertThat(captor.getValue().getResourceId()).isEqualTo("old-flag");
    }

    @Test
    void shouldGiveTheSameIdToTheSameRecordWhenTheEventHasNone() {
        var event = new FlagEventDto(null, null, null, WORKSPACE, "my-flag", "billing", "BOOLEAN", null,
                Map.of(), null, List.of(), null, null, true, "CREATED", "ana", null);

        consumer.consume(event, ORIGIN);
        consumer.consume(event, ORIGIN);

        var captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(saveAuditEventUseCase, times(2)).save(captor.capture());
        assertThat(captor.getAllValues()).extracting(AuditEvent::getId).doesNotContainNull().hasSize(2)
                .containsOnly(captor.getAllValues().getFirst().getId());
    }

    @Test
    void shouldLetTheFailureReachTheErrorHandler() {
        doThrow(new IllegalStateException()).when(saveAuditEventUseCase).save(any());

        assertThatThrownBy(() -> consumer.consume(new FlagEventDto(null, null, null, WORKSPACE, "my-flag", "billing",
                "BOOLEAN", null, Map.of(), null, List.of(), null, null, true, "CREATED", "ana", null), ORIGIN))
                .isInstanceOf(IllegalStateException.class);
    }
}
