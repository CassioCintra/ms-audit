package io.github.cassio.ms_audit.application.port.out;

import io.github.cassio.ms_audit.domain.audit.AuditEvent;
import io.github.cassio.ms_audit.domain.audit.AuditSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface AuditEventRepository {

    boolean save(AuditEvent event);

    Optional<AuditEvent> findById(UUID workspaceId, UUID id);

    Page<AuditEvent> findAll(UUID workspaceId, AuditSource source, String action, String actorId,
                             String resourceId, Instant from, Instant to, boolean includeInvites, Pageable pageable);
}
