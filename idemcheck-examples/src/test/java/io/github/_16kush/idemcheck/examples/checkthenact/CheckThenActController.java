package io.github._16kush.idemcheck.examples.checkthenact;

import io.github._16kush.idemcheck.examples.unique.Downstream;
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
 * Pattern 2: check, act, then record.
 *
 * <p>Under READ COMMITTED a transaction only sees rows other transactions have committed, so
 * copies that arrive together all find no order and all charge the card. The unique key still
 * stops a second order row, but by then the charges have happened. The fix claims the key first:
 * the insert is the check, and only the copy whose insert succeeds goes on to charge.
 */
@RestController
@RequestMapping("/check-then-act")
class CheckThenActController {

    private final JdbcTemplate jdbc;
    private final PaymentGateway gateway;

    CheckThenActController(JdbcTemplate jdbc, PaymentGateway gateway) {
        this.jdbc = jdbc;
        this.gateway = gateway;
    }

    @PostMapping("/broken/orders")
    @Transactional
    public ResponseEntity<String> broken(@RequestHeader("X-Client-Id") String client,
            @RequestHeader("Idempotency-Key") String key, @RequestBody String payload) {
        List<Long> existing = jdbc.queryForList(
                "select id from charge_order_broken where client_id = ? and idempotency_key = ?", Long.class, client, key);
        if (!existing.isEmpty()) {
            return ResponseEntity.ok("order " + existing.get(0));
        }
        gateway.charge(client, key);
        Downstream.call();
        Long id = jdbc.queryForObject(
                "insert into charge_order_broken (client_id, idempotency_key, payload) values (?, ?, ?) returning id",
                Long.class, client, key, payload);
        return ResponseEntity.status(201).body("order " + id);
    }

    @PostMapping("/fixed/orders")
    @Transactional
    public ResponseEntity<String> fixed(@RequestHeader("X-Client-Id") String client,
            @RequestHeader("Idempotency-Key") String key, @RequestBody String payload) {
        List<Long> claimed = jdbc.queryForList(
                "insert into charge_order_fixed (client_id, idempotency_key, payload) values (?, ?, ?)"
                        + " on conflict (client_id, idempotency_key) do nothing returning id",
                Long.class, client, key, payload);
        if (claimed.isEmpty()) {
            Long id = jdbc.queryForObject(
                    "select id from charge_order_fixed where client_id = ? and idempotency_key = ?", Long.class, client, key);
            return ResponseEntity.ok("order " + id);
        }
        gateway.charge(client, key);
        Downstream.call();
        return ResponseEntity.status(201).body("order " + claimed.get(0));
    }
}
