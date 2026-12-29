package io.github._16kush.idemcheck.examples.dualwrite;

import static org.assertj.core.api.Assertions.assertThat;

import io.github._16kush.idemcheck.core.Fault;
import io.github._16kush.idemcheck.core.InjectionPoint;
import io.github._16kush.idemcheck.core.ProbeDiff;
import io.github._16kush.idemcheck.core.SideEffectProbe;
import io.github._16kush.idemcheck.examples.ExampleTest;
import io.github._16kush.idemcheck.junit5.IdemcheckRun;
import io.github._16kush.idemcheck.junit5.IdempotencyTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The process dies right after the order commits (FaultyDataSource, AFTER_COMMIT), and the client
 * retries with the same key. Exactly one order must exist and exactly one event must announce it.
 */
class DualWriteTest extends ExampleTest {

    private static final String BODY = "{\"item\":\"book\",\"amountCents\":1500}";

    @Autowired
    OutboxRelay relay;

    @Autowired
    ShipmentConsumer shipments;

    @BeforeAll
    static void topic() throws InterruptedException {
        OrderTopic.create(KAFKA.getBootstrapServers());
    }

    @IdempotencyTest(runs = 3)
    void sendingAfterTheCommitLosesTheEventWhenTheProcessDiesBetween(IdemcheckRun run) throws Exception {
        String key = newKey();
        faults.install(run.faults(1, new Fault.Crash(InjectionPoint.AFTER_COMMIT, 1)), run.timeline());
        List<Integer> statuses = new ArrayList<>();

        ProbeDiff diff = diff(orderAndEvents("dual_order_broken", key), () -> {
            for (int attempt = 0; attempt < 2; attempt++) {
                statuses.add(shoot(run, post("/dual-write/broken/orders", key, BODY), 1).get(0).status());
            }
        });

        assertThat(statuses).containsExactly(500, 200);
        assertThat(diff.mismatches(Map.of("dual_order_broken", 1L, "events", 1L)))
                .extracting(Object::toString).containsExactly("events: expected 1, got 0");
    }

    @IdempotencyTest(runs = 3)
    void theOutboxPublishesAtLeastOnceAndTheConsumerShipsOnce(IdemcheckRun run) throws Exception {
        String key = newKey();
        // The handler dies after its commit; later the relay loses Kafka's ack for its first send.
        faults.install(run.faults(1,
                new Fault.Crash(InjectionPoint.AFTER_COMMIT, 1),
                new Fault.Crash(InjectionPoint.AFTER_SEND_BEFORE_ACK, 1)), run.timeline());
        List<Integer> statuses = new ArrayList<>();

        ProbeDiff diff = diff(orderAndEvents("dual_order_fixed", key), () -> {
            for (int attempt = 0; attempt < 2; attempt++) {
                statuses.add(shoot(run, post("/dual-write/fixed/orders", key, BODY), 1).get(0).status());
            }
            publishUntilDone();
            for (ConsumerRecord<String, String> event : OrderTopic.recordsFor(KAFKA.getBootstrapServers(), key)) {
                shipments.handle(event);
            }
        });

        assertThat(statuses).containsExactly(500, 200);
        // Two copies of one event reach Kafka: the outbox alone is not exactly-once.
        assertThat(diff.mismatches(Map.of("dual_order_fixed", 1L, "events", 2L, "shipments", 1L))).isEmpty();
    }

    private void publishUntilDone() throws Exception {
        try {
            relay.publishPending();
        } catch (java.util.concurrent.ExecutionException lostAck) {
            relay.publishPending();
        }
    }

    private SideEffectProbe orderAndEvents(String table, String key) {
        SideEffectProbe rows = rowsFor(key, table);
        return () -> {
            Map<String, Long> counts = new java.util.TreeMap<>(rows.snapshot());
            counts.put("events", (long) OrderTopic.recordsFor(KAFKA.getBootstrapServers(), key).size());
            counts.put("shipments", jdbc.queryForObject("select count(*) from shipment where msg_key = ?", Long.class, key));
            return counts;
        };
    }
}
