package io.github._16kush.idemcheck.examples.selfcall;

import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Writes the ledger entry for an order. A test can make the next few writes fail, as a lock timeout would. */
@Component
public class Ledger {

    private final JdbcTemplate jdbc;
    private final AtomicInteger failures = new AtomicInteger();

    Ledger(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void failNext(int times) {
        failures.set(times);
    }

    void post(String client, String key) {
        if (failures.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
            throw new IllegalStateException("ledger unavailable");
        }
        jdbc.update("insert into ledger_entry (client_id, idempotency_key) values (?, ?)", client, key);
    }
}
