package io.github.cassio.ms_audit.adapter.in.web;

import io.github.cassio.ms_audit.adapter.in.web.config.WorkspaceClaim;
import io.github.cassio.ms_audit.adapter.in.web.response.AuditEventResponse;
import io.github.cassio.ms_audit.application.port.in.QueryAuditEventsUseCase;
import io.github.cassio.ms_audit.application.port.in.QueryAuditEventsUseCase.AuditQuery;
import io.github.cassio.ms_audit.domain.audit.AuditSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/events")
public class AuditEventController {

    private final QueryAuditEventsUseCase queryAuditEventsUseCase;

    public AuditEventController(QueryAuditEventsUseCase queryAuditEventsUseCase) {
        this.queryAuditEventsUseCase = queryAuditEventsUseCase;
    }

    @GetMapping
    public PagedModel<AuditEventResponse> listEvents(
            @AuthenticationPrincipal Jwt token,
            @RequestParam(required = false) AuditSource source,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String actorId,
            @RequestParam(required = false) String resourceId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @PageableDefault(size = 20, sort = "occurredAt") Pageable pageable) {
        UUID workspaceId = workspaceOf(token);
        log.debug("Listing events [workspaceId={}, source={}, action={}, actorId={}, page={}]",
                workspaceId, source, action, actorId, pageable.getPageNumber());
        return new PagedModel<>(queryAuditEventsUseCase
                .findAll(new AuditQuery(workspaceId, source, action, actorId, resourceId, from, to, isAdmin(token)), pageable)
                .map(AuditEventResponse::from));
    }

    @GetMapping("/{id}")
    public AuditEventResponse getEvent(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        UUID workspaceId = workspaceOf(token);
        log.debug("Fetching event [workspaceId={}, id={}]", workspaceId, id);
        return AuditEventResponse.from(queryAuditEventsUseCase.findById(workspaceId, id, isAdmin(token)));
    }

    private static UUID workspaceOf(Jwt token) {
        return WorkspaceClaim.of(token).orElseThrow();
    }

    private static boolean isAdmin(Jwt token) {
        return "ADMIN".equals(token.getClaimAsString("role"));
    }
}
