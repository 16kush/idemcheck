package io.github._16kush.idemcheck.kafka;

import io.github._16kush.idemcheck.core.InjectionPoint;
import org.apache.kafka.common.errors.RetriableException;

/**
 * Thrown, or passed to the send callback, where the harness pretends the producer lost its link.
 *
 * <p>A {@link RetriableException}, because that is how Kafka reports a timeout or a dropped
 * connection, and it is what makes application code send again.
 */
public final class InjectedSendCrashException extends RetriableException {

    private final InjectionPoint point;

    public InjectedSendCrashException(InjectionPoint point) {
        super("idemcheck: injected crash at " + point);
        this.point = point;
    }

    public InjectionPoint point() {
        return point;
    }
}
