package dev.oranegonzales.settlivo.provider;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class ChaosProfileDao {

    private static final RowMapper<ChaosProfile> ROW_MAPPER = (resultSet, rowNumber) -> new ChaosProfile(
            resultSet.getString("provider"),
            ProviderMode.valueOf(resultSet.getString("mode")),
            resultSet.getInt("delay_ms"),
            resultSet.getInt("settlement_pending_checks"),
            resultSet.getTimestamp("updated_at").toInstant());

    private final JdbcTemplate jdbcTemplate;

    public ChaosProfileDao(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<ChaosProfile> find(String provider) {
        return jdbcTemplate.query(
                        "SELECT provider, mode, delay_ms, settlement_pending_checks, updated_at "
                                + "FROM provider_chaos_profiles WHERE provider = ?",
                        ROW_MAPPER,
                        provider)
                .stream()
                .findFirst();
    }

    public List<ChaosProfile> findAll() {
        return jdbcTemplate.query(
                "SELECT provider, mode, delay_ms, settlement_pending_checks, updated_at "
                        + "FROM provider_chaos_profiles ORDER BY provider",
                ROW_MAPPER);
    }

    public void upsert(ChaosProfile profile) {
        jdbcTemplate.update(
                """
                INSERT INTO provider_chaos_profiles (
                    provider, mode, delay_ms, settlement_pending_checks, updated_at
                ) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (provider) DO UPDATE SET
                    mode = EXCLUDED.mode,
                    delay_ms = EXCLUDED.delay_ms,
                    settlement_pending_checks = EXCLUDED.settlement_pending_checks,
                    updated_at = EXCLUDED.updated_at
                """,
                profile.provider(),
                profile.mode().name(),
                profile.delayMs(),
                profile.settlementPendingChecks(),
                Timestamp.from(profile.updatedAt()));
    }

    public void delete(String provider) {
        jdbcTemplate.update("DELETE FROM provider_chaos_profiles WHERE provider = ?", provider);
    }
}
