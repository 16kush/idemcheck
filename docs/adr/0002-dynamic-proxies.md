# 2. JDK dynamic proxies, not a JVMTI or bytecode agent

Status: accepted

## Context

Faults have to fire at exact steps: just before or after a JDBC commit, before a Kafka send or after the send but before its acknowledgement reaches the caller. Two ways to get there:

- A Java agent (JVMTI, or ByteBuddy through `-javaagent`) that rewrites driver or client classes at load time. It reaches any call site, including ones the test cannot wrap.
- Wrapping the interfaces the service already depends on: `javax.sql.DataSource`, `java.sql.Connection`, Kafka's `Producer`, and an HTTP proxy in front of the service.

## Decision

Use `java.lang.reflect.Proxy` around `DataSource`, `Connection` and `Producer`, and a small local `HttpServer` proxy for dropped responses. A Spring service gets the wrapped `DataSource` from a `BeanPostProcessor`; nothing in the service changes.

## Consequences

- No agent flag, no class rewriting, no dependence on driver internals that change between versions. Upgrading Postgres JDBC or the Kafka client does not break the injector.
- The library only sees calls that go through the wrapped interface. A crash after the handler but before the HTTP response is invisible to a JDBC proxy, because the commit already returned normally. That is why the HTTP proxy exists as a separate injector.
- Statements in autocommit mode never call `commit()`, so commit faults only fire inside a transaction. That is true of the bugs worth finding: the dangerous window is between a commit and the next side effect.
- A service that builds its own `DataSource` or `KafkaProducer` without going through Spring has to be wrapped by hand with `FaultyDataSource.wrap` or `FaultyProducer.wrap`.
