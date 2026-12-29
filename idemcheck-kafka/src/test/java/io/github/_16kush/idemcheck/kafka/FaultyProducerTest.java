package io.github._16kush.idemcheck.kafka;

import static io.github._16kush.idemcheck.core.InjectionPoint.AFTER_SEND_BEFORE_ACK;
import static io.github._16kush.idemcheck.core.InjectionPoint.BEFORE_SEND;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github._16kush.idemcheck.core.Fault;
import io.github._16kush.idemcheck.core.FaultPlan;
import io.github._16kush.idemcheck.core.Redactor;
import io.github._16kush.idemcheck.core.RequestContext;
import io.github._16kush.idemcheck.core.Timeline;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;

class FaultyProducerTest {

    private final MockProducer<String, String> broker =
            new MockProducer<>(true, null, new StringSerializer(), new StringSerializer());
    private final Timeline timeline = new Timeline(Redactor.defaults());

    private Producer<String, String> producer(Fault... faults) {
        return FaultyProducer.wrap(broker, FaultPlan.of(7, 1, List.of(faults)), timeline);
    }

    private static ProducerRecord<String, String> payment() {
        return new ProducerRecord<>("payments", "key-42", "{\"amount\":1000}");
    }

    @Test
    void withoutAFaultTheMessageIsSentOnceWithATraceparent() throws Exception {
        producer().send(payment()).get();

        assertThat(broker.history()).hasSize(1);
        assertThat(TraceParent.read(broker.history().get(0).headers()))
                .hasValueSatisfying(t -> assertThat(t).matches("00-[0-9a-f]{32}-[0-9a-f]{16}-01"));
    }

    @Test
    void aCrashBeforeSendSendsNothing() {
        AtomicReference<Exception> seenByCallback = new AtomicReference<>();

        var future = producer(new Fault.Crash(BEFORE_SEND, 1)).send(payment(), (m, e) -> seenByCallback.set(e));

        assertThatThrownBy(future::get).hasCauseInstanceOf(InjectedSendCrashException.class);
        assertThat(seenByCallback.get()).isInstanceOf(InjectedSendCrashException.class);
        assertThat(broker.history()).isEmpty();
    }

    @Test
    void aCrashAfterSendKeepsTheMessageButFailsTheCaller() {
        AtomicReference<Exception> seenByCallback = new AtomicReference<>();

        var future = producer(new Fault.Crash(AFTER_SEND_BEFORE_ACK, 1)).send(payment(), (m, e) -> seenByCallback.set(e));

        assertThatThrownBy(future::get)
                .isInstanceOf(ExecutionException.class)
                .cause().isInstanceOfSatisfying(InjectedSendCrashException.class,
                        e -> assertThat(e.point()).isEqualTo(AFTER_SEND_BEFORE_ACK));
        assertThat(seenByCallback.get()).isInstanceOf(InjectedSendCrashException.class);
        assertThat(broker.history()).hasSize(1);
    }

    @Test
    void aDuplicateSendsTheSameMessageTwice() throws Exception {
        producer(new Fault.Duplicate(BEFORE_SEND, 1)).send(payment()).get();

        assertThat(broker.history()).hasSize(2);
        assertThat(broker.history()).extracting(r -> TraceParent.read(r.headers()).orElseThrow()).containsOnly(
                TraceParent.read(broker.history().get(0).headers()).orElseThrow());
    }

    @Test
    void anExistingTraceparentIsKept() throws Exception {
        ProducerRecord<String, String> record = payment();
        record.headers().add(TraceParent.HEADER, "00-0af7651916cd43dd8448eb211c80319c-b7ad6b7169203331-01".getBytes());

        producer().send(record).get();

        assertThat(TraceParent.read(broker.history().get(0).headers()))
                .hasValue("00-0af7651916cd43dd8448eb211c80319c-b7ad6b7169203331-01");
    }

    @Test
    void theMadeUpTraceIdNamesTheRequest() throws Exception {
        RequestContext.call(3, () -> producer().send(payment()).get());
        RequestContext.call(4, () -> producer().send(payment()).get());

        assertThat(broker.history()).extracting(r -> TraceParent.read(r.headers()).orElseThrow())
                .doesNotHaveDuplicates();
        assertThat(timeline.events()).extracting(Timeline.Event::requestId).containsExactly(3, 4);
    }

    @Test
    void theMadeUpIdsAreNeverAllZeros() {
        assertThat(TraceParent.current(0, RequestContext.NONE)).doesNotContain("0000000000000000-");
    }
}
