package dev.oranegonzales.settlivo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.oranegonzales.settlivo.application.SagaWorkflowService;
import dev.oranegonzales.settlivo.deadletter.DeadLetterService;
import dev.oranegonzales.settlivo.messaging.ProviderEvent;
import dev.oranegonzales.settlivo.messaging.ProviderEventData;
import dev.oranegonzales.settlivo.messaging.ProviderEventType;
import dev.oranegonzales.settlivo.messaging.SagaCommandType;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class SagaApiIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    SagaWorkflowService workflowService;

    @Autowired
    DeadLetterService deadLetterService;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute(
                "TRUNCATE TABLE dead_letters, provider_chaos_profiles, processed_messages, "
                        + "message_outbox, payout_saga_views, saga_idempotency, "
                        + "payout_saga_events, saga_streams CASCADE");
    }

    @Test
    void createsAndCompletesAnEventSourcedSaga() throws Exception {
        UUID sagaId = createSaga("integration-happy-0001");

        assertThat(workflowService.handle(event(
                sagaId,
                SagaCommandType.RESERVE_FUNDS,
                ProviderEventType.FUNDS_RESERVED,
                1,
                null))).isTrue();
        assertThat(workflowService.handle(event(
                sagaId,
                SagaCommandType.SUBMIT_PAYOUT,
                ProviderEventType.PAYOUT_SUBMITTED,
                1,
                null))).isTrue();
        ProviderEvent pending = event(
                sagaId,
                SagaCommandType.CHECK_SETTLEMENT,
                ProviderEventType.SETTLEMENT_PENDING,
                1,
                null);
        assertThat(workflowService.handle(pending)).isTrue();
        assertThat(workflowService.handle(pending)).isFalse();
        assertThat(workflowService.handle(event(
                sagaId,
                SagaCommandType.CHECK_SETTLEMENT,
                ProviderEventType.PAYOUT_SETTLED,
                2,
                null))).isTrue();

        mockMvc.perform(get("/api/v1/sagas/{id}", sagaId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SETTLED"))
                .andExpect(jsonPath("$.version").value(5))
                .andExpect(jsonPath("$.events.length()").value(5));
    }

    @Test
    void compensatesAProviderSettlementFailure() throws Exception {
        UUID sagaId = createSaga("integration-compensate-01");
        workflowService.handle(event(
                sagaId,
                SagaCommandType.RESERVE_FUNDS,
                ProviderEventType.FUNDS_RESERVED,
                1,
                null));
        workflowService.handle(event(
                sagaId,
                SagaCommandType.SUBMIT_PAYOUT,
                ProviderEventType.PAYOUT_SUBMITTED,
                1,
                null));
        workflowService.handle(event(
                sagaId,
                SagaCommandType.CHECK_SETTLEMENT,
                ProviderEventType.SETTLEMENT_FAILED,
                1,
                "simulated settlement failure"));
        workflowService.handle(event(
                sagaId,
                SagaCommandType.RELEASE_FUNDS,
                ProviderEventType.FUNDS_RELEASED,
                1,
                null));

        mockMvc.perform(get("/api/v1/sagas/{id}", sagaId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPENSATED"))
                .andExpect(jsonPath("$.failureReason").value("simulated settlement failure"));
    }

    @Test
    void capturesAndReplaysFailedCompensation() throws Exception {
        UUID sagaId = createSaga("integration-manual-0001");
        workflowService.handle(event(
                sagaId,
                SagaCommandType.RESERVE_FUNDS,
                ProviderEventType.FUNDS_RESERVED,
                1,
                null));
        workflowService.handle(event(
                sagaId,
                SagaCommandType.SUBMIT_PAYOUT,
                ProviderEventType.PAYOUT_SUBMISSION_FAILED,
                1,
                "submission failed"));
        workflowService.handle(event(
                sagaId,
                SagaCommandType.RELEASE_FUNDS,
                ProviderEventType.FUNDS_RELEASE_FAILED,
                1,
                "release failed"));

        assertThat(deadLetterService.recent(10)).hasSize(1);
        var deadLetter = deadLetterService.recent(10).getFirst();
        assertThat(deadLetterService.replay(deadLetter.id()).status()).isEqualTo("REPLAYED");
        assertThat(count("message_outbox")).isGreaterThan(0);
    }

    @Test
    void identicalIdempotencyKeyReturnsTheExistingSaga() throws Exception {
        UUID first = createSaga("integration-replay-0001");

        String replayBody = mockMvc.perform(post("/api/v1/sagas")
                        .header("Idempotency-Key", "integration-replay-0001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload()))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(UUID.fromString(objectMapper.readTree(replayBody).get("id").asText())).isEqualTo(first);
        assertThat(count("saga_streams")).isEqualTo(1);
    }

    @Test
    void rejectsRealDestinationData() throws Exception {
        String unsafe = validPayload().replace("demo_mobile_wallet", "4111111111111111");

        mockMvc.perform(post("/api/v1/sagas")
                        .header("Idempotency-Key", "integration-invalid-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(unsafe))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.destinationToken").exists());
    }

    private UUID createSaga(String key) throws Exception {
        String body = mockMvc.perform(post("/api/v1/sagas")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload()))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Idempotency-Replayed", "false"))
                .andExpect(jsonPath("$.status").value("REQUESTED"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(objectMapper.readTree(body).get("id").asText());
    }

    private ProviderEvent event(
            UUID sagaId,
            SagaCommandType commandType,
            ProviderEventType eventType,
            int attempt,
            String reason) {
        UUID commandId = UUID.randomUUID();
        return new ProviderEvent(
                UUID.randomUUID(),
                commandId,
                ProviderEvent.SCHEMA_VERSION,
                Instant.now(),
                sagaId,
                "sandbox-bank",
                commandType,
                eventType,
                attempt,
                new ProviderEventData("sim_bank_reference", reason));
    }

    private long count(String table) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

    private String validPayload() {
        return """
                {
                  "accountId": "a8b68b32-ff42-4eb6-a49c-16aa93eb0f7d",
                  "amount": 125.50,
                  "currency": "JMD",
                  "destinationToken": "demo_mobile_wallet",
                  "provider": "sandbox-bank"
                }
                """;
    }
}
