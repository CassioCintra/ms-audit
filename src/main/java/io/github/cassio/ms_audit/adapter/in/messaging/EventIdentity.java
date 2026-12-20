package io.github.cassio.ms_audit.adapter.in.messaging;

import org.springframework.kafka.listener.adapter.ConsumerRecordMetadata;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

final class EventIdentity {

    private EventIdentity() {}

    static UUID idOf(UUID eventId, ConsumerRecordMetadata record) {
        if (eventId != null) return eventId;
        var position = record.topic() + "|" + record.partition() + "|" + record.offset() + "|" + record.timestamp();
        return UUID.nameUUIDFromBytes(position.getBytes(StandardCharsets.UTF_8));
    }

    static Instant momentOf(Instant occurredAt, ConsumerRecordMetadata record) {
        return occurredAt != null ? occurredAt : Instant.ofEpochMilli(record.timestamp());
    }
}
