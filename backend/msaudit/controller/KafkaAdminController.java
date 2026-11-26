package com.react.backend.msaudit.controller;

import com.react.backend.msaudit.service.KafkaAdminService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/kafka")
public class KafkaAdminController {

    private final KafkaAdminService kafkaAdminService;

    // recibe el servicio de kafka y 
    public KafkaAdminController(
            KafkaAdminService kafkaAdminService) {
        this.kafkaAdminService = kafkaAdminService;
    }

    // muestra los topics existentes
    @GetMapping("/topics")
    public List<Map<String, Object>> listTopics() {
        return kafkaAdminService.listTopics();
    }

    // crea un topic con la cantidad de particiones indicada
    @PostMapping("/topics")
    public ResponseEntity<Map<String, Object>> createTopic(
            @RequestBody CreateTopicRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Se requieren los datos del topic");
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(kafkaAdminService.createTopic(request.name(), request.partitions()));
    }

    // muestra los datos de un topic
    @GetMapping("/topics/{name}")
    public Map<String, Object> describeTopic(
            @PathVariable String name) {
        return kafkaAdminService.describeTopic(name);
    }

    // cambia los ajustes permitidos de un topic
    @PutMapping("/topics/{name}/config")
    public ResponseEntity<Void> updateTopicConfig(
            @PathVariable String name,
            @RequestBody UpdateTopicConfigRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Se requiere la configuración del topic");
        }
        kafkaAdminService.updateTopicConfig(name, request.configs());
        return ResponseEntity.noContent().build();
    }

    // aumenta la cantidad de particiones de un topic
    @PutMapping("/topics/{name}/partitions")
    public ResponseEntity<Void> increaseTopicPartitions(
            @PathVariable String name,
            @RequestBody IncreasePartitionsRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Se requiere la cantidad de particiones");
        }
        kafkaAdminService.increaseTopicPartitions(name, request.partitions());
        return ResponseEntity.noContent().build();
    }

    // elimina un topic existente
    @DeleteMapping("/topics/{name}")
    public ResponseEntity<Void> deleteTopic(
            @PathVariable String name) {
        kafkaAdminService.deleteTopic(name);
        return ResponseEntity.noContent().build();
    }

    // muestra los grupos de consumidores
    @GetMapping("/consumer-groups")
    public List<Map<String, Object>> listConsumerGroups() {
        return kafkaAdminService.listConsumerGroups();
    }


    // datos necesarios para crear un topic
    public record CreateTopicRequest(String name, int partitions) {
    }

    // ajustes que se pueden cambiar en un topic
    public record UpdateTopicConfigRequest(Map<String, String> configs) {
    }

    // nueva cantidad de particiones solicitada
    public record IncreasePartitionsRequest(int partitions) {
    }
}
