package com.react.backend.msreport.listener;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

class ReportEventListenerTest {

    @Test
    void rejectsReservationEventsWithoutAReservationId() {
        ReportEventListener listener = new ReportEventListener(null, new ObjectMapper());

        assertThrows(
                IllegalArgumentException.class,
                () -> listener.consumeReservationEvent("{\"eventType\":\"RESERVATION_CREATED\"}"));
    }

    @Test
    void rejectsInvalidJson() {
        ReportEventListener listener = new ReportEventListener(null, new ObjectMapper());

        assertThrows(JsonProcessingException.class, () -> listener.consumeCatalogEvent("{"));
    }
}
