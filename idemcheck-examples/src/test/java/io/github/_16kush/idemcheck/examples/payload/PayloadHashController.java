package io.github._16kush.idemcheck.examples.payload;

import io.github._16kush.idemcheck.examples.unique.Downstream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Pattern 4: a key reused with a different request.
 *
 * <p>A client bug, or a key built from too little (a date, a user id), sends a second, different
 * order under a key already used. The broken handler only looks at the key and answers 200 with
 * the first order, so the client believes its second order went through. The fixed handler stores
 * a hash of the request with the key and answers 422 when a later request does not match it.
 */
@RestController
@RequestMapping("/payload-hash")
class PayloadHashController {

    private final JdbcTemplate jdbc;

    PayloadHashController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @PostMapping("/broken/orders")
    @Transactional
    public ResponseEntity<String> broken(@RequestHeader("X-Client-Id") String client,
            @RequestHeader("Idempotency-Key") String key, @RequestBody String payload) {
        List<Long> claimed = jdbc.queryForList("insert into hash_order_broken (client_id, idempotency_key, payload)"
                + " values (?, ?, ?) on conflict (client_id, idempotency_key) do nothing returning id",
                Long.class, client, key, payload);
        if (claimed.isEmpty()) {
            Long id = jdbc.queryForObject(
                    "select id from hash_order_broken where client_id = ? and idempotency_key = ?", Long.class, client, key);
            return ResponseEntity.ok("order " + id);
        }
        Downstream.call();
        return ResponseEntity.status(201).body("order " + claimed.get(0));
    }

    @PostMapping("/fixed/orders")
    @Transactional
    public ResponseEntity<String> fixed(@RequestHeader("X-Client-Id") String client,
            @RequestHeader("Idempotency-Key") String key, @RequestBody String payload) {
        String hash = sha256(payload);
        List<Long> claimed = jdbc.queryForList("insert into hash_order_fixed (client_id, idempotency_key, payload, request_hash)"
                + " values (?, ?, ?, ?) on conflict (client_id, idempotency_key) do nothing returning id",
                Long.class, client, key, payload, hash);
        if (claimed.isEmpty()) {
            Map<String, Object> first = jdbc.queryForMap(
                    "select id, request_hash from hash_order_fixed where client_id = ? and idempotency_key = ?", client, key);
            if (!hash.equals(first.get("request_hash"))) {
                return ResponseEntity.unprocessableEntity().body("key already used for a different request");
            }
            return ResponseEntity.ok("order " + first.get("id"));
        }
        Downstream.call();
        return ResponseEntity.status(201).body("order " + claimed.get(0));
    }

    /** Hashes the body as sent. A real service would hash a canonical form, so field order does not matter. */
    private static String sha256(String payload) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
