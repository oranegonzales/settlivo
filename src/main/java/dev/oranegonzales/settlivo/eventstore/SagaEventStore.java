package dev.oranegonzales.settlivo.eventstore;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.oranegonzales.settlivo.domain.ConcurrentSagaUpdateException;
import dev.oranegonzales.settlivo.domain.NewSagaEvent;
import dev.oranegonzales.settlivo.domain.PayoutSaga;
import dev.oranegonzales.settlivo.domain.SagaEventData;
import dev.oranegonzales.settlivo.domain.SagaEventType;
import dev.oranegonzales.settlivo.domain.SagaNotFoundException;
import dev.oranegonzales.settlivo.domain.StoredSagaEvent;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SagaEventStore {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public SagaEventStore(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public void createStream(UUID sagaId, Instant now) {
        int inserted = jdbcTemplate.update(
                "INSERT INTO saga_streams (saga_id, current_version, created_at) VALUES (?, 0, ?)",
                sagaId,
                Timestamp.from(now));
        if (inserted != 1) {
            throw new ConcurrentSagaUpdateException(sagaId, 0);
        }
    }

    public StoredSagaEvent append(
            UUID sagaId,
            long expectedVersion,
            NewSagaEvent event,
            Instant occurredAt) {
        int updated = jdbcTemplate.update(
                "UPDATE saga_streams SET current_version = current_version + 1 "
                        + "WHERE saga_id = ? AND current_version = ?",
                sagaId,
                expectedVersion);
        if (updated != 1) {
            throw new ConcurrentSagaUpdateException(sagaId, expectedVersion);
        }

        long sequenceNumber = expectedVersion + 1;
        UUID eventId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO payout_saga_events "
                        + "(event_id, saga_id, sequence_number, event_type, event_data, occurred_at) "
                        + "VALUES (?, ?, ?, ?, CAST(? AS jsonb), ?)",
                eventId,
                sagaId,
                sequenceNumber,
                event.type().name(),
                writeData(event.data()),
                Timestamp.from(occurredAt));
        return new StoredSagaEvent(
                eventId,
                sagaId,
                sequenceNumber,
                event.type(),
                event.data(),
                occurredAt);
    }

    public PayoutSaga load(UUID sagaId) {
        List<StoredSagaEvent> events = events(sagaId);
        if (events.isEmpty()) {
            throw new SagaNotFoundException(sagaId);
        }
        return PayoutSaga.rehydrate(sagaId, events);
    }

    public List<StoredSagaEvent> events(UUID sagaId) {
        return jdbcTemplate.query(
                "SELECT event_id, saga_id, sequence_number, event_type, event_data::text, occurred_at "
                        + "FROM payout_saga_events WHERE saga_id = ? ORDER BY sequence_number",
                (resultSet, rowNumber) -> new StoredSagaEvent(
                        resultSet.getObject("event_id", UUID.class),
                        resultSet.getObject("saga_id", UUID.class),
                        resultSet.getLong("sequence_number"),
                        SagaEventType.valueOf(resultSet.getString("event_type")),
                        readData(resultSet.getString("event_data")),
                        resultSet.getTimestamp("occurred_at").toInstant()),
                sagaId);
    }

    private String writeData(SagaEventData data) {
        try {
            return objectMapper.writeValueAsString(data);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize saga event data", exception);
        }
    }

    private SagaEventData readData(String json) {
        try {
            return objectMapper.readValue(json, SagaEventData.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not deserialize saga event data", exception);
        }
    }
}
