package dev.oranegonzales.settlivo.messaging;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class MessageOutboxDao {

    private static final int MAX_ERROR_LENGTH = 1_000;

    private final JdbcTemplate jdbcTemplate;

    public MessageOutboxDao(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insert(
            UUID id,
            String topic,
            String messageKey,
            String messageType,
            String payload,
            Instant availableAt,
            Instant createdAt) {
        jdbcTemplate.update(
                "INSERT INTO message_outbox "
                        + "(id, topic, message_key, message_type, payload, available_at, created_at) "
                        + "VALUES (?, ?, ?, ?, CAST(? AS jsonb), ?, ?)",
                id,
                topic,
                messageKey,
                messageType,
                payload,
                Timestamp.from(availableAt),
                Timestamp.from(createdAt));
    }

    @Transactional
    public List<ClaimedOutboxMessage> claimBatch(int batchSize, String workerId, Duration lease) {
        String sql = """
                WITH candidates AS (
                    SELECT id
                    FROM message_outbox
                    WHERE available_at <= now()
                      AND (status = 'PENDING' OR (status = 'IN_FLIGHT' AND locked_until < now()))
                    ORDER BY available_at, created_at
                    FOR UPDATE SKIP LOCKED
                    LIMIT ?
                )
                UPDATE message_outbox AS message
                SET status = 'IN_FLIGHT',
                    locked_by = ?,
                    locked_until = now() + (? * interval '1 second'),
                    attempts = attempts + 1,
                    last_error = NULL
                FROM candidates
                WHERE message.id = candidates.id
                RETURNING message.id,
                          message.topic,
                          message.message_key,
                          message.message_type,
                          message.payload::text,
                          message.attempts
                """;
        long leaseSeconds = Math.max(1L, lease.toSeconds());
        return jdbcTemplate.query(
                sql,
                (resultSet, rowNumber) -> new ClaimedOutboxMessage(
                        resultSet.getObject("id", UUID.class),
                        resultSet.getString("topic"),
                        resultSet.getString("message_key"),
                        resultSet.getString("message_type"),
                        resultSet.getString("payload"),
                        resultSet.getInt("attempts")),
                batchSize,
                workerId,
                leaseSeconds);
    }

    public boolean markPublished(UUID messageId, String workerId) {
        return jdbcTemplate.update(
                """
                UPDATE message_outbox
                SET status = 'PUBLISHED',
                    published_at = now(),
                    locked_by = NULL,
                    locked_until = NULL,
                    last_error = NULL
                WHERE id = ? AND status = 'IN_FLIGHT' AND locked_by = ?
                """,
                messageId,
                workerId) == 1;
    }

    public Optional<FailedOutboxMessage> markFailed(
            UUID messageId,
            String workerId,
            String error,
            int maxAttempts) {
        String safeError = safeError(error);
        return jdbcTemplate.query(
                        """
                        UPDATE message_outbox
                        SET status = CASE WHEN attempts >= ? THEN 'DEAD' ELSE 'PENDING' END,
                            locked_by = NULL,
                            locked_until = NULL,
                            last_error = ?
                        WHERE id = ? AND status = 'IN_FLIGHT' AND locked_by = ?
                        RETURNING topic, message_key, payload::text, status = 'DEAD' AS dead
                        """,
                        (resultSet, rowNumber) -> new FailedOutboxMessage(
                                resultSet.getString("topic"),
                                resultSet.getString("message_key"),
                                resultSet.getString("payload"),
                                resultSet.getBoolean("dead")),
                        maxAttempts,
                        safeError,
                        messageId,
                        workerId)
                .stream()
                .findFirst();
    }

    private String safeError(String error) {
        String value = error == null || error.isBlank() ? "Unknown publication failure" : error;
        return value.length() <= MAX_ERROR_LENGTH ? value : value.substring(0, MAX_ERROR_LENGTH);
    }
}
