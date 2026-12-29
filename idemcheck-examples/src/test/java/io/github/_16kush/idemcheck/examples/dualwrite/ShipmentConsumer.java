package io.github._16kush.idemcheck.examples.dualwrite;

import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Ships each order once, however many times its event arrives. */
@Component
public class ShipmentConsumer {

    private final JdbcTemplate jdbc;

    ShipmentConsumer(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Records the event id and ships in one transaction, so a crash between the two cannot ship twice either. */
    @Transactional
    public void handle(ConsumerRecord<String, String> record) {
        UUID eventId = OutboxRelay.eventId(record.headers());
        int first = jdbc.update("insert into processed_event (event_id) values (?) on conflict do nothing", eventId);
        if (first == 1) {
            jdbc.update("insert into shipment (event_id, msg_key) values (?, ?)", eventId, record.key());
        }
    }
}
