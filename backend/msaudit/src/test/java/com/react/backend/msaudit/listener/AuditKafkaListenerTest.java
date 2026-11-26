package com.react.backend.msaudit.listener;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

class AuditKafkaListenerTest {

    @Test
    void rejectsEventsWithoutAnAggregateId() {
        AuditKafkaListener listener = new AuditKafkaListener(null, new ObjectMapper());

        assertThrows(IllegalArgumentException.class, () -> listener.consume("{\"eventType\":\"UNIT_CREATED\"}"));
    }

    @Test
    void rejectsInvalidJson() {
        AuditKafkaListener listener = new AuditKafkaListener(null, new ObjectMapper());

        assertThrows(JsonProcessingException.class, () -> listener.consume("{"));
    }
}
