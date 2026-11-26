package com.react.backend.msaudit.listener;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

// comprueba que se rechacen eventos incompletos o invalidos
class AuditKafkaListenerTest {

    // rechaza un evento que no indica su elemento principal
    @Test
    void rejectsEventsWithoutAnAggregateId() {
        AuditKafkaListener listener = new AuditKafkaListener(null, new ObjectMapper());

        assertThrows(IllegalArgumentException.class, () -> listener.consume("{\"eventType\":\"UNIT_CREATED\"}"));
    }

    // rechaza un mensaje que no contiene json valido
    @Test
    void rejectsInvalidJson() {
        AuditKafkaListener listener = new AuditKafkaListener(null, new ObjectMapper());

        assertThrows(JsonProcessingException.class, () -> listener.consume("{"));
    }
}
