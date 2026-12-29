package io.github._16kush.idemcheck.core;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Prints a timeline as an aligned text table (for test output) or as JSON (for tools).
 *
 * <p>JSON is written by hand: the core module has no dependencies, and the output is a flat
 * list of strings and numbers.
 */
public final class TimelineReporter {

    private TimelineReporter() {
    }

    public static String toText(long seed, Timeline timeline) {
        List<Timeline.Event> events = timeline.events();
        int stepWidth = Math.max(4, events.stream().mapToInt(e -> e.step().length()).max().orElse(0));
        int outcomeWidth = Math.max(7, events.stream().mapToInt(e -> e.outcome().length()).max().orElse(0));
        String format = "%4s  %4s  %-" + stepWidth + "s  %-" + outcomeWidth + "s  %s%n";
        StringBuilder out = new StringBuilder("seed " + seed + "\n");
        out.append(String.format(format, "#", "req", "step", "outcome", "details"));
        for (Timeline.Event e : events) {
            String details = e.attributes().entrySet().stream()
                    .map(a -> a.getKey() + "=" + a.getValue())
                    .collect(Collectors.joining(" "));
            out.append(String.format(format, e.sequence(), e.requestId(), e.step(), e.outcome(), details).stripTrailing())
               .append('\n');
        }
        return out.toString();
    }

    public static String toJson(long seed, Timeline timeline) {
        String events = timeline.events().stream()
                .map(e -> "{\"sequence\":" + e.sequence()
                        + ",\"request\":" + e.requestId()
                        + ",\"step\":" + quote(e.step())
                        + ",\"outcome\":" + quote(e.outcome())
                        + ",\"attributes\":" + object(e.attributes()) + "}")
                .collect(Collectors.joining(","));
        return "{\"seed\":" + seed + ",\"events\":[" + events + "]}";
    }

    private static String object(Map<String, String> map) {
        return map.entrySet().stream()
                .map(e -> quote(e.getKey()) + ":" + quote(e.getValue()))
                .collect(Collectors.joining(",", "{", "}"));
    }

    static String quote(String s) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}
