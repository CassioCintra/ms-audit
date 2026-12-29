package io.github.cassio.ms_audit;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Map;
import java.util.UUID;

import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
class WorkspaceIsolationTest {

    private final UUID workspace = UUID.randomUUID();
    private final UUID otherWorkspace = UUID.randomUUID();

    @Autowired MockMvc mockMvc;
    @Autowired KafkaTemplate<Object, Object> kafkaTemplate;
    @MockitoBean JwtDecoder jwtDecoder;

    @BeforeEach
    void setUp() {
        givenToken("workspace", Map.of("workspace_id", workspace.toString(), "role", "ADMIN"));
        givenToken("other-workspace", Map.of("workspace_id", otherWorkspace.toString(), "role", "ADMIN"));
    }

    private void givenToken(String value, Map<String, Object> claims) {
        when(jwtDecoder.decode(value)).thenReturn(Jwt.withTokenValue(value).header("alg", "none")
                .subject("caller").claims(all -> all.putAll(claims)).build());
    }

    private ResultActions getAs(String token, String path) throws Exception {
        return mockMvc.perform(get(path).header("Authorization", "Bearer " + token));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "flag.events|{\"workspaceId\":\"%s\",\"flagName\":\"new-checkout\",\"enabled\":true,\"action\":\"CREATED\",\"actorId\":\"ana\"}",
            "user.invited|{\"workspaceId\":\"%s\",\"inviteeEmail\":\"bob@example.com\",\"action\":\"INVITED\",\"invitedBy\":\"ana\"}",
            "workspace.events|{\"workspaceId\":\"%s\",\"resourceId\":\"bob\",\"action\":\"MEMBER_REMOVED\",\"actorId\":\"ana\"}"
    })
    void shouldShowTheEventOnlyToItsWorkspace(String message) throws Exception {
        String[] topicAndBody = message.split("\\|");
        kafkaTemplate.send(topicAndBody[0], topicAndBody[1].formatted(workspace));

        await().untilAsserted(() -> getAs("workspace", "/events").andExpect(jsonPath("$.content", hasSize(1))));
        getAs("other-workspace", "/events").andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(0)));

        String id = JsonPath.read(getAs("workspace", "/events").andReturn().getResponse().getContentAsString(), "$.content[0].id");
        getAs("workspace", "/events/" + id).andExpect(status().isOk());
        getAs("other-workspace", "/events/" + id).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"EDITOR", "VIEWER"})
    void shouldShowInvitesOnlyToAdmins(String role) throws Exception {
        givenToken("member", Map.of("workspace_id", workspace.toString(), "role", role));
        kafkaTemplate.send("user.invited",
                "{\"workspaceId\":\"%s\",\"inviteeEmail\":\"bob@example.com\",\"action\":\"INVITED\"}".formatted(workspace));

        await().untilAsserted(() -> getAs("workspace", "/events").andExpect(jsonPath("$.content", hasSize(1))));
        String id = JsonPath.read(getAs("workspace", "/events").andReturn().getResponse().getContentAsString(), "$.content[0].id");

        getAs("member", "/events").andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.page.totalElements").value(0));
        getAs("member", "/events?source=USER_INVITED").andExpect(jsonPath("$.content", hasSize(0)));
        getAs("member", "/events/" + id).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/events", "/events/00000000-0000-0000-0000-000000000000"})
    void shouldRefuseTokensWithoutAWorkspaceAndARole(String path) throws Exception {
        givenToken("identity", Map.of("scope", "openid"));
        givenToken("application", Map.of("workspace_id", workspace.toString(), "scope", "flags:read"));
        givenToken("role-only", Map.of("role", "ADMIN"));
        givenToken("unknown-role", Map.of("workspace_id", workspace.toString(), "role", "OWNER"));
        givenToken("malformed-workspace", Map.of("workspace_id", "acme", "role", "ADMIN"));

        for (String token : new String[]{"identity", "application", "role-only", "unknown-role", "malformed-workspace"}) {
            getAs(token, path).andExpect(status().isForbidden());
        }
    }

    @Test
    void shouldRequireAToken() throws Exception {
        mockMvc.perform(get("/events")).andExpect(status().isUnauthorized());
    }
}
