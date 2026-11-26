package com.react.backend.msreport.listener;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.react.backend.msreport.dto.DomainEvent;
import com.react.backend.msreport.model.Report;
import com.react.backend.msreport.repository.ReportRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
public class ReportEventListener {

    private static final Logger log = LoggerFactory.getLogger(ReportEventListener.class);

    private final ReportRepository reportRepository;
    private final ObjectMapper objectMapper;

    public ReportEventListener(ReportRepository reportRepository, ObjectMapper objectMapper) {
        this.reportRepository = reportRepository;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "reservations.events", groupId = "report-group")
    public void consumeReservationEvent(String message) throws JsonProcessingException {
        saveEvent(message, "RESERVATION_EVENT", "reservationId");
    }

    @KafkaListener(topics = "catalog.events", groupId = "report-group")
    public void consumeCatalogEvent(String message) throws JsonProcessingException {
        saveEvent(message, "CATALOG_EVENT", "unitId");
    }

    private void saveEvent(String message, String reportType, String aggregateIdField)
            throws JsonProcessingException {
        DomainEvent event = objectMapper.readValue(message, DomainEvent.class);
        if (event == null) {
            throw new IllegalArgumentException("Kafka event must include eventType and " + aggregateIdField);
        }
        Long aggregateId = "reservationId".equals(aggregateIdField)
                ? event.reservationId()
                : event.unitId();
        if (event.eventType() == null || event.eventType().isBlank() || aggregateId == null) {
            throw new IllegalArgumentException(
                    "Kafka event must include eventType and " + aggregateIdField);
        }

        reportRepository.save(new Report(reportType, message, LocalDateTime.now()));
        log.info("Stored {} from Kafka event type={}", reportType, event.eventType());
    }
}