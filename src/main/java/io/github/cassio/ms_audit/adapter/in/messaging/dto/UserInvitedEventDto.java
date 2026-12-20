package io.github.cassio.ms_audit.adapter.in.messaging.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record UserInvitedEventDto(
        String action,
        UUID workspaceId,
        String inviteeEmail,
        String role,
        String invitedBy,
        Instant invitedAt,
        String revokedBy,
        Instant revokedAt
) {
    public String performedBy() {
        return revokedBy != null ? revokedBy : invitedBy;
    }

    public Instant happenedAt() {
        return revokedAt != null ? revokedAt : invitedAt;
    }
}
