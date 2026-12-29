package io.github._16kush.idemcheck.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TimelineReporterTest {

    private Timeline sample() {
        Timeline timeline = new Timeline(Redactor.defaults());
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Idempotency-Key", "k-1");
        headers.put("Authorization", "Bearer s3cr3t");
        timeline.record(0, "http", "200", headers);
        timeline.record(1, "jdbc", "crash AFTER_COMMIT");
        return timeline;
    }

    @Test
    void secretsNeverReachTheTimeline() {
        Timeline timeline = sample();

        assertThat(timeline.events().get(0).attributes()).containsEntry("Authorization", Redactor.MASK);
        assertThat(TimelineReporter.toText(7, timeline)).doesNotContain("s3cr3t");
        assertThat(TimelineReporter.toJson(7, timeline)).doesNotContain("s3cr3t");
    }

    @Test
    void textIsAnAlignedTableWithTheSeed() {
        String text = TimelineReporter.toText(7, sample());

        assertThat(text.lines().toList()).containsExactly(
                "seed 7",
                "   #   req  step  outcome             details",
                "   1     0  http  200                 Idempotency-Key=k-1 Authorization=[REDACTED]",
                "   2     1  jdbc  crash AFTER_COMMIT");
    }

    @Test
    void jsonListsEventsInOrder() {
        assertThat(TimelineReporter.toJson(7, sample())).isEqualTo(
                "{\"seed\":7,\"events\":["
                        + "{\"sequence\":1,\"request\":0,\"step\":\"http\",\"outcome\":\"200\","
                        + "\"attributes\":{\"Idempotency-Key\":\"k-1\",\"Authorization\":\"[REDACTED]\"}},"
                        + "{\"sequence\":2,\"request\":1,\"step\":\"jdbc\",\"outcome\":\"crash AFTER_COMMIT\","
                        + "\"attributes\":{}}]}");
    }

    @Test
    void jsonEscapesQuotesBackslashesAndControlCharacters() {
        assertThat(TimelineReporter.quote("a\"b\\c\nd\u0001")).isEqualTo("\"a\\\"b\\\\c\\nd\\u0001\"");
    }
}
