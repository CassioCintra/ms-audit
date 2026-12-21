package io.github.cassio.ms_audit.adapter.in.messaging.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record UserInvitedEventDto(
        UUID eventId,
        Instant occurredAt,
        String correlator,
        String action,
        String actorId,
        String actorName,
        UUID workspaceId,
        String inviteeEmail,
        String role,
        String invitedBy,
        Instant invitedAt,
        String revokedBy,
        Instant revokedAt
) {
    public String performedBy() {
        if (actorId != null) return actorId;
        return revokedBy != null ? revokedBy : invitedBy;
    }

    public Instant happenedAt() {
        if (occurredAt != null) return occurredAt;
        return revokedAt != null ? revokedAt : invitedAt;
    }
}
