package io.github._16kush.idemcheck.http;

import io.github._16kush.idemcheck.core.RequestContext;
import java.net.http.HttpHeaders;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class Headers {

    /** Header carrying the harness request id from the shooter to the proxy and the timeline. */
    static final String REQUEST_ID = RequestContext.HEADER;

    /** Hop-by-hop or computed headers that HttpClient refuses to set, or that the server recomputes. */
    static final Set<String> NOT_FORWARDED = Set.of(
            "connection", "content-length", "expect", "host", "keep-alive", "transfer-encoding", "upgrade",
            "date");

    private Headers() {
    }

    static boolean forwarded(String name) {
        return !NOT_FORWARDED.contains(name.toLowerCase(java.util.Locale.ROOT));
    }

    /** One value per header, joined with ", ", for the timeline. */
    static Map<String, String> flatten(Map<String, List<String>> headers) {
        Map<String, String> out = new LinkedHashMap<>();
        headers.forEach((k, v) -> out.put(k, String.join(", ", v)));
        return out;
    }

    static Map<String, String> flatten(HttpHeaders headers) {
        return flatten(headers.map());
    }
}
