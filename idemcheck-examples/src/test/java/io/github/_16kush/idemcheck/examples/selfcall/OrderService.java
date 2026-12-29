package io.github._16kush.idemcheck.examples.selfcall;

import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Pattern 3: {@code @Transactional} on a method the same class calls.
 *
 * <p>Spring applies the annotation in a proxy around the bean. {@code this.write(...)} is a plain
 * Java call on the target object that never passes through the proxy, so no transaction starts:
 * each statement commits on its own. When the ledger step fails, the order row is already
 * committed, and a retry with the same key finds it and reports success for an order that was
 * never booked. The fix makes the call through the proxy.
 */
@Service
public class OrderService {

    private final JdbcTemplate jdbc;
    private final Ledger ledger;
    private final ObjectProvider<OrderService> self;

    OrderService(JdbcTemplate jdbc, Ledger ledger, ObjectProvider<OrderService> self) {
        this.jdbc = jdbc;
        this.ledger = ledger;
        this.self = self;
    }

    /** Empty when the key was already used: the caller replays the existing order. */
    public Optional<Long> placeBroken(String client, String key, String payload) {
        return this.write("selfcall_order_broken", client, key, payload);
    }

    public Optional<Long> placeFixed(String client, String key, String payload) {
        return self.getObject().write("selfcall_order_fixed", client, key, payload);
    }

    @Transactional
    public Optional<Long> write(String table, String client, String key, String payload) {
        List<Long> claimed = jdbc.queryForList("insert into " + table + " (client_id, idempotency_key, payload)"
                + " values (?, ?, ?) on conflict (client_id, idempotency_key) do nothing returning id",
                Long.class, client, key, payload);
        if (claimed.isEmpty()) {
            return Optional.empty();
        }
        ledger.post(client, key);
        return Optional.of(claimed.get(0));
    }

    public long existing(String table, String client, String key) {
        return jdbc.queryForObject("select id from " + table + " where client_id = ? and idempotency_key = ?",
                Long.class, client, key);
    }
}
