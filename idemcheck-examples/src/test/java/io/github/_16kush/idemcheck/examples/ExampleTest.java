package io.github._16kush.idemcheck.examples;

import io.github._16kush.idemcheck.core.ProbeDiff;
import io.github._16kush.idemcheck.core.SideEffectProbe;
import io.github._16kush.idemcheck.http.Shooter;
import io.github._16kush.idemcheck.junit5.IdemcheckRun;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Starts Postgres and Kafka once for all example tests and gives them a few shortcuts. */
@Tag("docker")
@SpringBootTest(classes = OrderApp.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class ExampleTest {

    protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    protected static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.0.0");

    static {
        POSTGRES.start();
        KAFKA.start();
    }

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    protected static final String CLIENT = "client-1";
    protected final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    int port;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected OrderApp.Faults faults;

    @AfterEach
    void clearFaults() {
        faults.clear();
    }

    protected static String newKey() {
        return UUID.randomUUID().toString();
    }

    protected HttpRequest post(String path, String key, String body) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .header("X-Client-Id", CLIENT)
                .header("Idempotency-Key", key)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
    }

    /** Sends {@code copies} of the request at once, released in the run's seeded order. */
    protected List<Shooter.Result> shoot(IdemcheckRun run, HttpRequest request, int copies) throws InterruptedException {
        return new Shooter(http, run.timeline(), Duration.ofSeconds(30)).fire(request, run.schedule(copies));
    }

    /** Counts the rows each table holds for one idempotency key. */
    protected SideEffectProbe rowsFor(String key, String... tables) {
        return () -> {
            Map<String, Long> counts = new java.util.TreeMap<>();
            for (String table : tables) {
                counts.put(table, jdbc.queryForObject(
                        "select count(*) from " + table + " where client_id = ? and idempotency_key = ?",
                        Long.class, CLIENT, key));
            }
            return counts;
        };
    }

    protected static ProbeDiff diff(SideEffectProbe probe, ThrowingRunnable scenario) throws Exception {
        Map<String, Long> before = probe.snapshot();
        scenario.run();
        return ProbeDiff.between(before, probe.snapshot());
    }

    @FunctionalInterface
    protected interface ThrowingRunnable {
        void run() throws Exception;
    }
}
