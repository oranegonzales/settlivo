package dev.oranegonzales.settlivo.messaging;

import dev.oranegonzales.settlivo.config.MessagingProperties;
import dev.oranegonzales.settlivo.deadletter.DeadLetterService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "settlivo.messaging",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final MessageOutboxDao messageOutboxDao;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final MessagingProperties properties;
    private final DeadLetterService deadLetterService;
    private final String workerId = UUID.randomUUID().toString();
    private final Counter publishedCounter;
    private final Counter failedCounter;

    public OutboxPublisher(
            MessageOutboxDao messageOutboxDao,
            KafkaTemplate<String, String> kafkaTemplate,
            MessagingProperties properties,
            DeadLetterService deadLetterService,
            MeterRegistry meterRegistry) {
        this.messageOutboxDao = messageOutboxDao;
        this.kafkaTemplate = kafkaTemplate;
        this.properties = properties;
        this.deadLetterService = deadLetterService;
        this.publishedCounter = meterRegistry.counter("settlivo.outbox.published");
        this.failedCounter = meterRegistry.counter("settlivo.outbox.publish.failures");
    }

    @Scheduled(fixedDelayString = "${settlivo.messaging.fixed-delay:1000}")
    public void publishPendingMessages() {
        var messages = messageOutboxDao.claimBatch(
                properties.batchSize(),
                workerId,
                properties.claimLease());
        messages.forEach(this::publish);
    }

    private void publish(ClaimedOutboxMessage message) {
        try {
            kafkaTemplate
                    .send(message.topic(), message.messageKey(), message.payload())
                    .get(properties.publishTimeout().toMillis(), TimeUnit.MILLISECONDS);
            if (messageOutboxDao.markPublished(message.id(), workerId)) {
                publishedCounter.increment();
                log.info(
                        "Published message messageId={} type={} topic={} attempt={}",
                        message.id(),
                        message.messageType(),
                        message.topic(),
                        message.attempts());
            }
        } catch (Exception exception) {
            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            failedCounter.increment();
            messageOutboxDao.markFailed(
                            message.id(),
                            workerId,
                            exception.getMessage(),
                            properties.maxPublishAttempts())
                    .filter(FailedOutboxMessage::dead)
                    .ifPresent(failed -> deadLetterService.capture(
                            failed.topic(),
                            failed.messageKey(),
                            failed.payload(),
                            "OUTBOX_PUBLISH",
                            exception.getMessage()));
            log.warn(
                    "Could not publish message messageId={} topic={} attempt={}",
                    message.id(),
                    message.topic(),
                    message.attempts(),
                    exception);
        }
    }
}
