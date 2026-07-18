package dev.oranegonzales.settlivo;

import static org.assertj.core.api.Assertions.assertThat;

import dev.oranegonzales.settlivo.api.CreatePayoutRequest;
import dev.oranegonzales.settlivo.idempotency.PayoutRequestHasher;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PayoutRequestHasherTest {

    private final PayoutRequestHasher hasher = new PayoutRequestHasher();

    @Test
    void isDeterministicAndSensitiveToBusinessFields() {
        UUID accountId = UUID.fromString("a8b68b32-ff42-4eb6-a49c-16aa93eb0f7d");
        var first = new CreatePayoutRequest(
                accountId,
                new BigDecimal("125.50"),
                "JMD",
                "demo_mobile_wallet");
        var same = new CreatePayoutRequest(
                accountId,
                new BigDecimal("125.50"),
                "JMD",
                "demo_mobile_wallet");
        var changed = new CreatePayoutRequest(
                accountId,
                new BigDecimal("126.50"),
                "JMD",
                "demo_mobile_wallet");

        assertThat(hasher.hash(first))
                .hasSize(64)
                .isEqualTo(hasher.hash(same))
                .isNotEqualTo(hasher.hash(changed));
    }
}
