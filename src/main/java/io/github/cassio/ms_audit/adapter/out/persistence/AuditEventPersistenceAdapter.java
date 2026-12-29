package io.github.cassio.ms_audit.adapter.out.persistence;

import io.github.cassio.ms_audit.application.port.out.AuditEventRepository;
import io.github.cassio.ms_audit.domain.audit.AuditEvent;
import io.github.cassio.ms_audit.domain.audit.AuditSource;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class AuditEventPersistenceAdapter implements AuditEventRepository {

    private final AuditEventJpaRepository jpaRepository;
    private final JsonMapper jsonMapper;

    @Override
    public boolean save(AuditEvent event) {
        return jpaRepository.insertIfAbsent(
                event.getId(), event.getWorkspaceId(), event.getSource().name(), event.getAction(),
                event.getActorId(), event.getActorName(), event.getResourceId(), jsonMapper.writeValueAsString(event.getPayload()),
                event.getOccurredAt(), event.getCorrelator()) > 0;
    }

    @Override
    public Optional<AuditEvent> findById(UUID workspaceId, UUID id) {
        return jpaRepository.findByIdAndWorkspaceId(id, workspaceId).map(AuditEventEntity::toDomain);
    }

    @Override
    public Page<AuditEvent> findAll(UUID workspaceId, AuditSource source, String action, String actorId,
                                    String resourceId, Instant from, Instant to, boolean includeInvites, Pageable pageable) {
        return jpaRepository.findWithFilters(workspaceId, source, action, actorId, resourceId, from, to, includeInvites, pageable)
                .map(AuditEventEntity::toDomain);
    }
}
