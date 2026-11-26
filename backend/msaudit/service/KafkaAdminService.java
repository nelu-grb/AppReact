package com.react.backend.msaudit.service;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.ConsumerGroupListing;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.NewPartitions;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class KafkaAdminService {

    private static final Pattern TOPIC_NAME = Pattern.compile("[a-zA-Z0-9._-]{1,249}");
    private static final Set<String> MANAGED_CONFIGS = Set.of(
            TopicConfig.CLEANUP_POLICY_CONFIG,
            TopicConfig.RETENTION_MS_CONFIG,
            TopicConfig.RETENTION_BYTES_CONFIG);

    private final AdminClient adminClient;

    public KafkaAdminService(AdminClient adminClient) {
        this.adminClient = adminClient;
    }

    public List<Map<String, Object>> listTopics() {
        Set<String> names = await(adminClient.listTopics().names());
        return describeTopics(names);
    }

    public Map<String, Object> createTopic(String name, int partitions) {
        validateTopicName(name);
        if (partitions < 1 || partitions > 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Partitions must be between 1 and 12");
        }

        NewTopic topic = new NewTopic(name, partitions, (short) 1)
                .configs(defaultTopicConfigs());
        await(adminClient.createTopics(List.of(topic)).all());
        return describeTopics(List.of(name)).get(0);
    }

    public Map<String, Object> describeTopic(String name) {
        validateTopicName(name);
        if (!await(adminClient.listTopics().names()).contains(name)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Kafka topic not found");
        }
        return describeTopics(List.of(name)).get(0);
    }

    public void updateTopicConfig(String name, Map<String, String> configs) {
        validateTopicName(name);
        if (configs == null || configs.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one topic setting is required");
        }

        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, name);
        List<AlterConfigOp> changes = configs.entrySet().stream()
                .map(entry -> {
                    validateConfig(entry.getKey(), entry.getValue());
                    return new AlterConfigOp(
                            new ConfigEntry(entry.getKey(), entry.getValue()),
                            AlterConfigOp.OpType.SET);
                })
                .toList();
        await(adminClient.incrementalAlterConfigs(Map.of(resource, changes)).all());
    }

    public void increaseTopicPartitions(String name, int partitions) {
        validateTopicName(name);
        Map<String, Object> topic = describeTopic(name);
        int currentPartitions = (int) topic.get("partitions");
        if (partitions <= currentPartitions || partitions > 12) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Partitions must be greater than the current count and no more than 12");
        }
        await(adminClient.createPartitions(Map.of(name, NewPartitions.increaseTo(partitions))).all());
    }

    public void deleteTopic(String name) {
        validateTopicName(name);
        await(adminClient.deleteTopics(List.of(name)).all());
    }

    public List<Map<String, Object>> listConsumerGroups() {
        Collection<ConsumerGroupListing> groups = await(adminClient.listConsumerGroups().all());
        return groups.stream()
                .sorted(Comparator.comparing(ConsumerGroupListing::groupId))
                .map(group -> Map.<String, Object>of(
                        "groupId", group.groupId(),
                        "simpleConsumerGroup", group.isSimpleConsumerGroup(),
                        "state", group.state().map(Enum::name).orElse("UNKNOWN")))
                .toList();
    }

    private List<Map<String, Object>> describeTopics(Collection<String> names) {
        if (names.isEmpty()) {
            return List.of();
        }

        Map<String, TopicDescription> descriptions =
                await(adminClient.describeTopics(names).allTopicNames());
        List<ConfigResource> resources = names.stream()
                .map(name -> new ConfigResource(ConfigResource.Type.TOPIC, name))
                .toList();
        Map<ConfigResource, Config> configs = await(adminClient.describeConfigs(resources).all());

        return names.stream()
                .sorted()
                .map(name -> {
                    TopicDescription description = descriptions.get(name);
                    Config config = configs.get(new ConfigResource(ConfigResource.Type.TOPIC, name));
                    Map<String, String> settings = config.entries().stream()
                            .filter(entry -> entry.value() != null)
                            .collect(Collectors.toMap(
                                    ConfigEntry::name,
                                    ConfigEntry::value,
                                    (first, ignored) -> first,
                                    TreeMap::new));
                    int replicationFactor = description.partitions().stream()
                            .mapToInt(partition -> partition.replicas().size())
                            .min()
                            .orElse(1);
                    return Map.<String, Object>of(
                            "name", name,
                            "partitions", description.partitions().size(),
                            "replicationFactor", replicationFactor,
                            "configs", settings);
                })
                .toList();
    }

    private void validateTopicName(String name) {
        if (name == null || name.startsWith("__") || !TOPIC_NAME.matcher(name).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Kafka topic name");
        }
    }

    private void validateConfig(String name, String value) {
        if (!MANAGED_CONFIGS.contains(name) || value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported or empty topic setting");
        }
        if (TopicConfig.CLEANUP_POLICY_CONFIG.equals(name)) {
            if (!Set.of("delete", "compact", "compact,delete", "delete,compact").contains(value)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid cleanup policy");
            }
            return;
        }
        try {
            long number = Long.parseLong(value);
            if (number < -1 || (TopicConfig.RETENTION_MS_CONFIG.equals(name) && number < 0)) {
                throw new NumberFormatException("value out of range");
            }
        } catch (NumberFormatException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Topic setting must be a valid number");
        }
    }

    private Map<String, String> defaultTopicConfigs() {
        return Map.of(
                TopicConfig.CLEANUP_POLICY_CONFIG, TopicConfig.CLEANUP_POLICY_DELETE,
                TopicConfig.RETENTION_MS_CONFIG, "604800000",
                TopicConfig.RETENTION_BYTES_CONFIG, "1073741824");
    }

    private <T> T await(KafkaFuture<T> future) {
        try {
            return future.get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while communicating with Kafka", exception);
        } catch (ExecutionException exception) {
            throw new IllegalStateException("Kafka administration request failed", exception.getCause());
        }
    }
}
