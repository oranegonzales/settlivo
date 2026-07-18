package dev.oranegonzales.settlivo.domain;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.oranegonzales.settlivo.api.CreatePayoutRequest;
import dev.oranegonzales.settlivo.idempotency.IdempotencyConflictException;
import dev.oranegonzales.settlivo.idempotency.IdempotencyRecordEntity;
import dev.oranegonzales.settlivo.idempotency.IdempotencyRecordRepository;
import dev.oranegonzales.settlivo.idempotency.PayoutRequestHasher;
import dev.oranegonzales.settlivo.idempotency.PostgresAdvisoryLock;
import dev.oranegonzales.settlivo.outbox.OutboxEventEntity;
import dev.oranegonzales.settlivo.outbox.OutboxEventRepository;
import dev.oranegonzales.settlivo.outbox.PayoutRequestedEvent;
import dev.oranegonzales.settlivo.persistence.PayoutEntity;
import dev.oranegonzales.settlivo.persistence.PayoutRepository;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PayoutService {

    private final PayoutRepository payoutRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final PostgresAdvisoryLock advisoryLock;
    private final PayoutRequestHasher requestHasher;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public PayoutService(
            PayoutRepository payoutRepository,
            IdempotencyRecordRepository idempotencyRecordRepository,
            OutboxEventRepository outboxEventRepository,
            PostgresAdvisoryLock advisoryLock,
            PayoutRequestHasher requestHasher,
            ObjectMapper objectMapper,
            Clock clock) {
        this.payoutRepository = payoutRepository;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.advisoryLock = advisoryLock;
        this.requestHasher = requestHasher;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public CreatePayoutResult create(CreatePayoutRequest request, String idempotencyKey) {
        CreatePayoutRequest normalizedRequest = normalize(request);
        String requestHash = requestHasher.hash(normalizedRequest);

        advisoryLock.lockIdempotencyKey(idempotencyKey);

        var existingRecord = idempotencyRecordRepository.findById(idempotencyKey);
        if (existingRecord.isPresent()) {
            IdempotencyRecordEntity record = existingRecord.get();
            if (!record.getRequestHash().equals(requestHash)) {
                throw new IdempotencyConflictException();
            }
            PayoutEntity payout = payoutRepository.findById(record.getPayoutId())
                    .orElseThrow(() -> new IllegalStateException(
                            "Idempotency record points to a missing payout"));
            return new CreatePayoutResult(payout, true);
        }

        Instant now = clock.instant();
        UUID payoutId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        PayoutEntity payout = PayoutEntity.requested(
                payoutId,
                normalizedRequest.accountId(),
                normalizedRequest.amount(),
                normalizedRequest.currency(),
                normalizedRequest.destinationToken(),
                now);
        payoutRepository.save(payout);

        PayoutRequestedEvent event = new PayoutRequestedEvent(
                eventId,
                PayoutRequestedEvent.EVENT_TYPE,
                PayoutRequestedEvent.SCHEMA_VERSION,
                now,
                "payout",
                payoutId,
                new PayoutRequestedEvent.PayoutRequestedData(
                        payoutId,
                        normalizedRequest.accountId(),
                        normalizedRequest.amount(),
                        normalizedRequest.currency(),
                        normalizedRequest.destinationToken()));

        outboxEventRepository.save(OutboxEventEntity.pending(
                eventId,
                "payout",
                payoutId,
                PayoutRequestedEvent.EVENT_TYPE,
                PayoutRequestedEvent.SCHEMA_VERSION,
                toJson(event),
                now));

        idempotencyRecordRepository.save(new IdempotencyRecordEntity(
                idempotencyKey,
                requestHash,
                payoutId,
                now));

        return new CreatePayoutResult(payout, false);
    }

    @Transactional(readOnly = true)
    public PayoutEntity get(UUID payoutId) {
        return payoutRepository.findById(payoutId)
                .orElseThrow(() -> new PayoutNotFoundException(payoutId));
    }

    private CreatePayoutRequest normalize(CreatePayoutRequest request) {
        return new CreatePayoutRequest(
                request.accountId(),
                request.amount().setScale(2, RoundingMode.UNNECESSARY),
                request.currency(),
                request.destinationToken());
    }

    private JsonNode toJson(PayoutRequestedEvent event) {
        return objectMapper.valueToTree(event);
    }
}
