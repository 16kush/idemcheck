# idemcheck

A test-scope Java library that checks a service is really idempotent. It sends the same request many times, at the same time and one after another, crashes the service at chosen steps (before or after the database commit, before or after the Kafka send, after the handler but before the HTTP response), retries, and then counts the side effects. The test passes only if there is exactly one.

Status: early work. Milestone 1 of 6 (build skeleton).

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
- No bytecode or JVMTI agent. Faults are injected with JDK dynamic proxies, a `Producer` decorator and a small local HTTP proxy.
- Not a load-testing tool.

## Build

Java 21 and Maven. `mvn verify` runs the fast tests; `mvn -Pit verify` runs the Testcontainers tests (needs Docker).

## Credits

Built on JUnit 5, AssertJ and Testcontainers.

## Licence

MIT
