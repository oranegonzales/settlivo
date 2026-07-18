package dev.oranegonzales.settlivo.query;

import dev.oranegonzales.settlivo.domain.PayoutSaga;
import dev.oranegonzales.settlivo.domain.SagaStatus;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class SagaProjectionDao {

    private static final RowMapper<SagaView> ROW_MAPPER = (resultSet, rowNumber) -> new SagaView(
            resultSet.getObject("saga_id", UUID.class),
            SagaStatus.valueOf(resultSet.getString("status")),
            resultSet.getObject("account_id", UUID.class),
            resultSet.getBigDecimal("amount"),
            resultSet.getString("currency"),
            resultSet.getString("destination_token"),
            resultSet.getString("provider"),
            resultSet.getString("provider_reference"),
            resultSet.getLong("version"),
            resultSet.getInt("settlement_checks"),
            resultSet.getString("failure_reason"),
            resultSet.getTimestamp("created_at").toInstant(),
            resultSet.getTimestamp("updated_at").toInstant());

    private final JdbcTemplate jdbcTemplate;

    public SagaProjectionDao(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void upsert(PayoutSaga saga) {
        jdbcTemplate.update(
                """
                INSERT INTO payout_saga_views (
                    saga_id, status, account_id, amount, currency, destination_token, provider,
                    provider_reference, version, settlement_checks, failure_reason, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (saga_id) DO UPDATE SET
                    status = EXCLUDED.status,
                    provider_reference = EXCLUDED.provider_reference,
                    version = EXCLUDED.version,
                    settlement_checks = EXCLUDED.settlement_checks,
                    failure_reason = EXCLUDED.failure_reason,
                    updated_at = EXCLUDED.updated_at
                """,
                saga.getId(),
                saga.getStatus().name(),
                saga.getAccountId(),
                saga.getAmount(),
                saga.getCurrency(),
                saga.getDestinationToken(),
                saga.getProvider(),
                saga.getProviderReference(),
                saga.getVersion(),
                saga.getSettlementChecks(),
                saga.getFailureReason(),
                Timestamp.from(saga.getCreatedAt()),
                Timestamp.from(saga.getUpdatedAt()));
    }

    public Optional<SagaView> find(UUID sagaId) {
        return jdbcTemplate.query(
                        "SELECT * FROM payout_saga_views WHERE saga_id = ?",
                        ROW_MAPPER,
                        sagaId)
                .stream()
                .findFirst();
    }

    public List<SagaView> findRecent(int limit, SagaStatus status) {
        if (status == null) {
            return jdbcTemplate.query(
                    "SELECT * FROM payout_saga_views ORDER BY created_at DESC LIMIT ?",
                    ROW_MAPPER,
                    limit);
        }
        return jdbcTemplate.query(
                "SELECT * FROM payout_saga_views WHERE status = ? ORDER BY updated_at DESC LIMIT ?",
                ROW_MAPPER,
                status.name(),
                limit);
    }
}
