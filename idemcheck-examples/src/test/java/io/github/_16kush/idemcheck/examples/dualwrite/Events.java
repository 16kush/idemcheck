package io.github._16kush.idemcheck.examples.dualwrite;

import java.util.Map;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class Events {

    static final String TOPIC = "orders";
    static final String EVENT_ID = "event-id";

    /** Idempotence on, as in production: it removes the broker's retry duplicates, not the application's. */
    @Bean(destroyMethod = "close")
    Producer<String, String> orderEvents(@Value("${spring.kafka.bootstrap-servers}") String servers) {
        return new KafkaProducer<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, servers,
                ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true,
                ProducerConfig.ACKS_CONFIG, "all"),
                new StringSerializer(), new StringSerializer());
    }
}
