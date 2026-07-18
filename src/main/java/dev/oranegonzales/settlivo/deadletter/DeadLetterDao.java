package dev.oranegonzales.settlivo.deadletter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class DeadLetterDao {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final RowMapper<DeadLetterRecord> rowMapper = (resultSet, rowNumber) -> new DeadLetterRecord(
            resultSet.getObject("id", UUID.class),
            resultSet.getString("source_topic"),
            resultSet.getString("message_key"),
            parse(resultSet.getString("payload")),
            resultSet.getString("category"),
            resultSet.getString("reason"),
            resultSet.getString("status"),
            resultSet.getInt("replay_count"),
            resultSet.getTimestamp("created_at").toInstant(),
            resultSet.getTimestamp("replayed_at") == null
                    ? null
                    : resultSet.getTimestamp("replayed_at").toInstant());

    public DeadLetterDao(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public void insert(
            UUID id,
            String sourceTopic,
            String messageKey,
            String payload,
            String category,
            String reason,
            Instant createdAt) {
        jdbcTemplate.update(
                "INSERT INTO dead_letters "
                        + "(id, source_topic, message_key, payload, category, reason, created_at) "
                        + "VALUES (?, ?, ?, CAST(? AS jsonb), ?, ?, ?)",
                id,
                sourceTopic,
                messageKey,
                payload,
                category,
                reason,
                Timestamp.from(createdAt));
    }

    public Optional<DeadLetterRecord> find(UUID id) {
        return jdbcTemplate.query(
                        "SELECT id, source_topic, message_key, payload::text, category, reason, "
                                + "status, replay_count, created_at, replayed_at "
                                + "FROM dead_letters WHERE id = ?",
                        rowMapper,
                        id)
                .stream()
                .findFirst();
    }

    public List<DeadLetterRecord> findRecent(int limit) {
        return jdbcTemplate.query(
                "SELECT id, source_topic, message_key, payload::text, category, reason, "
                        + "status, replay_count, created_at, replayed_at "
                        + "FROM dead_letters ORDER BY created_at DESC LIMIT ?",
                rowMapper,
                limit);
    }

    public boolean markReplayed(UUID id, Instant replayedAt) {
        return jdbcTemplate.update(
                "UPDATE dead_letters SET status = 'REPLAYED', replay_count = replay_count + 1, replayed_at = ? "
                        + "WHERE id = ? AND status = 'OPEN'",
                Timestamp.from(replayedAt),
                id) == 1;
    }

    private JsonNode parse(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not deserialize dead-letter payload", exception);
        }
    }
}
