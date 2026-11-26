package com.andesstay.mscatalog.messaging;

import com.andesstay.mscatalog.dto.UnitEvent;
import com.andesstay.mscatalog.model.Unit;
import org.springframework.kafka.core.KafkaTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class KafkaPublisher {
    public static final String TOPIC_CATALOG = "catalog.events";
    public static final String TOPIC_AUDIT = "audit.timeline";
    private static final Logger logger = LoggerFactory.getLogger(KafkaPublisher.class);

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public KafkaPublisher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publishUnitEvent(String eventType, Unit unit, String actor) {
        UnitEvent event = new UnitEvent(
                eventType,
                unit.getUnitId(),
                unit.getName(),
                unit.getType().name(),
                unit.getCity(),
                unit.getAvailability(),
                actor == null ? "SYSTEM" : actor,
                System.currentTimeMillis());
        String key = String.valueOf(unit.getUnitId());

        publish(TOPIC_CATALOG, key, event);
        publish(TOPIC_AUDIT, key, event);
    }

    private void publish(String topic, String key, UnitEvent event) {
        kafkaTemplate.send(topic, key, event).whenComplete((result, error) -> {
            if (error != null) {
                logger.error("Could not publish catalog event {} to topic {}", event.eventType(), topic, error);
            }
        });
    }
}
