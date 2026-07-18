package dev.oranegonzales.settlivo.messaging;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ProcessedMessageDao {

    private final JdbcTemplate jdbcTemplate;

    public ProcessedMessageDao(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean tryRecord(UUID messageId, String consumerName, Instant processedAt) {
        return jdbcTemplate.update(
                "INSERT INTO processed_messages (message_id, consumer_name, processed_at) "
                        + "VALUES (?, ?, ?) ON CONFLICT (message_id) DO NOTHING",
                messageId,
                consumerName,
                Timestamp.from(processedAt)) == 1;
    }
}
