package dev.oranegonzales.settlivo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.oranegonzales.settlivo.domain.InvalidSagaTransitionException;
import dev.oranegonzales.settlivo.domain.PayoutSaga;
import dev.oranegonzales.settlivo.domain.SagaEventData;
import dev.oranegonzales.settlivo.domain.SagaEventType;
import dev.oranegonzales.settlivo.domain.SagaStatus;
import dev.oranegonzales.settlivo.domain.StoredSagaEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PayoutSagaTest {

    private static final Instant NOW = Instant.parse("2026-07-18T12:00:00Z");

    @Test
    void rehydratesASettledSagaFromItsEventStream() {
        UUID sagaId = UUID.randomUUID();
        List<StoredSagaEvent> events = new ArrayList<>();
        events.add(requested(sagaId));
        events.add(event(sagaId, 2, SagaEventType.FUNDS_RESERVED, providerData("sim_ref", 1, null)));
        events.add(event(sagaId, 3, SagaEventType.PAYOUT_SUBMITTED, providerData("sim_ref", 1, null)));
        events.add(event(sagaId, 4, SagaEventType.SETTLEMENT_PENDING, providerData("sim_ref", 1, null)));
        events.add(event(sagaId, 5, SagaEventType.PAYOUT_SETTLED, providerData("sim_ref", 2, null)));

        PayoutSaga saga = PayoutSaga.rehydrate(sagaId, events);

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.SETTLED);
        assertThat(saga.getVersion()).isEqualTo(5);
        assertThat(saga.getSettlementChecks()).isEqualTo(2);
        assertThat(saga.getProviderReference()).isEqualTo("sim_ref");
    }

    @Test
    void rehydratesACompensatedSagaAfterSettlementFailure() {
        UUID sagaId = UUID.randomUUID();
        List<StoredSagaEvent> events = List.of(
                requested(sagaId),
                event(sagaId, 2, SagaEventType.FUNDS_RESERVED, providerData("sim_ref", 1, null)),
                event(sagaId, 3, SagaEventType.PAYOUT_SUBMITTED, providerData("sim_ref", 1, null)),
                event(sagaId, 4, SagaEventType.SETTLEMENT_FAILED, providerData("sim_ref", 1, "failed")),
                event(sagaId, 5, SagaEventType.COMPENSATION_REQUESTED, providerData("sim_ref", 1, "failed")),
                event(sagaId, 6, SagaEventType.FUNDS_RELEASED, providerData("sim_ref", 1, null)));

        PayoutSaga saga = PayoutSaga.rehydrate(sagaId, events);

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATED);
        assertThat(saga.getFailureReason()).isEqualTo("failed");
    }

    @Test
    void rejectsAnImpossibleTransition() {
        UUID sagaId = UUID.randomUUID();
        PayoutSaga saga = PayoutSaga.rehydrate(sagaId, List.of(requested(sagaId)));

        assertThatThrownBy(() -> saga.apply(event(
                        sagaId,
                        2,
                        SagaEventType.PAYOUT_SETTLED,
                        providerData("sim_ref", 1, null))))
                .isInstanceOf(InvalidSagaTransitionException.class);
    }

    private StoredSagaEvent requested(UUID sagaId) {
        return event(
                sagaId,
                1,
                SagaEventType.PAYOUT_REQUESTED,
                SagaEventData.requested(
                        UUID.fromString("a8b68b32-ff42-4eb6-a49c-16aa93eb0f7d"),
                        new BigDecimal("125.50"),
                        "JMD",
                        "demo_mobile_wallet",
                        "sandbox-bank"));
    }

    private SagaEventData providerData(String reference, int attempt, String reason) {
        return SagaEventData.providerResult(reference, attempt, reason, UUID.randomUUID());
    }

    private StoredSagaEvent event(
            UUID sagaId,
            long sequence,
            SagaEventType type,
            SagaEventData data) {
        return new StoredSagaEvent(UUID.randomUUID(), sagaId, sequence, type, data, NOW.plusSeconds(sequence));
    }
}
