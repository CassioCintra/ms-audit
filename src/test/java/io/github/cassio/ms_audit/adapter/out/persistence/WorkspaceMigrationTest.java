package io.github.cassio.ms_audit.adapter.out.persistence;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
class WorkspaceMigrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    private final DriverManagerDataSource dataSource = new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    private final JdbcTemplate jdbc = new JdbcTemplate(dataSource);

    @Test
    void shouldRecoverTheWorkspaceFromThePayloadOfOldEvents() {
        UUID workspace = UUID.randomUUID();
        migrateTo("1");
        insert("with-workspace", "{\"workspaceId\": \"%s\"}".formatted(workspace));
        insert("without-workspace", "{\"flagName\": \"new-checkout\"}");
        insert("malformed-workspace", "{\"workspaceId\": \"ws-123\"}");

        migrateTo("2");

        assertThat(workspaceOf("with-workspace")).isEqualTo(workspace);
        assertThat(workspaceOf("without-workspace")).isNull();
        assertThat(workspaceOf("malformed-workspace")).isNull();
    }

    private void migrateTo(String version) {
        Flyway.configure().dataSource(dataSource).target(version).load().migrate();
    }

    private void insert(String resourceId, String payload) {
        jdbc.update("INSERT INTO audit_events (source, action, resource_id, payload) VALUES ('USER_INVITED', 'INVITED', ?, ?::jsonb)",
                resourceId, payload);
    }

    private UUID workspaceOf(String resourceId) {
        return jdbc.queryForObject("SELECT workspace_id FROM audit_events WHERE resource_id = ?", UUID.class, resourceId);
    }
}
