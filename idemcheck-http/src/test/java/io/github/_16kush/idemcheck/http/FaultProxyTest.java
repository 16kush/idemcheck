package io.github._16kush.idemcheck.http;

import static io.github._16kush.idemcheck.core.InjectionPoint.AFTER_HANDLER_BEFORE_RESPONSE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github._16kush.idemcheck.core.Fault;
import io.github._16kush.idemcheck.core.FaultPlan;
import io.github._16kush.idemcheck.core.Redactor;
import io.github._16kush.idemcheck.core.Timeline;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class FaultProxyTest {

    private final HttpClient client = HttpClient.newHttpClient();
    private final Timeline timeline = new Timeline(Redactor.defaults());
    private PaymentStub stub;
    private FaultProxy proxy;

    @AfterEach
    void stop() {
        proxy.close();
        stub.close();
        client.close();
    }

    private void start(boolean idempotent, FaultPlan plan) throws IOException {
        stub = new PaymentStub(idempotent);
        proxy = FaultProxy.start(stub.uri(), plan, timeline);
    }

    private HttpResponse<String> pay() throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(proxy.uri().resolve("/payments"))
                .header("Idempotency-Key", "key-42")
                .POST(HttpRequest.BodyPublishers.ofString("{\"amount\":1000}"))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static FaultPlan dropFirstResponse() {
        return FaultPlan.of(1, 2, List.of(new Fault.Crash(AFTER_HANDLER_BEFORE_RESPONSE, 1)));
    }

    @Test
    void withoutAFaultTheProxyIsTransparent() throws Exception {
        start(false, FaultPlan.none());

        HttpResponse<String> response = pay();

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(response.body()).isEqualTo("payment 1");
        assertThat(response.headers().firstValue("X-Stub")).hasValue("yes");
        assertThat(stub.lastHeaders).containsEntry("idempotency-key", "key-42");
    }

    @Test
    void aDroppedResponseLooksLikeANetworkErrorAfterTheWorkIsDone() throws Exception {
        start(false, dropFirstResponse());

        assertThatThrownBy(this::pay).isInstanceOf(IOException.class);
        assertThat(stub.booked()).isEqualTo(1);
        assertThat(timeline.events()).extracting(Timeline.Event::outcome).containsExactly("drop 201 response");
    }

    @Test
    void aNaiveServiceBooksTheClientsRetryAgain() throws Exception {
        start(false, dropFirstResponse());

        assertThatThrownBy(this::pay).isInstanceOf(IOException.class);
        assertThat(pay().body()).isEqualTo("payment 2");
        assertThat(stub.booked()).isEqualTo(2);
    }

    @Test
    void anIdempotentServiceReplaysTheFirstResult() throws Exception {
        start(true, dropFirstResponse());

        assertThatThrownBy(this::pay).isInstanceOf(IOException.class);
        assertThat(pay().body()).isEqualTo("payment 1");
        assertThat(stub.booked()).isEqualTo(1);
    }
}
