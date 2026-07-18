package dev.oranegonzales.settlivo.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.oranegonzales.settlivo.application.SagaWorkflowService;
import dev.oranegonzales.settlivo.deadletter.DeadLetterService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "settlivo.messaging",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
public class SagaProviderEventListener {

    private final ObjectMapper objectMapper;
    private final SagaWorkflowService workflowService;
    private final DeadLetterService deadLetterService;

    public SagaProviderEventListener(
            ObjectMapper objectMapper,
            SagaWorkflowService workflowService,
            DeadLetterService deadLetterService) {
        this.objectMapper = objectMapper;
        this.workflowService = workflowService;
        this.deadLetterService = deadLetterService;
    }

    @KafkaListener(
            topics = "${settlivo.messaging.provider-event-topic:settlivo.provider.events.v1}",
            groupId = "${settlivo.messaging.orchestrator-group:settlivo-saga-orchestrator-v1}")
    public void onProviderEvent(ConsumerRecord<String, String> record) {
        try {
            ProviderEvent event = objectMapper.readValue(record.value(), ProviderEvent.class);
            workflowService.handle(event);
        } catch (Exception exception) {
            deadLetterService.capture(
                    record.topic(),
                    safeKey(record.key()),
                    record.value(),
                    "SAGA_ORCHESTRATION",
                    exception.getMessage());
        }
    }

    private String safeKey(String key) {
        return key == null || key.isBlank() ? "unknown" : key;
    }
}
