package com.andesstay.msreservations.dto;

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
