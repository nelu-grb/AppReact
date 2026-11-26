package com.andesstay.mscatalog.dto;

// describe el cambio y los datos del alojamiento el responsable y la hora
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
