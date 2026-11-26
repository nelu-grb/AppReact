package com.react.backend.msaudit.controller;

import com.react.backend.msaudit.service.KafkaAdminService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/kafka")
public class KafkaAdminController {

    private final KafkaAdminService kafkaAdminService;
    private final String adminToken;

    public KafkaAdminController(
            KafkaAdminService kafkaAdminService,
            @Value("${app.kafka.admin-token:}") String adminToken) {
        this.kafkaAdminService = kafkaAdminService;
        this.adminToken = adminToken;
    }

    @GetMapping("/topics")
    public List<Map<String, Object>> listTopics(
            @RequestHeader(name = "X-Kafka-Admin-Token", required = false) String token) {
        authorize(token);
        return kafkaAdminService.listTopics();
    }

    @PostMapping("/topics")
    public ResponseEntity<Map<String, Object>> createTopic(
            @RequestHeader(name = "X-Kafka-Admin-Token", required = false) String token,
            @RequestBody CreateTopicRequest request) {
        authorize(token);
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Topic details are required");
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(kafkaAdminService.createTopic(request.name(), request.partitions()));
    }

    @GetMapping("/topics/{name}")
    public Map<String, Object> describeTopic(
            @RequestHeader(name = "X-Kafka-Admin-Token", required = false) String token,
            @PathVariable String name) {
        authorize(token);
        return kafkaAdminService.describeTopic(name);
    }

    @PutMapping("/topics/{name}/config")
    public ResponseEntity<Void> updateTopicConfig(
            @RequestHeader(name = "X-Kafka-Admin-Token", required = false) String token,
            @PathVariable String name,
            @RequestBody UpdateTopicConfigRequest request) {
        authorize(token);
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Topic settings are required");
        }
        kafkaAdminService.updateTopicConfig(name, request.configs());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/topics/{name}/partitions")
    public ResponseEntity<Void> increaseTopicPartitions(
            @RequestHeader(name = "X-Kafka-Admin-Token", required = false) String token,
            @PathVariable String name,
            @RequestBody IncreasePartitionsRequest request) {
        authorize(token);
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Partition count is required");
        }
        kafkaAdminService.increaseTopicPartitions(name, request.partitions());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/topics/{name}")
    public ResponseEntity<Void> deleteTopic(
            @RequestHeader(name = "X-Kafka-Admin-Token", required = false) String token,
            @PathVariable String name) {
        authorize(token);
        kafkaAdminService.deleteTopic(name);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/consumer-groups")
    public List<Map<String, Object>> listConsumerGroups(
            @RequestHeader(name = "X-Kafka-Admin-Token", required = false) String token) {
        authorize(token);
        return kafkaAdminService.listConsumerGroups();
    }

    private void authorize(String token) {
        if (adminToken.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Kafka administration is disabled until KAFKA_ADMIN_TOKEN is configured");
        }
        if (token == null || !MessageDigest.isEqual(
                adminToken.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid Kafka administration token");
        }
    }

    public record CreateTopicRequest(String name, int partitions) {
    }

    public record UpdateTopicConfigRequest(Map<String, String> configs) {
    }

    public record IncreasePartitionsRequest(int partitions) {
    }
}
