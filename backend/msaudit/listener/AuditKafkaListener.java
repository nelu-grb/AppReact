package com.react.backend.msaudit.listener;

import com.react.backend.msaudit.dto.DomainEvent;
import com.react.backend.msaudit.service.AuditService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class AuditKafkaListener {

    private static final Logger log = LoggerFactory.getLogger(AuditKafkaListener.class);

    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    // recibe el servicio de auditoria y el lector de mensajes json
    public AuditKafkaListener(AuditService auditService, ObjectMapper objectMapper) {
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    // convierte el mensaje comprueba sus datos y guarda el evento de auditoria
    @KafkaListener(topics = "audit.timeline", groupId = "audit-group")
    public void consume(String message) throws JsonProcessingException {
        DomainEvent event = objectMapper.readValue(message, DomainEvent.class);
        if (event == null || event.eventType() == null || event.eventType().isBlank()) {
            throw new IllegalArgumentException("El evento de auditoría de Kafka debe incluir eventType y el identificador del elemento");
        }
        Long aggregateIdValue = event.reservationId() == null ? event.unitId() : event.reservationId();
        if (aggregateIdValue == null) {
            throw new IllegalArgumentException("El evento de auditoría de Kafka debe incluir eventType y el identificador del elemento");
        }

        String actor = event.actor() == null || event.actor().isBlank()
                ? "KAFKA_CONSUMER"
                : event.actor();
        String aggregateId = String.valueOf(aggregateIdValue);
        log.info("Procesando evento de auditoría tipo={} identificador={}", event.eventType(), aggregateId);
        auditService.saveEvent(event.eventType(), aggregateId, actor, message);
    }
}