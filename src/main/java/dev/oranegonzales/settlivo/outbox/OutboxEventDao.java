package dev.oranegonzales.settlivo.outbox;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class OutboxEventDao {

    private static final int MAX_ERROR_LENGTH = 1_000;

    private final JdbcTemplate jdbcTemplate;

    public OutboxEventDao(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public List<ClaimedOutboxEvent> claimBatch(int batchSize, String workerId, Duration lease) {
        String sql = """
                WITH candidates AS (
                    SELECT id
                    FROM outbox_events
                    WHERE status = 'PENDING'
                       OR (status = 'IN_FLIGHT' AND locked_until < now())
                    ORDER BY occurred_at
                    FOR UPDATE SKIP LOCKED
                    LIMIT ?
                )
                UPDATE outbox_events AS event
                SET status = 'IN_FLIGHT',
                    locked_by = ?,
                    locked_until = now() + (? * interval '1 second'),
                    attempts = attempts + 1,
                    last_error = NULL
                FROM candidates
                WHERE event.id = candidates.id
                RETURNING event.id,
                          event.aggregate_id,
                          event.event_type,
                          event.payload::text,
                          event.attempts
                """;

        long leaseSeconds = Math.max(1L, lease.toSeconds());
        return jdbcTemplate.query(
                sql,
                (resultSet, rowNumber) -> new ClaimedOutboxEvent(
                        resultSet.getObject("id", UUID.class),
                        resultSet.getObject("aggregate_id", UUID.class),
                        resultSet.getString("event_type"),
                        resultSet.getString("payload"),
                        resultSet.getInt("attempts")),
                batchSize,
                workerId,
                leaseSeconds);
    }

    @Transactional
    public boolean markPublished(UUID eventId, String workerId) {
        int updated = jdbcTemplate.update(
                """
                UPDATE outbox_events
                SET status = 'PUBLISHED',
                    published_at = now(),
                    locked_by = NULL,
                    locked_until = NULL,
                    last_error = NULL
                WHERE id = ?
                  AND status = 'IN_FLIGHT'
                  AND locked_by = ?
                """,
                eventId,
                workerId);
        return updated == 1;
    }

    @Transactional
    public void markFailed(UUID eventId, String workerId, String error, int maxAttempts) {
        String safeError = error == null ? "Unknown publication failure" : error;
        if (safeError.length() > MAX_ERROR_LENGTH) {
            safeError = safeError.substring(0, MAX_ERROR_LENGTH);
        }

        jdbcTemplate.update(
                """
                UPDATE outbox_events
                SET status = CASE WHEN attempts >= ? THEN 'FAILED' ELSE 'PENDING' END,
                    locked_by = NULL,
                    locked_until = NULL,
                    last_error = ?
                WHERE id = ?
                  AND status = 'IN_FLIGHT'
                  AND locked_by = ?
                """,
                maxAttempts,
                safeError,
                eventId,
                workerId);
    }
}
