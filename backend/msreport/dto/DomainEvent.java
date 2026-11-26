package com.react.backend.msreport.dto;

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
