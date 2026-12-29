package io.github._16kush.idemcheck.kafka;

import io.github._16kush.idemcheck.core.Fault;
import io.github._16kush.idemcheck.core.FaultPlan;
import io.github._16kush.idemcheck.core.InjectionPoint;
import io.github._16kush.idemcheck.core.RequestContext;
import io.github._16kush.idemcheck.core.Timeline;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import org.apache.kafka.clients.producer.Callback;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;

/**
 * Wraps a Kafka {@link Producer} so that sends can crash or repeat on cue.
 *
 * <ul>
 *   <li>Crash before send: nothing reaches the broker, the send fails.</li>
 *   <li>Crash after send, before ack: the broker has the message, but the future and the callback
 *       report a retriable error, so the application is tempted to send it again.</li>
 *   <li>Duplicate (at either point): the message is sent twice, as a resending application
 *       would. The producer's own idempotence does not help here: it only removes duplicates of
 *       its internal retries, not a second {@code send()} call.</li>
 * </ul>
 *
 * <p>Every message gets a {@code traceparent} header if it has none, so duplicates on the topic
 * can be traced back to the request that sent them.
 *
 * <p>A dynamic proxy, not a class implementing {@code Producer}: the interface gains methods from
 * one Kafka release to the next, and a proxy works with whichever client the application uses.
 */
public final class FaultyProducer {

    private FaultyProducer() {
    }

    @SuppressWarnings("unchecked")
    public static <K, V> Producer<K, V> wrap(Producer<K, V> target, FaultPlan plan, Timeline timeline) {
        return (Producer<K, V>) Proxy.newProxyInstance(Producer.class.getClassLoader(),
                new Class<?>[] {Producer.class}, (self, method, args) -> switch (method.getName()) {
                    case "send" -> send(target, plan, timeline,
                            (ProducerRecord<K, V>) args[0], args.length > 1 ? (Callback) args[1] : null);
                    case "equals" -> self == args[0];
                    case "hashCode" -> System.identityHashCode(self);
                    case "toString" -> "idemcheck(" + target + ")";
                    default -> invoke(target, method, args);
                });
    }

    private static <K, V> Future<RecordMetadata> send(Producer<K, V> target, FaultPlan plan, Timeline timeline,
            ProducerRecord<K, V> record, Callback callback) {
        int request = RequestContext.currentId();
        TraceParent.stamp(record.headers(), plan.seed(), request);
        String what = "send " + record.topic() + " key=" + record.key();

        Optional<Fault> before = plan.next(InjectionPoint.BEFORE_SEND);
        if (before.isPresent()) {
            switch (before.get()) {
                case Fault.Crash crash -> {
                    timeline.record(request, "kafka", what + ": crash " + InjectionPoint.BEFORE_SEND);
                    return failed(new InjectedSendCrashException(InjectionPoint.BEFORE_SEND), callback);
                }
                case Fault.Duplicate duplicate -> {
                    return sendTwice(target, timeline, request, what, record, callback);
                }
            }
        }

        Optional<Fault> after = plan.next(InjectionPoint.AFTER_SEND_BEFORE_ACK);
        if (after.isPresent()) {
            switch (after.get()) {
                case Fault.Crash crash -> {
                    timeline.record(request, "kafka", what + ": crash " + InjectionPoint.AFTER_SEND_BEFORE_ACK);
                    return sendThenLoseAck(target, record, callback);
                }
                case Fault.Duplicate duplicate -> {
                    return sendTwice(target, timeline, request, what, record, callback);
                }
            }
        }

        timeline.record(request, "kafka", what);
        return target.send(record, callback);
    }

    private static <K, V> Future<RecordMetadata> sendTwice(Producer<K, V> target, Timeline timeline, int request,
            String what, ProducerRecord<K, V> record, Callback callback) {
        timeline.record(request, "kafka", what + ": sent twice");
        target.send(record);
        return target.send(record, callback);
    }

    /** Sends for real, then reports a failure to the caller once the broker has acknowledged. */
    private static <K, V> Future<RecordMetadata> sendThenLoseAck(Producer<K, V> target, ProducerRecord<K, V> record,
            Callback callback) {
        CompletableFuture<RecordMetadata> result = new CompletableFuture<>();
        target.send(record, (metadata, error) -> {
            Exception reported = error != null ? error : new InjectedSendCrashException(InjectionPoint.AFTER_SEND_BEFORE_ACK);
            result.completeExceptionally(reported);
            if (callback != null) {
                callback.onCompletion(null, reported);
            }
        });
        return result;
    }

    private static Future<RecordMetadata> failed(Exception error, Callback callback) {
        if (callback != null) {
            callback.onCompletion(null, error);
        }
        return CompletableFuture.failedFuture(error);
    }

    private static Object invoke(Object target, Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }
}
