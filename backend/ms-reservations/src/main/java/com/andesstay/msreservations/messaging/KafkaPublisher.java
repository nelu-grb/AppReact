package com.andesstay.msreservations.messaging;

import com.andesstay.msreservations.dto.ReservationEvent;
import com.andesstay.msreservations.model.Reservation;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class KafkaPublisher {

    private static final Logger logger = LoggerFactory.getLogger(KafkaPublisher.class);

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public static final String TOPIC_RESERVATIONS = "reservations.events";
    public static final String TOPIC_AUDIT = "audit.timeline";

    // crea el evento y lo envia al topic de reservas y al historial de auditoria
    public void publishReservationEvent(String eventType, Reservation reservation, String actor) {
        ReservationEvent event = new ReservationEvent(
                eventType,
                reservation.getId(),
                reservation.getUnitId(),
                reservation.getGuestId(),
                reservation.getStatus().name(),
                reservation.getStartDate().toString(),
                reservation.getEndDate().toString(),
                reservation.getCreatedAt().toString(),
                reservation.getUpdatedAt().toString(),
                actor == null ? "SYSTEM" : actor,
                System.currentTimeMillis());
        String key = String.valueOf(reservation.getId());

        publish(TOPIC_RESERVATIONS, key, event);
        publish(TOPIC_AUDIT, key, event);
    }

    // envia el evento y registra un error si kafka rechaza el mensaje
    private void publish(String topic, String key, ReservationEvent event) {
        kafkaTemplate.send(topic, key, event).whenComplete((result, error) -> {
            if (error != null) {
                logger.error("No se pudo publicar el evento de reserva {} en el topic {}", event.eventType(), topic, error);
            }
        });
    }
}