package dev.oranegonzales.settlivo.domain;

import java.util.UUID;

public class PayoutNotFoundException extends RuntimeException {

    public PayoutNotFoundException(UUID payoutId) {
        super("Payout %s was not found".formatted(payoutId));
    }
}
