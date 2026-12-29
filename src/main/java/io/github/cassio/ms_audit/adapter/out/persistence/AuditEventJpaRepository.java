package io.github.cassio.ms_audit.adapter.out.persistence;

import io.github.cassio.ms_audit.domain.audit.AuditSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface AuditEventJpaRepository extends JpaRepository<AuditEventEntity, UUID> {

    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            INSERT INTO audit_events (id, workspace_id, source, action, actor_id, actor_name, resource_id, payload, occurred_at, correlator)
            VALUES (:id, CAST(:workspaceId AS uuid), :source, CAST(:action AS varchar), CAST(:actorId AS varchar),
                    CAST(:actorName AS varchar), CAST(:resourceId AS varchar), CAST(:payload AS jsonb), :occurredAt, CAST(:correlator AS varchar))
            ON CONFLICT (id) DO NOTHING
            """)
    int insertIfAbsent(
            @Param("id") UUID id,
            @Param("workspaceId") UUID workspaceId,
            @Param("source") String source,
            @Param("action") String action,
            @Param("actorId") String actorId,
            @Param("actorName") String actorName,
            @Param("resourceId") String resourceId,
            @Param("payload") String payload,
            @Param("occurredAt") Instant occurredAt,
            @Param("correlator") String correlator);

    Optional<AuditEventEntity> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    @Query("""
            SELECT e FROM AuditEventEntity e
            WHERE e.workspaceId = :workspaceId
              AND (:source IS NULL OR e.source = :source)
              AND (:action IS NULL OR e.action = :action)
              AND (:actorId IS NULL OR e.actorId = :actorId)
              AND (:resourceId IS NULL OR e.resourceId = :resourceId)
              AND (CAST(:from AS Instant) IS NULL OR e.occurredAt >= :from)
              AND (CAST(:to AS Instant) IS NULL OR e.occurredAt <= :to)
              AND (:includeInvites = TRUE OR e.source <> io.github.cassio.ms_audit.domain.audit.AuditSource.USER_INVITED)
            ORDER BY e.occurredAt DESC
            """)
    Page<AuditEventEntity> findWithFilters(
            @Param("workspaceId") UUID workspaceId,
            @Param("source") AuditSource source,
            @Param("action") String action,
            @Param("actorId") String actorId,
            @Param("resourceId") String resourceId,
            @Param("from") Instant from,
            @Param("to") Instant to,
            @Param("includeInvites") boolean includeInvites,
            Pageable pageable);
}
