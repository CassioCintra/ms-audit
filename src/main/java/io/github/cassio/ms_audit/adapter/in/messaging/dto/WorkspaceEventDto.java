package io.github.cassio.ms_audit.adapter.in.messaging.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record WorkspaceEventDto(
        UUID eventId,
        Instant occurredAt,
        String correlator,
        UUID workspaceId,
        String action,
        String actorId,
        String actorName,
        String resourceId,
        Map<String, Object> details
) {}
