package io.github._16kush.idemcheck.kafka;

import static io.github._16kush.idemcheck.core.InjectionPoint.AFTER_SEND_BEFORE_ACK;
import static org.assertj.core.api.Assertions.assertThat;

import io.github._16kush.idemcheck.core.Fault;
import io.github._16kush.idemcheck.core.FaultPlan;
import io.github._16kush.idemcheck.core.Redactor;
import io.github._16kush.idemcheck.core.Timeline;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.kafka.KafkaContainer;

/** Against a real single-node KRaft broker: what a lost ack and a crash before commit put on the topic. */
@Tag("docker")
class KafkaDuplicateTest {

    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.0.0");

    @BeforeAll
    static void start() {
        KAFKA.start();
    }

    @AfterAll
    static void stop() {
        KAFKA.stop();
    }

    private static KafkaProducer<String, String> realProducer() {
        return new KafkaProducer<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true),
                new StringSerializer(), new StringSerializer());
    }

    private static KafkaConsumer<String, String> consumer(String topic) {
        KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, topic + "-group",
                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false,
                // A new group starts at the end of the log by default, after what the test wrote.
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest"),
                new StringDeserializer(), new StringDeserializer());
        consumer.assign(List.of(new TopicPartition(topic, 0)));
        return consumer;
    }

    private static List<ConsumerRecord<String, String>> drain(KafkaConsumer<String, String> consumer, int expected) {
        List<ConsumerRecord<String, String>> out = new ArrayList<>();
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (out.size() < expected && System.nanoTime() < deadline) {
            consumer.poll(Duration.ofMillis(200)).forEach(out::add);
        }
        return out;
    }

    /** An application that resends once when the send reports a retriable failure. */
    private static void publishWithOneRetry(Producer<String, String> producer, ProducerRecord<String, String> record)
            throws Exception {
        try {
            producer.send(record).get();
        } catch (ExecutionException e) {
            if (!(e.getCause() instanceof InjectedSendCrashException)) {
                throw e;
            }
            producer.send(record).get();
        }
    }

    @Test
    void aLostAckAndOneResendPutTheEventOnTheTopicTwiceEvenWithIdempotence() throws Exception {
        String topic = "payments-lost-ack";
        try (KafkaProducer<String, String> real = realProducer();
             KafkaConsumer<String, String> consumer = consumer(topic)) {
            Producer<String, String> producer = FaultyProducer.wrap(real,
                    FaultPlan.of(1, 2, List.of(new Fault.Crash(AFTER_SEND_BEFORE_ACK, 1))),
                    new Timeline(Redactor.defaults()));

            publishWithOneRetry(producer, new ProducerRecord<>(topic, "key-42", "{\"amount\":1000}"));

            List<ConsumerRecord<String, String>> seen = drain(consumer, 2);
            assertThat(seen).hasSize(2).extracting(ConsumerRecord::key).containsOnly("key-42");
            // Same traceparent on both: the consumer can tell they are one logical event.
            assertThat(seen).extracting(r -> TraceParent.read(r.headers()).orElseThrow()).containsOnly(
                    TraceParent.read(seen.get(0).headers()).orElseThrow());
        }
    }

    @Test
    void aConsumerThatCrashesBeforeCommittingSeesTheMessagesAgain() throws Exception {
        String topic = "payments-redelivery";
        try (KafkaProducer<String, String> producer = realProducer();
             KafkaConsumer<String, String> consumer = consumer(topic)) {
            for (int i = 1; i <= 3; i++) {
                producer.send(new ProducerRecord<>(topic, "key-" + i, "payment " + i)).get();
            }
            assertThat(drain(consumer, 3)).hasSize(3);
            // Handled all three, but only the first offset was committed before the crash.
            consumer.commitSync(Map.of(new TopicPartition(topic, 0), new OffsetAndMetadata(1)));

            Redelivery.rewindToCommitted(consumer);

            Set<String> again = new HashSet<>();
            drain(consumer, 2).forEach(r -> again.add(r.key()));
            assertThat(again).containsExactlyInAnyOrder("key-2", "key-3");
        }
    }
}
