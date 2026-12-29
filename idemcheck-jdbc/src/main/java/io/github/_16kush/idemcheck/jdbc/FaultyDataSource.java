package io.github._16kush.idemcheck.jdbc;

import io.github._16kush.idemcheck.core.FaultPlan;
import io.github._16kush.idemcheck.core.InjectionPoint;
import io.github._16kush.idemcheck.core.RequestContext;
import io.github._16kush.idemcheck.core.Timeline;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.function.Supplier;
import javax.sql.DataSource;

/**
 * Wraps a {@link DataSource} so that commits can crash on cue.
 *
 * <p>Only {@code getConnection} and {@code commit} are intercepted; every other call goes
 * straight to the real driver. JDK dynamic proxies are enough because both types are interfaces,
 * which keeps the module free of bytecode tools and agents (see docs/adr).
 *
 * <p>Faults need explicit transactions: in auto-commit mode the driver commits inside each
 * statement and there is no {@code commit()} call to intercept.
 */
public final class FaultyDataSource {

    private FaultyDataSource() {
    }

    public static DataSource wrap(DataSource target, FaultPlan plan, Timeline timeline) {
        return wrap(target, () -> plan, () -> timeline);
    }

    /**
     * For a DataSource that outlives one test, such as a Spring bean: the plan and timeline are
     * read again for every new connection, so each test can install its own.
     */
    public static DataSource wrap(DataSource target, Supplier<FaultPlan> plan, Supplier<Timeline> timeline) {
        return proxy(DataSource.class, target, (method, args) -> {
            Object result = invoke(target, method, args);
            if (result instanceof Connection connection && method.getName().equals("getConnection")) {
                return wrap(connection, plan.get(), timeline.get());
            }
            return result;
        });
    }

    static Connection wrap(Connection target, FaultPlan plan, Timeline timeline) {
        return proxy(Connection.class, target, (method, args) -> {
            if (method.getName().equals("commit") && method.getParameterCount() == 0) {
                commit(target, plan, timeline);
                return null;
            }
            return invoke(target, method, args);
        });
    }

    private static void commit(Connection target, FaultPlan plan, Timeline timeline) throws SQLException {
        int request = RequestContext.currentId();
        if (plan.next(InjectionPoint.BEFORE_COMMIT).isPresent()) {
            // The process died with the transaction open; the database rolls it back.
            target.rollback();
            timeline.record(request, "jdbc", "crash " + InjectionPoint.BEFORE_COMMIT);
            throw new InjectedCrashException(InjectionPoint.BEFORE_COMMIT);
        }
        target.commit();
        timeline.record(request, "jdbc", "commit");
        if (plan.next(InjectionPoint.AFTER_COMMIT).isPresent()) {
            // The data is durable, but the caller never hears so: the case retries get wrong.
            timeline.record(request, "jdbc", "crash " + InjectionPoint.AFTER_COMMIT);
            throw new InjectedCrashException(InjectionPoint.AFTER_COMMIT);
        }
    }

    @FunctionalInterface
    private interface Handler {
        Object handle(Method method, Object[] args) throws Throwable;
    }

    private static <T> T proxy(Class<T> type, T target, Handler handler) {
        InvocationHandler h = (self, method, args) -> switch (method.getName()) {
            case "equals" -> method.getParameterCount() == 1 && self == args[0];
            case "hashCode" -> System.identityHashCode(self);
            case "toString" -> "idemcheck(" + target + ")";
            default -> handler.handle(method, args);
        };
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, h));
    }

    /** Calls the real object and rethrows its own exception, not the reflection wrapper. */
    private static Object invoke(Object target, Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }
}
