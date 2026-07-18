package dev.oranegonzales.settlivo.deadletter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.oranegonzales.settlivo.messaging.OutboxService;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeadLetterService {

    private static final int MAX_REASON_LENGTH = 1_000;

    private final DeadLetterDao deadLetterDao;
    private final OutboxService outboxService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public DeadLetterService(
            DeadLetterDao deadLetterDao,
            OutboxService outboxService,
            ObjectMapper objectMapper,
            Clock clock) {
        this.deadLetterDao = deadLetterDao;
        this.outboxService = outboxService;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public UUID capture(
            String sourceTopic,
            String messageKey,
            String payload,
            String category,
            String reason) {
        UUID id = UUID.randomUUID();
        deadLetterDao.insert(
                id,
                sourceTopic,
                messageKey,
                payload,
                category,
                safeReason(reason),
                clock.instant());
        return id;
    }

    @Transactional
    public UUID captureObject(
            String sourceTopic,
            String messageKey,
            Object payload,
            String category,
            String reason) {
        return capture(sourceTopic, messageKey, write(payload), category, reason);
    }

    @Transactional
    public DeadLetterRecord replay(UUID id) {
        DeadLetterRecord record = get(id);
        if (!record.status().equals("OPEN")) {
            throw new DeadLetterAlreadyReplayedException(id);
        }
        outboxService.enqueueRaw(
                record.sourceTopic(),
                record.messageKey(),
                "DEAD_LETTER_REPLAY",
                write(record.payload()),
                Duration.ZERO);
        if (!deadLetterDao.markReplayed(id, clock.instant())) {
            throw new DeadLetterAlreadyReplayedException(id);
        }
        return get(id);
    }

    public DeadLetterRecord get(UUID id) {
        return deadLetterDao.find(id).orElseThrow(() -> new DeadLetterNotFoundException(id));
    }

    public List<DeadLetterRecord> recent(int limit) {
        return deadLetterDao.findRecent(limit);
    }

    private String safeReason(String reason) {
        String value = reason == null || reason.isBlank() ? "Unknown processing failure" : reason;
        return value.length() <= MAX_REASON_LENGTH ? value : value.substring(0, MAX_REASON_LENGTH);
    }

    private String write(Object payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize dead-letter payload", exception);
        }
    }
}
