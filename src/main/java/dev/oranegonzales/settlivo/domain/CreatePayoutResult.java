package dev.oranegonzales.settlivo.domain;

import dev.oranegonzales.settlivo.persistence.PayoutEntity;

public record CreatePayoutResult(PayoutEntity payout, boolean replayed) {
}
