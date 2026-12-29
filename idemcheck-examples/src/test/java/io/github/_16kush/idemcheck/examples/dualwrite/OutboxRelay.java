package io.github._16kush.idemcheck.examples.dualwrite;

import io.github._16kush.idemcheck.examples.OrderApp;
import io.github._16kush.idemcheck.kafka.FaultyProducer;
import io.github._16kush.idemcheck.kafka.TraceParent;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes outbox rows, oldest first, and marks each one once Kafka has acknowledged it.
 *
 * <p>If the relay dies after the send but before the mark, the next run sends the row again. So
 * the outbox gives at-least-once delivery, never exactly-once: each event carries its id and the
 * consumer must drop the ones it has already handled. A real relay runs on a schedule or reads
 * the WAL; the tests call {@link #publishPending()} themselves to control when it runs.
 */
@Component
public class OutboxRelay {

    private final JdbcTemplate jdbc;
    private final Producer<String, String> events;
    private final OrderApp.Faults faults;

    OutboxRelay(JdbcTemplate jdbc, Producer<String, String> events, OrderApp.Faults faults) {
        this.jdbc = jdbc;
        this.events = events;
        this.faults = faults;
    }

    public void publishPending() throws Exception {
        Producer<String, String> producer = FaultyProducer.wrap(events, faults.plan(), faults.timeline());
        List<Map<String, Object>> pending = jdbc.queryForList(
                "select id, event_id, topic, msg_key, payload, traceparent from outbox where published_at is null order by id");
        for (Map<String, Object> row : pending) {
            ProducerRecord<String, String> record = new ProducerRecord<>(
                    (String) row.get("topic"), (String) row.get("msg_key"), (String) row.get("payload"));
            record.headers().add(Events.EVENT_ID, row.get("event_id").toString().getBytes(StandardCharsets.UTF_8));
            if (row.get("traceparent") != null) {
                record.headers().add(TraceParent.HEADER, ((String) row.get("traceparent")).getBytes(StandardCharsets.UTF_8));
            }
            producer.send(record).get();
            jdbc.update("update outbox set published_at = now() where id = ?", row.get("id"));
        }
    }

    static UUID eventId(org.apache.kafka.common.header.Headers headers) {
        return UUID.fromString(new String(headers.lastHeader(Events.EVENT_ID).value(), StandardCharsets.UTF_8));
    }
}
