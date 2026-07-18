package dev.oranegonzales.settlivo.idempotency;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SagaIdempotencyDao {

    private final JdbcTemplate jdbcTemplate;

    public SagaIdempotencyDao(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean tryRegister(String key, String requestHash, UUID sagaId, Instant now) {
        return jdbcTemplate.update(
                "INSERT INTO saga_idempotency (idempotency_key, request_hash, saga_id, created_at) "
                        + "VALUES (?, ?, ?, ?) ON CONFLICT (idempotency_key) DO NOTHING",
                key,
                requestHash,
                sagaId,
                Timestamp.from(now)) == 1;
    }

    public Optional<SagaIdempotencyRecord> find(String key) {
        return jdbcTemplate.query(
                        "SELECT idempotency_key, request_hash, saga_id, created_at "
                                + "FROM saga_idempotency WHERE idempotency_key = ?",
                        (resultSet, rowNumber) -> new SagaIdempotencyRecord(
                                resultSet.getString("idempotency_key"),
                                resultSet.getString("request_hash"),
                                resultSet.getObject("saga_id", UUID.class),
                                resultSet.getTimestamp("created_at").toInstant()),
                        key)
                .stream()
                .findFirst();
    }
}
