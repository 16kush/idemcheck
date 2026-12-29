# idemcheck

A test-scope Java library that checks a service is really idempotent. It sends the same request many times, at the same time and one after another, crashes the service at chosen steps (before or after the database commit, before or after the Kafka send, after the handler but before the HTTP response), retries, and then counts the side effects. The test passes only if there is exactly one.

Status: all six milestones are in. The fault injectors, the JUnit 5 extension and an example Spring Boot service with five broken and five fixed handlers are tested against real Postgres and Kafka in Testcontainers. Not yet published to Maven Central.

## Usage

```java
@IdempotencyTest(runs = 10)
void eightCopiesBookOneOrder(IdemcheckRun run) throws Exception {
    String key = UUID.randomUUID().toString();
    SideEffectProbe orders = () -> Map.of("orders",
            jdbc.queryForObject("select count(*) from orders where idempotency_key = ?", Long.class, key));
    Map<String, Long> before = orders.snapshot();
    new Shooter(HttpClient.newHttpClient(), run.timeline(), Duration.ofSeconds(30))
            .fire(placeOrder(key), run.schedule(8));
    assertThat(ProbeDiff.between(before, orders.snapshot()).mismatches(Map.of("orders", 1L))).isEmpty();
}
```

To crash a step, wrap the `DataSource` (or the Kafka `Producer`) and install a plan such as `run.faults(1, new Fault.Crash(InjectionPoint.AFTER_COMMIT, 1))`. The example service shows the Spring wiring.

## The five bugs it finds

`idemcheck-examples` is a small order service with a broken and a fixed handler for each bug. The broken column is what the check reports against the broken handler (seed 42, one run each).

| Bug | Scenario | Broken handler | Fix |
|---|---|---|---|
| No unique key | 8 copies at once | `unique_order_broken: expected 1, got 8` | unique `(client_id, idempotency_key)` and `ON CONFLICT DO NOTHING` |
| Check, then act | 8 copies at once, a card charge before the insert | `gateway_charge: expected 1, got 8` | claim the key with the insert first; only the winner charges |
| `@Transactional` self-call | ledger step fails once, client retries | `ledger_entry: expected 1, got 0` (retry answers 200) | call through the Spring proxy, so the failure rolls back |
| Key reused for another request | book and laptop orders under one key | the losing order gets `200 order 1`, the winner's order | store a request hash with the key, answer 422 on mismatch |
| Dual write | crash after the commit, client retries | `events: expected 1, got 0` | outbox row in the same transaction, relay, consumer dedup by event id |

The dual-write test also loses the relay's first Kafka ack. Two copies of the event reach the topic, even with producer idempotence on, and the consumer ships once because it records the event id. The outbox is at-least-once; the consumer has to dedup.

A failure carries the seed and the timeline. This one is the dual-write bug:

```
idemcheck: sendingAfterTheCommit failed with seed 42
replay with @IdempotencyTest(seed = 42L) or -Didemcheck.seed=42

seed 42
   #   req  step    outcome                              details
   1     0  client  send POST /dual-write/broken/orders  Content-Type=application/json Idempotency-Key=order-7f3a X-Client-Id=client-1 X-Idemcheck-Request=0
   2     0  jdbc    commit
   3     0  jdbc    crash AFTER_COMMIT
   4     0  client  got 500
   5     0  client  send POST /dual-write/broken/orders  Content-Type=application/json Idempotency-Key=order-7f3a X-Client-Id=client-1 X-Idemcheck-Request=0
   6     0  jdbc    commit
   7     0  client  got 200
```

## Modules

- `idemcheck-core`: seeded schedules and barriers, the fault plan, side-effect probes and the redacting timeline. No dependencies.
- `idemcheck-jdbc`: wraps a `DataSource` to crash just before or just after `commit()`.
- `idemcheck-http`: a local proxy that drops the response after the service has handled the request, and a client that sends copies of one request at once.
- `idemcheck-kafka`: wraps a `Producer` to crash or repeat a send around the broker's acknowledgement, stamps a W3C `traceparent` on every message, and rewinds a consumer to its committed offsets.
- `idemcheck-junit5`: `@IdempotencyTest` runs a test once per seed; a failure carries the seed, the line to replay it and the timeline.
- `idemcheck-examples`: test code only, never published. The Spring Boot 3 order service (Flyway, Postgres, Kafka) with the five bugs below.

## Inputs

- A service under test: an HTTP endpoint, a JDBC `DataSource`, a Kafka `Producer`, or any mix of them.
- A scenario: how many duplicates, which fault at which step, and a seed.
- A side-effect probe: a SQL query (or your own code) that counts what the request produced.

## Outputs

- Pass or fail, with the expected and actual side-effect counts.
- A timeline of what each request did, as text and JSON, with sensitive headers and fields redacted.
- The seed, so a failing run can be replayed.

## What the seed does, and does not, do

The seed fixes the logical schedule: which request arrives at each barrier in which order, and which call gets the fault. It does not make JVM thread scheduling deterministic; nothing can. Requests wait on barriers at the injection points, so the order that matters is the same on every run.

## Non-goals

- Not an idempotency implementation for production code. It only tests one.
- No bytecode or JVMTI agent. Faults are injected with JDK dynamic proxies (for `DataSource`, `Connection` and Kafka's `Producer`) and a small local HTTP proxy.
- Not a load-testing tool.

Why these choices: [seeded barriers, not deterministic scheduling](docs/adr/0001-seeded-barriers.md) and [dynamic proxies, not an agent](docs/adr/0002-dynamic-proxies.md).

## Build

Java 21 and Maven. `mvn verify` runs the fast tests; `mvn -Pit verify` runs the Testcontainers tests (needs Docker).

## Credits

Built on JUnit 5, AssertJ, Testcontainers, the Apache Kafka client and the OpenTelemetry API. The examples use Spring Boot, Flyway and PostgreSQL.

## Licence

MIT
