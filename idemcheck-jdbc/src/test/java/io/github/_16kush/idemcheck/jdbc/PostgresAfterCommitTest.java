package io.github._16kush.idemcheck.jdbc;

import static io.github._16kush.idemcheck.core.InjectionPoint.AFTER_COMMIT;
import static org.assertj.core.api.Assertions.assertThat;

import io.github._16kush.idemcheck.core.Fault;
import io.github._16kush.idemcheck.core.FaultPlan;
import io.github._16kush.idemcheck.core.ProbeDiff;
import io.github._16kush.idemcheck.core.Redactor;
import io.github._16kush.idemcheck.core.SideEffectProbe;
import io.github._16kush.idemcheck.core.Timeline;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * The case the module exists for: the commit lands, the caller gets an error, the caller retries.
 * Without a unique key on the idempotency key that retry books the payment twice.
 */
@Tag("docker")
class PostgresAfterCommitTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    private static DataSource real;

    @BeforeAll
    static void start() {
        POSTGRES.start();
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(POSTGRES.getJdbcUrl());
        ds.setUser(POSTGRES.getUsername());
        ds.setPassword(POSTGRES.getPassword());
        real = ds;
    }

    @AfterAll
    static void stop() {
        POSTGRES.stop();
    }

    @BeforeEach
    void schema() throws SQLException {
        try (Connection c = real.getConnection(); Statement s = c.createStatement()) {
            s.execute("drop table if exists payment");
            s.execute("create table payment (id bigserial primary key, client_id text not null,"
                    + " idempotency_key text not null, amount_cents bigint not null)");
        }
    }

    private final SideEffectProbe rows = () -> {
        try (Connection c = real.getConnection(); Statement s = c.createStatement();
             ResultSet r = s.executeQuery("select count(*) from payment")) {
            r.next();
            return Map.of("payment rows", r.getLong(1));
        }
    };

    /** A client that retries once on a connection failure, as most HTTP clients and pools do. */
    private static void payWithOneRetry(DataSource ds, String insertSql) throws SQLException {
        try {
            pay(ds, insertSql);
        } catch (InjectedCrashException e) {
            pay(ds, insertSql);
        }
    }

    private static void pay(DataSource ds, String insertSql) throws SQLException {
        try (Connection c = ds.getConnection()) {
            c.setAutoCommit(false);
            try (PreparedStatement p = c.prepareStatement(insertSql)) {
                p.setString(1, "client-1");
                p.setString(2, "key-42");
                p.setLong(3, 1_000);
                p.executeUpdate();
            }
            c.commit();
        }
    }

    private ProbeDiff runWithCrashAfterFirstCommit(String insertSql) throws Exception {
        Timeline timeline = new Timeline(Redactor.defaults());
        DataSource faulty = FaultyDataSource.wrap(real,
                FaultPlan.of(1, 2, List.of(new Fault.Crash(AFTER_COMMIT, 1))), timeline);
        Map<String, Long> before = rows.snapshot();
        payWithOneRetry(faulty, insertSql);
        return ProbeDiff.between(before, rows.snapshot());
    }

    @Test
    void withoutAUniqueKeyTheRetryPaysTwice() throws Exception {
        ProbeDiff diff = runWithCrashAfterFirstCommit(
                "insert into payment (client_id, idempotency_key, amount_cents) values (?, ?, ?)");

        assertThat(diff.mismatches(Map.of("payment rows", 1L)))
                .extracting(Object::toString)
                .containsExactly("payment rows: expected 1, got 2");
    }

    @Test
    void aUniqueKeyMakesTheRetryHarmless() throws Exception {
        try (Connection c = real.getConnection(); Statement s = c.createStatement()) {
            s.execute("alter table payment add constraint payment_idem unique (client_id, idempotency_key)");
        }

        ProbeDiff diff = runWithCrashAfterFirstCommit(
                "insert into payment (client_id, idempotency_key, amount_cents) values (?, ?, ?)"
                        + " on conflict (client_id, idempotency_key) do nothing");

        assertThat(diff.mismatches(Map.of("payment rows", 1L))).isEmpty();
    }
}
