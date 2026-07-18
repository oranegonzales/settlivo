package dev.oranegonzales.settlivo.outbox;

import dev.oranegonzales.settlivo.config.MessagingProperties;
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
        name = "publisher-enabled",
        havingValue = "true",
        matchIfMissing = true)
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final int MAX_ATTEMPTS = 10;

    private final OutboxEventDao outboxEventDao;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final MessagingProperties properties;
    private final String workerId = UUID.randomUUID().toString();
    private final Counter publishedCounter;
    private final Counter failedCounter;

    public OutboxPublisher(
            OutboxEventDao outboxEventDao,
            KafkaTemplate<String, String> kafkaTemplate,
            MessagingProperties properties,
            MeterRegistry meterRegistry) {
        this.outboxEventDao = outboxEventDao;
        this.kafkaTemplate = kafkaTemplate;
        this.properties = properties;
        this.publishedCounter = meterRegistry.counter("settlivo.outbox.published");
        this.failedCounter = meterRegistry.counter("settlivo.outbox.publish.failures");
    }

    @Scheduled(fixedDelayString = "${settlivo.messaging.fixed-delay:1000}")
    public void publishPendingEvents() {
        var events = outboxEventDao.claimBatch(
                properties.batchSize(),
                workerId,
                properties.claimLease());

        for (ClaimedOutboxEvent event : events) {
            publish(event);
        }
    }

    private void publish(ClaimedOutboxEvent event) {
        try {
            kafkaTemplate
                    .send(properties.topic(), event.aggregateId().toString(), event.payload())
                    .get(properties.publishTimeout().toMillis(), TimeUnit.MILLISECONDS);

            if (outboxEventDao.markPublished(event.id(), workerId)) {
                publishedCounter.increment();
                log.info(
                        "Published outbox event eventId={} eventType={} aggregateId={} attempt={}",
                        event.id(),
                        event.eventType(),
                        event.aggregateId(),
                        event.attempts());
            }
        } catch (Exception exception) {
            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            failedCounter.increment();
            outboxEventDao.markFailed(
                    event.id(),
                    workerId,
                    exception.getMessage(),
                    MAX_ATTEMPTS);
            log.warn(
                    "Could not publish outbox event eventId={} attempt={}",
                    event.id(),
                    event.attempts(),
                    exception);
        }
    }
}
