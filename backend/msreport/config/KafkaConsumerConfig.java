package com.react.backend.msreport.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
// registra los errores despues de varios intentos
public class KafkaConsumerConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConsumerConfig.class);

    // registra el error cuando se agotan los reintentos
    @Bean
    public CommonErrorHandler kafkaErrorHandler() {
        return new DefaultErrorHandler((record, exception) ->
                log.error("Se agotaron los reintentos del evento de Kafka: topic={}, partición={}, desplazamiento={}",
                        record.topic(), record.partition(), record.offset(), exception),
                new FixedBackOff(1000L, 2L));
    }
}
