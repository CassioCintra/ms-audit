package io.github.cassio.ms_audit;

import io.github.cassio.ms_audit.application.port.out.AuditEventRepository;
import io.github.cassio.ms_audit.domain.audit.AuditEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.dao.InvalidDataAccessResourceUsageException;
import org.springframework.data.domain.Pageable;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;

@SpringBootTest(properties = {
        "audit.kafka.retry.initial-interval=50ms",
        "audit.kafka.retry.max-interval=200ms",
        "spring.datasource.hikari.connection-timeout=1000",
        "spring.datasource.hikari.validation-timeout=500",
        "spring.datasource.hikari.data-source-properties.socketTimeout=2"
})
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class EventDeliveryTest {

    private static final String TOPIC = "flag.events";
    private static final String DEAD_LETTERS = "flag.events.dlt";

    private final UUID workspace = UUID.randomUUID();

    @Autowired KafkaTemplate<Object, Object> kafkaTemplate;
    @Autowired ConsumerFactory<Object, Object> consumerFactory;
    @Autowired PostgreSQLContainer postgres;
    @MockitoSpyBean AuditEventRepository repository;

    @Test
    void shouldRecordOnceAnEventDeliveredTwice() {
        var id = UUID.randomUUID();
        send(event(id, "duplicated"));
        send(event(id, "duplicated"));
        send(event(UUID.randomUUID(), "last"));

        await().untilAsserted(() -> assertThat(recordedFlags()).contains("last"));
        assertThat(recordedFlags()).containsExactlyInAnyOrder("duplicated", "last");
    }

    @Test
    void shouldKeepTheIdentityTheMomentAndTheCorrelatorOfTheEvent() {
        var id = UUID.randomUUID();
        send(event(id, "new-checkout"));

        await().untilAsserted(() -> assertThat(recorded()).hasSize(1));
        var recorded = recorded().getFirst();
        assertThat(recorded.getId()).isEqualTo(id);
        assertThat(recorded.getOccurredAt()).isEqualTo(Instant.parse("2026-12-20T10:00:00Z"));
        assertThat(recorded.getCorrelator()).isEqualTo("my-correlator");
        assertThat(recorded.getPayload()).containsEntry("environment", "prod");
    }

    @Test
    void shouldRecordTheEventAfterTheDatabaseReturns(CapturedOutput output) {
        var docker = postgres.getDockerClient();
        docker.pauseContainerCmd(postgres.getContainerId()).exec();
        try {
            send(event(UUID.randomUUID(), "during-outage"));
            await().atMost(Duration.ofSeconds(60)).until(() -> output.getOut().contains("attempt=7"));
        } finally {
            docker.unpauseContainerCmd(postgres.getContainerId()).exec();
        }

        await().atMost(Duration.ofSeconds(30)).ignoreExceptions()
                .untilAsserted(() -> assertThat(recordedFlags()).containsExactly("during-outage"));
        assertThat(output.getOut()).doesNotContain("Event sent to the dead letter topic");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "not json %s",
            "{\"flagName\":\"without-action-%s\"}",
            "{\"flagName\":\"%s\",\"action\":\"AN_ACTION_LONGER_THAN_THE_COLUMN_ALLOWS\"}"
    })
    void shouldSendMalformedEventsToTheDeadLetterTopicAndContinue(String template) {
        var malformed = template.formatted(UUID.randomUUID());
        send(malformed);
        send(event(UUID.randomUUID(), "next"));

        await().untilAsserted(() -> assertThat(recordedFlags()).containsExactly("next"));
        assertSentToDeadLetterTopic(malformed);
    }

    @ParameterizedTest
    @MethodSource("permanentFailures")
    void shouldSendAnEventThatKeepsFailingToTheDeadLetterTopic(RuntimeException failure) {
        doThrow(failure).when(repository).save(argThat(
                event -> event != null && "broken".equals(event.getResourceId())));
        var broken = event(UUID.randomUUID(), "broken");
        send(broken);
        send(event(UUID.randomUUID(), "next"));

        await().untilAsserted(() -> assertThat(recordedFlags()).containsExactly("next"));
        assertSentToDeadLetterTopic(broken);
    }

    private static Stream<RuntimeException> permanentFailures() {
        return Stream.of(new IllegalStateException("unexpected"), new InvalidDataAccessResourceUsageException("bad sql"));
    }

    private void send(String body) {
        kafkaTemplate.send(TOPIC, workspace.toString(), body);
    }

    private String event(UUID id, String flagName) {
        return """
                {"eventId":"%s","occurredAt":"2026-12-20T10:00:00Z","correlator":"my-correlator","workspaceId":"%s",\
                "flagName":"%s","environment":"prod","enabled":true,"action":"ENABLED","actorId":"ana"}"""
                .formatted(id, workspace, flagName);
    }

    private List<AuditEvent> recorded() {
        return repository.findAll(workspace, null, null, null, null, null, null, true, Pageable.unpaged()).getContent();
    }

    private List<String> recordedFlags() {
        return recorded().stream().map(AuditEvent::getResourceId).toList();
    }

    private void assertSentToDeadLetterTopic(String body) {
        try (var consumer = consumerFactory.createConsumer("dead-letters-" + UUID.randomUUID(), "")) {
            consumer.subscribe(List.of(DEAD_LETTERS));
            await().atMost(Duration.ofSeconds(20)).until(() -> StreamSupport
                    .stream(consumer.poll(Duration.ofMillis(200)).spliterator(), false)
                    .anyMatch(letter -> body.equals(letter.value())));
        }
    }
}
