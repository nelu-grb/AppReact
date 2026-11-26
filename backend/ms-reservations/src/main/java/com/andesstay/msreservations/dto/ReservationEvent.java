package com.andesstay.msreservations.dto;

// describe el cambio y los datos de la reserva el responsable y la hora
public record ReservationEvent(
        String eventType,
        Long reservationId,
        Long unitId,
        String guestId,
        String status,
        String startDate,
        String endDate,
        String createdAt,
        String updatedAt,
        String actor,
        long timestamp) {
}
