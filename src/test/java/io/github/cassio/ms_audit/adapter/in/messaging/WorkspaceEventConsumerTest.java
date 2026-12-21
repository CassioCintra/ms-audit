package io.github.cassio.ms_audit.adapter.in.messaging;

import io.github.cassio.ms_audit.adapter.in.messaging.dto.WorkspaceEventDto;
import io.github.cassio.ms_audit.application.port.in.SaveAuditEventUseCase;
import io.github.cassio.ms_audit.domain.audit.AuditEvent;
import io.github.cassio.ms_audit.domain.audit.AuditSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class WorkspaceEventConsumerTest {

    @Mock
    private SaveAuditEventUseCase saveAuditEventUseCase;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private WorkspaceEventConsumer consumer;

    @Test
    void shouldSaveTheEventWithItsDetails() {
        var eventId = UUID.randomUUID();
        var workspace = UUID.randomUUID();
        var occurredAt = Instant.parse("2026-12-20T10:00:00Z");
        Map<String, Object> details = Map.of("previousRole", "VIEWER", "role", "EDITOR");

        consumer.consume(new WorkspaceEventDto(eventId, occurredAt, "my-correlator", workspace,
                "MEMBER_ROLE_CHANGED", "ana", "Ana Lima", "bob", details), null);

        var captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(saveAuditEventUseCase).save(captor.capture());
        var saved = captor.getValue();
        assertThat(saved.getId()).isEqualTo(eventId);
        assertThat(saved.getWorkspaceId()).isEqualTo(workspace);
        assertThat(saved.getSource()).isEqualTo(AuditSource.WORKSPACE_EVENT);
        assertThat(saved.getAction()).isEqualTo("MEMBER_ROLE_CHANGED");
        assertThat(saved.getActorId()).isEqualTo("ana");
        assertThat(saved.getActorName()).isEqualTo("Ana Lima");
        assertThat(saved.getResourceId()).isEqualTo("bob");
        assertThat(saved.getOccurredAt()).isEqualTo(occurredAt);
        assertThat(saved.getCorrelator()).isEqualTo("my-correlator");
        assertThat(saved.getPayload()).containsEntry("details", details);
    }
}
