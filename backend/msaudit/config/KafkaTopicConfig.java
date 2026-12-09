package com.react.backend.msaudit.config;

import org.apache.kafka.common.config.TopicConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
// crea los topics usados por los servicios
public class KafkaTopicConfig {

    // registra el topic de cambios en las reservas
    @Bean
    public NewTopic reservationsEventsTopic() {
        return topic("reservations.events");
    }

    // registra el topic de cambios en el catalogo
    @Bean
    public NewTopic catalogEventsTopic() {
        return topic("catalog.events");
    }

    // registra el topic comun de auditoria
    @Bean
    public NewTopic auditTimelineTopic() {
        return topic("audit.timeline");
    }

    // crea tres particiones con una replica en cada broker y limites de retencion
    private NewTopic topic(String name) {
        return TopicBuilder.name(name)
                .partitions(3)
                .replicas(3)
                .config(TopicConfig.CLEANUP_POLICY_CONFIG, TopicConfig.CLEANUP_POLICY_DELETE)
                .config(TopicConfig.RETENTION_MS_CONFIG, "604800000")
                .config(TopicConfig.RETENTION_BYTES_CONFIG, "1073741824")
                .build();
    }
}
