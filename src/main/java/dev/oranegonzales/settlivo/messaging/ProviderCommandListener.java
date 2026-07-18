package dev.oranegonzales.settlivo.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.oranegonzales.settlivo.config.MessagingProperties;
import dev.oranegonzales.settlivo.deadletter.DeadLetterService;
import dev.oranegonzales.settlivo.provider.ProviderCommandProcessor;
import dev.oranegonzales.settlivo.provider.ProviderExecution;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "settlivo.messaging",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
public class ProviderCommandListener {

    private final ObjectMapper objectMapper;
    private final ProviderCommandProcessor commandProcessor;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final MessagingProperties properties;
    private final DeadLetterService deadLetterService;

    public ProviderCommandListener(
            ObjectMapper objectMapper,
            ProviderCommandProcessor commandProcessor,
            KafkaTemplate<String, String> kafkaTemplate,
            MessagingProperties properties,
            DeadLetterService deadLetterService) {
        this.objectMapper = objectMapper;
        this.commandProcessor = commandProcessor;
        this.kafkaTemplate = kafkaTemplate;
        this.properties = properties;
        this.deadLetterService = deadLetterService;
    }

    @KafkaListener(
            topics = "${settlivo.messaging.command-topic:settlivo.saga.commands.v1}",
            groupId = "${settlivo.messaging.provider-group:settlivo-provider-simulator-v1}")
    public void onCommand(ConsumerRecord<String, String> record) {
        try {
            SagaCommand command = objectMapper.readValue(record.value(), SagaCommand.class);
            ProviderExecution execution = commandProcessor.process(command);
            String payload = objectMapper.writeValueAsString(execution.event());
            publish(record.key(), payload);
            if (execution.duplicate()) {
                publish(record.key(), payload);
            }
        } catch (Exception exception) {
            deadLetterService.capture(
                    record.topic(),
                    safeKey(record.key()),
                    record.value(),
                    "PROVIDER_COMMAND",
                    exception.getMessage());
        }
    }

    private void publish(String key, String payload) throws Exception {
        kafkaTemplate
                .send(properties.providerEventTopic(), key, payload)
                .get(properties.publishTimeout().toMillis(), TimeUnit.MILLISECONDS);
    }

    private String safeKey(String key) {
        return key == null || key.isBlank() ? "unknown" : key;
    }
}
