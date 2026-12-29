package io.github._16kush.idemcheck.http;

import static org.assertj.core.api.Assertions.assertThat;

import io.github._16kush.idemcheck.core.FaultPlan;
import io.github._16kush.idemcheck.core.Redactor;
import io.github._16kush.idemcheck.core.Schedule;
import io.github._16kush.idemcheck.core.Timeline;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class ShooterTest {

    private final Timeline timeline = new Timeline(Redactor.defaults());

    private List<Shooter.Result> fire(boolean idempotent, Schedule schedule) throws Exception {
        try (PaymentStub stub = new PaymentStub(idempotent);
             FaultProxy proxy = FaultProxy.start(stub.uri(), FaultPlan.none(), timeline);
             HttpClient client = HttpClient.newHttpClient()) {
            HttpRequest request = HttpRequest.newBuilder(proxy.uri().resolve("/payments"))
                    .header("Idempotency-Key", "key-42")
                    .header("Authorization", "Bearer s3cr3t")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"amount\":1000}"))
                    .build();
            return new Shooter(client, timeline, Duration.ofSeconds(10)).fire(request, schedule);
        }
    }

    @Test
    void everyCopyIsAnswered() throws Exception {
        List<Shooter.Result> results = fire(false, Schedule.of(3, 8));

        assertThat(results).hasSize(8).allSatisfy(r -> assertThat(r.status()).isEqualTo(201));
        assertThat(results).extracting(Shooter.Result::body).doesNotHaveDuplicates();
    }

    @Test
    void anIdempotentServiceGivesEveryCopyTheSameAnswer() throws Exception {
        List<Shooter.Result> results = fire(true, Schedule.of(3, 8));

        assertThat(results).extracting(Shooter.Result::body).containsOnly("payment 1");
    }

    @Test
    void copiesAreReleasedInScheduleOrder() throws Exception {
        Schedule schedule = Schedule.of(11, 6);

        fire(false, schedule);

        assertThat(timeline.events())
                .filteredOn(e -> e.outcome().startsWith("send"))
                .extracting(Timeline.Event::requestId)
                .containsExactlyElementsOf(schedule.order());
    }

    @Test
    void theAuthorizationHeaderNeverReachesTheTimeline() throws Exception {
        fire(false, Schedule.of(3, 2));

        assertThat(timeline.events())
                .filteredOn(e -> e.outcome().startsWith("send"))
                .allSatisfy(e -> {
                    assertThat(e.attributes()).containsEntry("Authorization", Redactor.MASK);
                    assertThat(e.attributes()).containsEntry("Idempotency-Key", "key-42");
                });
    }

    @Test
    void variantsOfARequestAreSentAsTheirOwnIds() throws Exception {
        try (PaymentStub stub = new PaymentStub(true);
             HttpClient client = HttpClient.newHttpClient()) {
            HttpRequest.Builder base = HttpRequest.newBuilder(stub.uri().resolve("/payments")).header("Idempotency-Key", "key-7");
            List<HttpRequest> requests = List.of(
                    base.copy().POST(HttpRequest.BodyPublishers.ofString("{\"amount\":1000}")).build(),
                    base.copy().POST(HttpRequest.BodyPublishers.ofString("{\"amount\":9999}")).build());

            List<Shooter.Result> results = new Shooter(client, timeline, Duration.ofSeconds(10)).fire(requests, Schedule.of(1, 2));

            assertThat(results).extracting(Shooter.Result::requestId).containsExactly(0, 1);
            assertThat(results).extracting(Shooter.Result::body).containsOnly("payment 1");
        }
    }
}
