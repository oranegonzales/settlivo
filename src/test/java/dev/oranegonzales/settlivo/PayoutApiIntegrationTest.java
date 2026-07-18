package dev.oranegonzales.settlivo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.oranegonzales.settlivo.api.CreatePayoutRequest;
import dev.oranegonzales.settlivo.domain.CreatePayoutResult;
import dev.oranegonzales.settlivo.domain.PayoutService;
import dev.oranegonzales.settlivo.outbox.OutboxEventDao;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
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
class PayoutApiIntegrationTest {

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
    PayoutService payoutService;

    @Autowired
    OutboxEventDao outboxEventDao;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("TRUNCATE TABLE outbox_events, idempotency_records, payouts");
    }

    @Test
    void createsAPayoutAndDurableOutboxEvent() throws Exception {
        mockMvc.perform(post("/api/v1/payouts")
                        .header("Idempotency-Key", "portfolio-create-0001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload("125.50")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotency-Replayed", "false"))
                .andExpect(header().exists("X-Correlation-ID"))
                .andExpect(jsonPath("$.status").value("REQUESTED"))
                .andExpect(jsonPath("$.amount").value(125.50))
                .andExpect(jsonPath("$.currency").value("JMD"))
                .andExpect(jsonPath("$.idempotencyReplayed").value(false));

        assertThat(count("payouts")).isEqualTo(1);
        assertThat(count("idempotency_records")).isEqualTo(1);
        assertThat(count("outbox_events")).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT payload ->> 'eventType' FROM outbox_events",
                String.class)).isEqualTo("payout.requested");
    }

    @Test
    void identicalRetryReturnsTheOriginalPayoutWithoutDuplicatingTheEvent() throws Exception {
        String key = "portfolio-replay-0001";
        String body = validPayload("125.50");

        String firstBody = mockMvc.perform(post("/api/v1/payouts")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String replayBody = mockMvc.perform(post("/api/v1/payouts")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andExpect(jsonPath("$.idempotencyReplayed").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode first = objectMapper.readTree(firstBody);
        JsonNode replay = objectMapper.readTree(replayBody);
        assertThat(replay.get("id").asText()).isEqualTo(first.get("id").asText());
        assertThat(count("payouts")).isEqualTo(1);
        assertThat(count("outbox_events")).isEqualTo(1);
    }

    @Test
    void reusedKeyWithDifferentPayloadIsRejected() throws Exception {
        String key = "portfolio-conflict-001";

        mockMvc.perform(post("/api/v1/payouts")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload("125.50")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/payouts")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload("126.50")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Idempotency conflict"))
                .andExpect(jsonPath("$.correlationId").exists());

        assertThat(count("payouts")).isEqualTo(1);
        assertThat(count("outbox_events")).isEqualTo(1);
    }

    @Test
    void validationRejectsRealDestinationData() throws Exception {
        String unsafePayload = """
                {
                  "accountId": "a8b68b32-ff42-4eb6-a49c-16aa93eb0f7d",
                  "amount": 125.50,
                  "currency": "JMD",
                  "destinationToken": "4111111111111111"
                }
                """;

        mockMvc.perform(post("/api/v1/payouts")
                        .header("Idempotency-Key", "portfolio-invalid-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(unsafePayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.errors.destinationToken").exists());

        assertThat(count("payouts")).isZero();
    }

    @Test
    void unknownPayoutUsesAProblemDetailResponse() throws Exception {
        mockMvc.perform(get("/api/v1/payouts/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Payout not found"))
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void concurrentIdenticalRequestsCreateExactlyOnePayout() throws Exception {
        var request = new CreatePayoutRequest(
                UUID.fromString("a8b68b32-ff42-4eb6-a49c-16aa93eb0f7d"),
                new BigDecimal("125.50"),
                "JMD",
                "demo_mobile_wallet");
        String key = "portfolio-concurrent-01";
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await();
                return payoutService.create(request, key);
            });
            var second = executor.submit(() -> {
                start.await();
                return payoutService.create(request, key);
            });
            start.countDown();

            CreatePayoutResult firstResult = first.get();
            CreatePayoutResult secondResult = second.get();

            assertThat(firstResult.payout().getId()).isEqualTo(secondResult.payout().getId());
            assertThat(firstResult.replayed() || secondResult.replayed()).isTrue();
            assertThat(count("payouts")).isEqualTo(1);
            assertThat(count("outbox_events")).isEqualTo(1);
        }
    }

    @Test
    void claimedOutboxEventCanBeMarkedPublished() {
        payoutService.create(
                new CreatePayoutRequest(
                        UUID.fromString("a8b68b32-ff42-4eb6-a49c-16aa93eb0f7d"),
                        new BigDecimal("125.50"),
                        "JMD",
                        "demo_bank_primary"),
                "portfolio-outbox-0001");

        var claimed = outboxEventDao.claimBatch(10, "test-worker", Duration.ofSeconds(30));

        assertThat(claimed).hasSize(1);
        assertThat(claimed.getFirst().eventType()).isEqualTo("payout.requested");
        assertThat(outboxEventDao.markPublished(claimed.getFirst().id(), "test-worker")).isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM outbox_events",
                String.class)).isEqualTo("PUBLISHED");
    }

    private long count(String table) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

    private String validPayload(String amount) {
        return """
                {
                  "accountId": "a8b68b32-ff42-4eb6-a49c-16aa93eb0f7d",
                  "amount": %s,
                  "currency": "JMD",
                  "destinationToken": "demo_mobile_wallet"
                }
                """.formatted(amount);
    }
}
