package io.github.cassio.ms_audit.adapter.in.messaging.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record FlagEventDto(
        @JsonInclude(JsonInclude.Include.NON_NULL) UUID eventId,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant occurredAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) String correlator,
        UUID workspaceId,
        String flagName,
        String serviceName,
        String type,
        Integer rollout,
        Map<String, Boolean> environments,
        @JsonInclude(JsonInclude.Include.NON_NULL) String environment,
        List<String> tags,
        String owner,
        LocalDate expiresAt,
        boolean enabled,
        String action,
        String actorId,
        String actorName
) {}
