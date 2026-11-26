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

    public AuditKafkaListener(AuditService auditService, ObjectMapper objectMapper) {
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "audit.timeline", groupId = "audit-group")
    public void consume(String message) throws JsonProcessingException {
        DomainEvent event = objectMapper.readValue(message, DomainEvent.class);
        if (event == null || event.eventType() == null || event.eventType().isBlank()) {
            throw new IllegalArgumentException("Kafka audit event must include eventType and an aggregate ID");
        }
        Long aggregateIdValue = event.reservationId() == null ? event.unitId() : event.reservationId();
        if (aggregateIdValue == null) {
            throw new IllegalArgumentException("Kafka audit event must include eventType and an aggregate ID");
        }

        String actor = event.actor() == null || event.actor().isBlank()
                ? "KAFKA_CONSUMER"
                : event.actor();
        String aggregateId = String.valueOf(aggregateIdValue);
        log.info("Processing audit event type={} aggregateId={}", event.eventType(), aggregateId);
        auditService.saveEvent(event.eventType(), aggregateId, actor, message);
    }
}