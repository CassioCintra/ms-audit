package io.github.cassio.ms_audit.adapter.in.messaging;

import tools.jackson.databind.ObjectMapper;
import io.github.cassio.ms_audit.adapter.in.messaging.dto.WorkspaceEventDto;
import io.github.cassio.ms_audit.adapter.in.web.filter.CorrelatorFilter;
import io.github.cassio.ms_audit.application.port.in.SaveAuditEventUseCase;
import io.github.cassio.ms_audit.domain.audit.AuditEvent;
import io.github.cassio.ms_audit.domain.audit.AuditSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.listener.adapter.ConsumerRecordMetadata;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class WorkspaceEventConsumer {

    private final SaveAuditEventUseCase saveAuditEventUseCase;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "${audit.kafka.topics.workspace-events}", groupId = "${spring.kafka.consumer.group-id}")
    public void consume(WorkspaceEventDto event, ConsumerRecordMetadata origin) {
        try (var ignored = MDC.putCloseable(CorrelatorFilter.MDC_KEY, event.correlator())) {
            log.info("Received workspace event [action={}, workspaceId={}, resourceId={}, actorId={}]",
                    event.action(), event.workspaceId(), event.resourceId(), event.actorId());
            @SuppressWarnings("unchecked")
            Map<String, Object> payload = objectMapper.convertValue(event, Map.class);
            saveAuditEventUseCase.save(AuditEvent.builder()
                    .id(EventIdentity.idOf(event.eventId(), origin))
                    .workspaceId(event.workspaceId())
                    .source(AuditSource.WORKSPACE_EVENT)
                    .action(event.action())
                    .actorId(event.actorId())
                    .actorName(event.actorName())
                    .resourceId(event.resourceId())
                    .payload(payload)
                    .occurredAt(EventIdentity.momentOf(event.occurredAt(), origin))
                    .correlator(event.correlator())
                    .build());
        }
    }
}
