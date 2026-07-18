package dev.oranegonzales.settlivo.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
@ConditionalOnProperty(
        prefix = "settlivo.messaging",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
public class KafkaTopicsConfig {

    @Bean
    NewTopic sagaCommandTopic(MessagingProperties properties) {
        return TopicBuilder.name(properties.commandTopic()).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic providerEventTopic(MessagingProperties properties) {
        return TopicBuilder.name(properties.providerEventTopic()).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic sagaLifecycleTopic(MessagingProperties properties) {
        return TopicBuilder.name(properties.lifecycleTopic()).partitions(3).replicas(1).build();
    }
}
