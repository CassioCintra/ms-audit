package io.github.cassio.ms_audit.adapter.in.web;

import io.github.cassio.ms_audit.adapter.in.web.config.SecurityConfig;
import io.github.cassio.ms_audit.adapter.in.web.filter.CorrelatorFilter;
import io.github.cassio.ms_audit.application.port.in.QueryAuditEventsUseCase;
import io.github.cassio.ms_audit.application.port.in.QueryAuditEventsUseCase.AuditQuery;
import io.github.cassio.ms_audit.domain.audit.AuditEvent;
import io.github.cassio.ms_audit.domain.audit.AuditSource;
import io.github.cassio.ms_audit.domain.exception.AuditEventNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuditEventController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, CorrelatorFilter.class})
class AuditEventControllerTest {

    private static final UUID WORKSPACE = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private QueryAuditEventsUseCase useCase;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void setUp() {
        when(jwtDecoder.decode("token")).thenReturn(tokenOf("VIEWER"));
    }

    private static Jwt tokenOf(String role) {
        return Jwt.withTokenValue("token").header("alg", "none")
                .subject("ana").claim("workspace_id", WORKSPACE.toString()).claim("role", role).build();
    }

    private AuditEvent event(UUID id, AuditSource source, String action, String actorId, String resourceId) {
        return AuditEvent.builder()
                .id(id)
                .source(source)
                .action(action)
                .actorId(actorId)
                .resourceId(resourceId)
                .payload(Map.of("key", "value"))
                .occurredAt(Instant.parse("2026-01-01T10:00:00Z"))
                .build();
    }

    // ── GET /events ───────────────────────────────────────────────────────────

    @Test
    void shouldListEventsAndReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        when(useCase.findAll(any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(event(id, AuditSource.FLAG_EVENT, "CREATED", "user-1", "my-flag"))));

        mockMvc.perform(get("/events").header("Authorization", "Bearer token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].source").value("FLAG_EVENT"))
                .andExpect(jsonPath("$.content[0].action").value("CREATED"))
                .andExpect(jsonPath("$.content[0].actorId").value("user-1"))
                .andExpect(jsonPath("$.content[0].resourceId").value("my-flag"))
                .andExpect(header().exists(CorrelatorFilter.HEADER));
    }

    @Test
    void shouldReturnThePaginationInAStableFormat() throws Exception {
        var events = List.of(event(UUID.randomUUID(), AuditSource.FLAG_EVENT, "CREATED", "user-1", "my-flag"));
        when(useCase.findAll(any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(events, PageRequest.of(1, 2), 3));

        mockMvc.perform(get("/events").header("Authorization", "Bearer token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.number").value(1))
                .andExpect(jsonPath("$.page.size").value(2))
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andExpect(jsonPath("$.page.totalPages").value(2))
                .andExpect(jsonPath("$.pageable").doesNotExist());
    }

    @Test
    void shouldReturnEmptyPageWhenNoEventsMatch() throws Exception {
        when(useCase.findAll(any(), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        mockMvc.perform(get("/events").param("action", "DELETED").header("Authorization", "Bearer token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @ParameterizedTest
    @CsvSource({"ADMIN, true", "EDITOR, false", "VIEWER, false"})
    void shouldIncludeInvitesOnlyForAdmins(String role, boolean included) throws Exception {
        var id = UUID.randomUUID();
        when(jwtDecoder.decode("token")).thenReturn(tokenOf(role));
        when(useCase.findAll(any(), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        when(useCase.findById(WORKSPACE, id, included)).thenReturn(event(id, AuditSource.FLAG_EVENT, "CREATED", "admin", "my-flag"));

        mockMvc.perform(get("/events").header("Authorization", "Bearer token")).andExpect(status().isOk());
        mockMvc.perform(get("/events/{id}", id).header("Authorization", "Bearer token")).andExpect(status().isOk());

        verify(useCase).findAll(eq(new AuditQuery(WORKSPACE, null, null, null, null, null, null, included)), any(Pageable.class));
        verify(useCase).findById(WORKSPACE, id, included);
    }

    // ── GET /events/{id} ──────────────────────────────────────────────────────

    @Test
    void shouldReturnEventByIdAndReturn200() throws Exception {
        UUID id = UUID.randomUUID();
        when(useCase.findById(WORKSPACE, id, false)).thenReturn(event(id, AuditSource.FLAG_EVENT, "CREATED", "admin", "my-flag"));

        mockMvc.perform(get("/events/{id}", id).header("Authorization", "Bearer token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.source").value("FLAG_EVENT"))
                .andExpect(jsonPath("$.action").value("CREATED"));
    }

    @Test
    void shouldReturn404WhenEventNotFound() throws Exception {
        UUID id = UUID.randomUUID();
        when(useCase.findById(WORKSPACE, id, false)).thenThrow(AuditEventNotFoundException.notFound(id));

        mockMvc.perform(get("/events/{id}", id).header("Authorization", "Bearer token"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    // ── Correlator ────────────────────────────────────────────────────────────

    @Test
    void shouldReuseCorrelatorFromRequestHeader() throws Exception {
        when(useCase.findAll(any(), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        mockMvc.perform(get("/events").header(CorrelatorFilter.HEADER, "my-correlator").header("Authorization", "Bearer token"))
                .andExpect(status().isOk())
                .andExpect(header().string(CorrelatorFilter.HEADER, "my-correlator"));
    }

    // ── Request errors ────────────────────────────────────────────────────────

    @Test
    void shouldReturn400WhenTheIdIsNotAUuid() throws Exception {
        mockMvc.perform(get("/events/{id}", "abc").header("Authorization", "Bearer token"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void shouldReturn404ForAnUnknownPath() throws Exception {
        mockMvc.perform(get("/unknown").header("Authorization", "Bearer token"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}
