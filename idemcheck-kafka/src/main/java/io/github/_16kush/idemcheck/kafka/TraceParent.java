package io.github._16kush.idemcheck.kafka;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Optional;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.Headers;

/**
 * The W3C {@code traceparent} header, so a message on the topic can be traced back to the request
 * that sent it, duplicates included.
 *
 * <p>If the application runs OpenTelemetry, the current span is used and the message joins the
 * real trace. Otherwise the harness makes one up from the seed and the request id, which is still
 * enough to tell which request a duplicate came from.
 */
public final class TraceParent {

    public static final String HEADER = "traceparent";

    private TraceParent() {
    }

    public static String current(long seed, int requestId) {
        SpanContext span = Span.current().getSpanContext();
        if (span.isValid()) {
            return "00-" + span.getTraceId() + "-" + span.getSpanId() + "-" + span.getTraceFlags().asHex();
        }
        // The high bit keeps both ids non-zero (all-zero ids are invalid), even for seed 0 and NONE.
        HexFormat hex = HexFormat.of();
        String request = hex.toHexDigits(Long.MIN_VALUE | Integer.toUnsignedLong(requestId));
        return "00-" + hex.toHexDigits(seed) + request + "-" + request + "-01";
    }

    /** Adds the header unless the application already set one. */
    static void stamp(Headers headers, long seed, int requestId) {
        if (headers.lastHeader(HEADER) == null) {
            headers.add(HEADER, current(seed, requestId).getBytes(StandardCharsets.UTF_8));
        }
    }

    public static Optional<String> read(Headers headers) {
        Header header = headers.lastHeader(HEADER);
        return header == null ? Optional.empty() : Optional.of(new String(header.value(), StandardCharsets.UTF_8));
    }
}
