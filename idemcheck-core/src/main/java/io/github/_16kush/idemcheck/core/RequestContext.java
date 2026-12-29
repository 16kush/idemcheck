package io.github._16kush.idemcheck.core;

import java.util.concurrent.Callable;

/**
 * Which logical request the current thread is serving, so layers that only see a JDBC call or a
 * Kafka send can still tag their timeline events.
 *
 * <p>A plain {@link ThreadLocal}: the harness runs each request on its own (virtual) thread and
 * the value is always cleared on the way out. {@code ScopedValue} would fit better but is still a
 * preview API on Java 21.
 */
public final class RequestContext {

    /** Request id used when work happens outside any harness request. */
    public static final int NONE = -1;

    /**
     * HTTP header carrying the request id from the shooter to the service. A service under test
     * reads it in a filter and runs the request inside {@link #call}, so its JDBC and Kafka events
     * land on the same timeline row as the client's.
     */
    public static final String HEADER = "X-Idemcheck-Request";

    private static final ThreadLocal<Integer> CURRENT = new ThreadLocal<>();

    private RequestContext() {
    }

    public static int currentId() {
        Integer id = CURRENT.get();
        return id == null ? NONE : id;
    }

    public static <T> T call(int requestId, Callable<T> work) throws Exception {
        Integer previous = CURRENT.get();
        CURRENT.set(requestId);
        try {
            return work.call();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }
}
