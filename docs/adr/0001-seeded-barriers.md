# 1. Seeded barriers, not deterministic thread scheduling

Status: accepted

## Context

A failing duplicate-request test is only useful if it can be run again and fail the same way. The obvious goal is full determinism: the same seed gives the same interleaving of every thread. Tools that do this (for example a controlled scheduler that owns every thread, or a model checker) have to run the whole program under their own scheduler. That rules out a real Spring Boot service on Tomcat, HikariCP, a Postgres server and a Kafka broker, which is exactly what idemcheck is meant to test.

## Decision

The seed fixes the logical schedule, not the threads:

- `Schedule.of(seed, n)` shuffles the request ids with a `SplittableRandom`.
- `SeededBarrier` holds every copy until all of them have arrived, then lets them through one at a time in schedule order.
- `FaultPlan` uses the same seed to pick which call of an injection point gets the fault when the test does not name one.

Between two barrier releases the JVM, the driver and the database still schedule as they like.

## Consequences

- A run is replayable at the level that matters for idempotency bugs: which copy goes first, and which step crashes. The JUnit extension prints the seed and the line to replay it.
- A race that needs a narrower window than the barrier gives can still pass on one run and fail on another. The example handlers widen the window on purpose (a 50 ms stand-in for downstream work), and `@IdempotencyTest` runs several seeds by default.
- The README says plainly that the seed does not make thread scheduling deterministic, so nobody reads more into a green run than it proves.
- No agent, no custom scheduler, nothing that changes how the service under test runs in production.
