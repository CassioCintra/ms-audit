package io.github.cassio.ms_audit.application.service;

import io.github.cassio.ms_audit.application.port.in.QueryAuditEventsUseCase;
import io.github.cassio.ms_audit.application.port.in.SaveAuditEventUseCase;
import io.github.cassio.ms_audit.application.port.out.AuditEventRepository;
import io.github.cassio.ms_audit.domain.audit.AuditEvent;
import io.github.cassio.ms_audit.domain.audit.AuditSource;
import io.github.cassio.ms_audit.domain.exception.AuditEventNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditEventService implements SaveAuditEventUseCase, QueryAuditEventsUseCase {

    private final AuditEventRepository repository;

    @Override
    @Transactional
    public void save(AuditEvent event) {
        log.debug("Saving audit event [workspaceId={}, source={}, action={}, actorId={}]",
                event.getWorkspaceId(), event.getSource(), event.getAction(), event.getActorId());
        if (repository.save(event)) {
            log.info("Audit event saved [id={}, source={}, action={}]", event.getId(), event.getSource(), event.getAction());
        } else {
            log.info("Audit event already saved [id={}, source={}, action={}]", event.getId(), event.getSource(), event.getAction());
        }
    }

    @Override
    public Page<AuditEvent> findAll(AuditQuery query, Pageable pageable) {
        log.debug("Querying audit events [workspaceId={}, source={}, action={}, actorId={}, from={}, to={}]",
                query.workspaceId(), query.source(), query.action(), query.actorId(), query.from(), query.to());
        return repository.findAll(
                query.workspaceId(), query.source(), query.action(), query.actorId(),
                query.resourceId(), query.from(), query.to(), query.includeInvites(), pageable);
    }

    @Override
    public AuditEvent findById(UUID workspaceId, UUID id, boolean includeInvites) {
        log.debug("Finding audit event [workspaceId={}, id={}]", workspaceId, id);
        return repository.findById(workspaceId, id)
                .filter(event -> includeInvites || event.getSource() != AuditSource.USER_INVITED)
                .orElseThrow(() -> AuditEventNotFoundException.notFound(id));
    }
}
