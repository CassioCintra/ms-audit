package io.github.cassio.ms_audit.application.service;

import io.github.cassio.ms_audit.application.port.in.QueryAuditEventsUseCase.AuditQuery;
import io.github.cassio.ms_audit.application.port.out.AuditEventRepository;
import io.github.cassio.ms_audit.domain.audit.AuditEvent;
import io.github.cassio.ms_audit.domain.audit.AuditSource;
import io.github.cassio.ms_audit.domain.exception.AuditEventNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditEventServiceTest {

    private static final UUID WORKSPACE = UUID.randomUUID();

    @Mock
    private AuditEventRepository repository;

    @InjectMocks
    private AuditEventService service;

    private AuditEvent event(UUID id, AuditSource source, String action, String actorId, String resourceId) {
        return AuditEvent.builder()
                .id(id)
                .source(source)
                .action(action)
                .actorId(actorId)
                .resourceId(resourceId)
                .payload(Map.of("key", "value"))
                .occurredAt(Instant.now())
                .build();
    }

    // ── save ──────────────────────────────────────────────────────────────────

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldAcceptBothNewAndRepeatedEvents(boolean isNew) {
        AuditEvent input = event(UUID.randomUUID(), AuditSource.FLAG_EVENT, "CREATED", "user-1", "my-flag");
        when(repository.save(input)).thenReturn(isNew);

        service.save(input);

        verify(repository).save(input);
    }

    // ── findAll ───────────────────────────────────────────────────────────────

    @Test
    void shouldPassAllFiltersToRepositoryAndReturnPage() {
        AuditEvent ev = event(UUID.randomUUID(), AuditSource.USER_INVITED, "INVITED", "admin", "user@test.com");
        Page<AuditEvent> page = new PageImpl<>(List.of(ev));
        when(repository.findAll(any(), any(), any(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(page);

        AuditQuery query = new AuditQuery(WORKSPACE, AuditSource.USER_INVITED, "INVITED", "admin", "user@test.com", null, null, true);
        Page<AuditEvent> result = service.findAll(query, Pageable.unpaged());

        verify(repository).findAll(WORKSPACE, AuditSource.USER_INVITED, "INVITED", "admin", "user@test.com", null, null, true, Pageable.unpaged());
        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getSource()).isEqualTo(AuditSource.USER_INVITED);
    }

    @Test
    void shouldReturnEmptyPageWhenNoEventsMatch() {
        when(repository.findAll(any(), any(), any(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(Page.empty());

        Page<AuditEvent> result = service.findAll(new AuditQuery(WORKSPACE, null, null, null, null, null, null, false), Pageable.unpaged());

        assertThat(result).isEmpty();
    }

    // ── findById ──────────────────────────────────────────────────────────────

    @Test
    void shouldReturnEventWhenFound() {
        UUID id = UUID.randomUUID();
        AuditEvent ev = event(id, AuditSource.TOKEN_REVOKED, "REVOKED", "admin", "token-abc");
        when(repository.findById(WORKSPACE, id)).thenReturn(Optional.of(ev));

        AuditEvent result = service.findById(WORKSPACE, id, true);

        assertThat(result.getId()).isEqualTo(id);
        assertThat(result.getSource()).isEqualTo(AuditSource.TOKEN_REVOKED);
    }

    @Test
    void shouldHideAnInviteWhenInvitesAreNotIncluded() {
        var id = UUID.randomUUID();
        var invite = event(id, AuditSource.USER_INVITED, "INVITED", "admin", "user@test.com");
        when(repository.findById(WORKSPACE, id)).thenReturn(Optional.of(invite));

        assertThat(service.findById(WORKSPACE, id, true)).isEqualTo(invite);
        assertThatThrownBy(() -> service.findById(WORKSPACE, id, false))
                .isInstanceOf(AuditEventNotFoundException.class);
    }

    @Test
    void shouldThrowWhenEventNotFound() {
        UUID id = UUID.randomUUID();
        when(repository.findById(WORKSPACE, id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(WORKSPACE, id, true))
                .isInstanceOf(AuditEventNotFoundException.class);
    }
}
