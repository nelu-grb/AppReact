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

    // recibe el cliente que envia los mensajes a kafka
    public KafkaPublisher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    // crea el evento y lo envia al topic del catalogo y al historial de auditoria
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

    // envia el evento y registra un error si kafka rechaza el mensaje
    private void publish(String topic, String key, UnitEvent event) {
        kafkaTemplate.send(topic, key, event).whenComplete((result, error) -> {
            if (error != null) {
                logger.error("No se pudo publicar el evento del catalogo {} en el topic {}", event.eventType(), topic, error);
            }
        });
    }
}
