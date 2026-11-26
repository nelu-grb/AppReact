package com.react.backend.msreport.dto;

// contiene los datos de reservas o alojamientos usados en los reportes
public record DomainEvent(
        String eventType,
        Long reservationId,
        Long unitId,
        String guestId,
        String status,
        String startDate,
        String endDate,
        String createdAt,
        String updatedAt,
        String name,
        String type,
        String city,
        Boolean availability,
        String actor,
        Long timestamp) {
}
