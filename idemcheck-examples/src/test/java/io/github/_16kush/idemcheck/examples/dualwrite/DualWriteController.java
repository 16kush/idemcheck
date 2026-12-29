package io.github._16kush.idemcheck.examples.dualwrite;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Pattern 5: writing the order to Postgres and the event to Kafka as two separate steps.
 *
 * <p>No transaction spans both systems. The broken handler commits the order and then sends: if
 * the process dies between the two, the order exists and the event is gone, and the client's
 * retry finds the order and replays it without sending either. The fixed handler writes the event
 * to an outbox table in the same transaction as the order; {@link OutboxRelay} publishes it later.
 */
@RestController
@RequestMapping("/dual-write")
class DualWriteController {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final Producer<String, String> events;

    DualWriteController(JdbcTemplate jdbc, PlatformTransactionManager transactions, Producer<String, String> events) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactions);
        this.events = events;
    }

    @PostMapping("/broken/orders")
    public ResponseEntity<String> broken(@RequestHeader("X-Client-Id") String client,
            @RequestHeader("Idempotency-Key") String key, @RequestBody String payload)
            throws InterruptedException, ExecutionException {
        List<Long> claimed = transaction.execute(status -> claim("dual_order_broken", client, key, payload));
        if (claimed.isEmpty()) {
            return ResponseEntity.ok("order " + existing("dual_order_broken", client, key));
        }
        events.send(new ProducerRecord<>(Events.TOPIC, key, payload)).get();
        return ResponseEntity.status(201).body("order " + claimed.get(0));
    }

    @PostMapping("/fixed/orders")
    public ResponseEntity<String> fixed(@RequestHeader("X-Client-Id") String client,
            @RequestHeader("Idempotency-Key") String key,
            @RequestHeader(name = "traceparent", required = false) String traceparent, @RequestBody String payload) {
        List<Long> claimed = transaction.execute(status -> {
            List<Long> ids = claim("dual_order_fixed", client, key, payload);
            if (!ids.isEmpty()) {
                // The relay runs later on another thread, so the trace has to travel in the row.
                jdbc.update("insert into outbox (event_id, topic, msg_key, payload, traceparent) values (?, ?, ?, ?, ?)",
                        UUID.randomUUID(), Events.TOPIC, key, payload, traceparent);
            }
            return ids;
        });
        if (claimed.isEmpty()) {
            return ResponseEntity.ok("order " + existing("dual_order_fixed", client, key));
        }
        return ResponseEntity.status(201).body("order " + claimed.get(0));
    }

    private List<Long> claim(String table, String client, String key, String payload) {
        return jdbc.queryForList("insert into " + table + " (client_id, idempotency_key, payload) values (?, ?, ?)"
                + " on conflict (client_id, idempotency_key) do nothing returning id", Long.class, client, key, payload);
    }

    private long existing(String table, String client, String key) {
        return jdbc.queryForObject("select id from " + table + " where client_id = ? and idempotency_key = ?",
                Long.class, client, key);
    }
}
