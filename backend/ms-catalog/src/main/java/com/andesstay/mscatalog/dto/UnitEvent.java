package com.andesstay.mscatalog.dto;

public record UnitEvent(
        String eventType,
        Long unitId,
        String name,
        String type,
        String city,
        Boolean availability,
        String actor,
        long timestamp) {
}
