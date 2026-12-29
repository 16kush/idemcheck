package io.github._16kush.idemcheck.examples.unique;

import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Pattern 1: look for the key, and insert if it is not there.
 *
 * <p>Two copies that arrive together both look before either inserts, so both insert. Only the
 * database can settle the race: a unique key turns the second insert into a conflict.
 */
@RestController
@RequestMapping("/unique")
class UniqueKeyController {

    private final JdbcTemplate jdbc;

    UniqueKeyController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @PostMapping("/broken/orders")
    @Transactional
    public ResponseEntity<String> broken(@RequestHeader("X-Client-Id") String client,
            @RequestHeader("Idempotency-Key") String key, @RequestBody String payload) {
        List<Long> existing = jdbc.queryForList(
                "select id from unique_order_broken where client_id = ? and idempotency_key = ?", Long.class, client, key);
        if (!existing.isEmpty()) {
            return ResponseEntity.ok("order " + existing.get(0));
        }
        Downstream.call();
        Long id = jdbc.queryForObject(
                "insert into unique_order_broken (client_id, idempotency_key, payload) values (?, ?, ?) returning id",
                Long.class, client, key, payload);
        return ResponseEntity.status(201).body("order " + id);
    }

    @PostMapping("/fixed/orders")
    @Transactional
    public ResponseEntity<String> fixed(@RequestHeader("X-Client-Id") String client,
            @RequestHeader("Idempotency-Key") String key, @RequestBody String payload) {
        Downstream.call();
        // A copy that loses the race waits here for the winner to commit, then inserts nothing.
        int inserted = jdbc.update("insert into unique_order_fixed (client_id, idempotency_key, payload) values (?, ?, ?)"
                + " on conflict (client_id, idempotency_key) do nothing", client, key, payload);
        Long id = jdbc.queryForObject(
                "select id from unique_order_fixed where client_id = ? and idempotency_key = ?", Long.class, client, key);
        return ResponseEntity.status(inserted == 1 ? 201 : 200).body("order " + id);
    }
}
