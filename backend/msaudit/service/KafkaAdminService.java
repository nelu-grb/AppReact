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
// permite consultar y cambiar topics y grupos
public class KafkaAdminService {

    private static final Pattern TOPIC_NAME = Pattern.compile("[a-zA-Z0-9._-]{1,249}");
    private static final Set<String> MANAGED_CONFIGS = Set.of(
            TopicConfig.CLEANUP_POLICY_CONFIG,
            TopicConfig.RETENTION_MS_CONFIG,
            TopicConfig.RETENTION_BYTES_CONFIG);

    private final AdminClient adminClient;

    // recibe el cliente que envia las ordenes administrativas a kafka
    public KafkaAdminService(AdminClient adminClient) {
        this.adminClient = adminClient;
    }

    // devuelve los topics y sus ajustes principales
    public List<Map<String, Object>> listTopics() {
        Set<String> names = await(adminClient.listTopics().names());
        return describeTopics(names);
    }

    // valida el nombre y crea un topic con una replica en cada broker
    public Map<String, Object> createTopic(String name, int partitions) {
        validateTopicName(name);
        if (partitions < 1 || partitions > 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Las particiones deben estar entre 1 y 12");
        }

        NewTopic topic = new NewTopic(name, partitions, (short) 3)
                .configs(defaultTopicConfigs());
        await(adminClient.createTopics(List.of(topic)).all());
        return describeTopics(List.of(name)).get(0);
    }

    // devuelve los datos de un topic existente
    public Map<String, Object> describeTopic(String name) {
        validateTopicName(name);
        if (!await(adminClient.listTopics().names()).contains(name)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el topic de Kafka");
        }
        return describeTopics(List.of(name)).get(0);
    }

    // cambia solo los ajustes de topic permitidos
    public void updateTopicConfig(String name, Map<String, String> configs) {
        validateTopicName(name);
        if (configs == null || configs.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Se requiere al menos un ajuste del topic");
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

    // aumenta las particiones sin reducir la cantidad actual
    public void increaseTopicPartitions(String name, int partitions) {
        validateTopicName(name);
        Map<String, Object> topic = describeTopic(name);
        int currentPartitions = (int) topic.get("partitions");
        if (partitions <= currentPartitions || partitions > 12) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La cantidad de particiones debe superar la actual y no ser mayor que 12");
        }
        await(adminClient.createPartitions(Map.of(name, NewPartitions.increaseTo(partitions))).all());
    }

    // elimina el topic indicado
    public void deleteTopic(String name) {
        validateTopicName(name);
        await(adminClient.deleteTopics(List.of(name)).all());
    }

    // devuelve los grupos de consumidores ordenados por nombre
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

    // combina la descripcion y los ajustes de cada topic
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

    // rechaza nombres vacios reservados o con caracteres no permitidos
    private void validateTopicName(String name) {
        if (name == null || name.startsWith("__") || !TOPIC_NAME.matcher(name).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El nombre del topic de Kafka no es válido");
        }
    }

    // limita los ajustes a valores que kafka puede aceptar
    private void validateConfig(String name, String value) {
        if (!MANAGED_CONFIGS.contains(name) || value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El ajuste del topic no es compatible o está vacío");
        }
        if (TopicConfig.CLEANUP_POLICY_CONFIG.equals(name)) {
            if (!Set.of("delete", "compact", "compact,delete", "delete,compact").contains(value)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La política de limpieza no es válida");
            }
            return;
        }
        try {
            long number = Long.parseLong(value);
            if (number < -1 || (TopicConfig.RETENTION_MS_CONFIG.equals(name) && number < 0)) {
                throw new NumberFormatException("valor fuera de rango");
            }
        } catch (NumberFormatException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El ajuste del topic debe ser un número válido");
        }
    }

    // conserva los eventos una semana y limita el espacio guardado
    private Map<String, String> defaultTopicConfigs() {
        return Map.of(
                TopicConfig.CLEANUP_POLICY_CONFIG, TopicConfig.CLEANUP_POLICY_DELETE,
                TopicConfig.RETENTION_MS_CONFIG, "604800000",
                TopicConfig.RETENTION_BYTES_CONFIG, "1073741824");
    }

    // espera la respuesta y propaga errores sin ocultar interrupciones
    private <T> T await(KafkaFuture<T> future) {
        try {
            return future.get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Se interrumpió la comunicación con Kafka", exception);
        } catch (ExecutionException exception) {
            throw new IllegalStateException("Falló la solicitud de administración de Kafka", exception.getCause());
        }
    }
}
