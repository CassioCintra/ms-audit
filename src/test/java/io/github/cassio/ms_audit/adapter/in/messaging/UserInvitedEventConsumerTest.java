package io.github.cassio.ms_audit.adapter.in.messaging;

import tools.jackson.databind.ObjectMapper;
import io.github.cassio.ms_audit.adapter.in.messaging.dto.UserInvitedEventDto;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class UserInvitedEventConsumerTest {

    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final ConsumerRecordMetadata ORIGIN = new ConsumerRecordMetadata(
            new RecordMetadata(new TopicPartition("user.invited", 0), 42, 0, 1_766_000_000_000L, 0, 0), TimestampType.CREATE_TIME);

    @Mock
    private SaveAuditEventUseCase saveAuditEventUseCase;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private UserInvitedEventConsumer consumer;

    @Test
    void shouldSaveAuditEventWithCorrectFieldsWhenUserInvitedEventReceived() {
        Instant invitedAt = Instant.parse("2026-01-15T10:00:00Z");
        UserInvitedEventDto event = new UserInvitedEventDto(
                null, null, null, "INVITED", null, null, WORKSPACE, "new@user.com", "EDITOR", "admin@co.com", invitedAt, null, null);


        consumer.consume(event, ORIGIN);

        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(saveAuditEventUseCase).save(captor.capture());

        AuditEvent saved = captor.getValue();
        assertThat(saved.getSource()).isEqualTo(AuditSource.USER_INVITED);
        assertThat(saved.getWorkspaceId()).isEqualTo(WORKSPACE);
        assertThat(saved.getAction()).isEqualTo("INVITED");
        assertThat(saved.getActorId()).isEqualTo("admin@co.com");
        assertThat(saved.getResourceId()).isEqualTo("new@user.com");
        assertThat(saved.getOccurredAt()).isEqualTo(invitedAt);
    }

    @Test
    void shouldUseTheMomentOfTheRecordWhenInvitedAtIsNull() {
        UserInvitedEventDto event = new UserInvitedEventDto(
                null, null, null, "INVITED", null, null, WORKSPACE, "new@user.com", "VIEWER", "admin@co.com", null, null, null);


        consumer.consume(event, ORIGIN);

        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(saveAuditEventUseCase).save(captor.capture());
        assertThat(captor.getValue().getOccurredAt()).isEqualTo(Instant.ofEpochMilli(1_766_000_000_000L));
    }

    @Test
    void shouldRecordWhoRevokedTheInvite() {
        Instant revokedAt = Instant.parse("2026-12-19T10:00:00Z");
        UserInvitedEventDto event = new UserInvitedEventDto(
                null, null, null, "REVOKED", null, null, WORKSPACE, "new@user.com", "EDITOR", null, null, "other-admin", revokedAt);

        consumer.consume(event, ORIGIN);

        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(saveAuditEventUseCase).save(captor.capture());
        AuditEvent saved = captor.getValue();
        assertThat(saved.getSource()).isEqualTo(AuditSource.USER_INVITED);
        assertThat(saved.getAction()).isEqualTo("REVOKED");
        assertThat(saved.getActorId()).isEqualTo("other-admin");
        assertThat(saved.getResourceId()).isEqualTo("new@user.com");
        assertThat(saved.getOccurredAt()).isEqualTo(revokedAt);
        assertThat(saved.getPayload()).containsKey("revokedBy").doesNotContainKeys("invitedBy", "invitedAt");
    }

    @Test
    void shouldPreferTheCommonFieldsOfTheEvent() {
        UUID eventId = UUID.randomUUID();
        Instant occurredAt = Instant.parse("2026-12-20T10:00:00Z");

        consumer.consume(new UserInvitedEventDto(eventId, occurredAt, "my-correlator", "ACCEPTED", "bob", "Bob Reis", WORKSPACE,
                "bob@example.com", "EDITOR", "ana", Instant.EPOCH, null, null), ORIGIN);

        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(saveAuditEventUseCase).save(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo(eventId);
        assertThat(captor.getValue().getActorId()).isEqualTo("bob");
        assertThat(captor.getValue().getActorName()).isEqualTo("Bob Reis");
        assertThat(captor.getValue().getOccurredAt()).isEqualTo(occurredAt);
        assertThat(captor.getValue().getCorrelator()).isEqualTo("my-correlator");
    }
}
