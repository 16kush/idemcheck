package io.github._16kush.idemcheck.examples.dualwrite;

import static org.assertj.core.api.Assertions.assertThat;

import io.github._16kush.idemcheck.examples.ExampleTest;
import io.github._16kush.idemcheck.junit5.IdemcheckRun;
import io.github._16kush.idemcheck.junit5.IdempotencyTest;
import io.github._16kush.idemcheck.kafka.TraceParent;
import java.net.http.HttpRequest;
import java.util.List;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The event must carry the trace the order was placed under, so one trace id leads from the HTTP
 * request to the outbox row to the Kafka record. Without it, the duplicate a lost ack produces
 * cannot be tied back to the request that caused it.
 */
class TraceContinuityTest extends ExampleTest {

    @Autowired
    OutboxRelay relay;

    @BeforeAll
    static void topic() throws InterruptedException {
        OrderTopic.create(KAFKA.getBootstrapServers());
    }

    @IdempotencyTest(runs = 3)
    void theRequestTraceReachesTheOutboxRowAndTheEvent(IdemcheckRun run) throws Exception {
        String key = newKey();
        String trace = TraceParent.current(run.seed(), 0);
        HttpRequest request = HttpRequest.newBuilder(post("/dual-write/fixed/orders", key, "{}"), (n, v) -> true)
                .header(TraceParent.HEADER, trace).build();

        assertThat(shoot(run, request, 1).get(0).status()).isEqualTo(201);
        assertThat(jdbc.queryForObject("select traceparent from outbox where msg_key = ?", String.class, key))
                .isEqualTo(trace);

        relay.publishPending();
        List<ConsumerRecord<String, String>> events = OrderTopic.recordsFor(KAFKA.getBootstrapServers(), key);
        assertThat(events).hasSize(1);
        assertThat(TraceParent.read(events.get(0).headers())).contains(trace);
    }
}
