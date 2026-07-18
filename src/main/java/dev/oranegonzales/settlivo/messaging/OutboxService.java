package dev.oranegonzales.settlivo.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class OutboxService {

    private final MessageOutboxDao messageOutboxDao;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public OutboxService(MessageOutboxDao messageOutboxDao, ObjectMapper objectMapper, Clock clock) {
        this.messageOutboxDao = messageOutboxDao;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public void enqueue(String topic, String messageKey, String messageType, Object payload) {
        enqueue(topic, messageKey, messageType, payload, Duration.ZERO);
    }

    public void enqueue(
            String topic,
            String messageKey,
            String messageType,
            Object payload,
            Duration delay) {
        enqueueRaw(topic, messageKey, messageType, write(payload), delay);
    }

    public void enqueueRaw(
            String topic,
            String messageKey,
            String messageType,
            String payload,
            Duration delay) {
        validateJson(payload);
        Instant now = clock.instant();
        messageOutboxDao.insert(
                UUID.randomUUID(),
                topic,
                messageKey,
                messageType,
                payload,
                now.plus(delay),
                now);
    }

    private String write(Object payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize outbox payload", exception);
        }
    }

    private void validateJson(String payload) {
        try {
            objectMapper.readTree(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Outbox payload must be valid JSON", exception);
        }
    }
}
