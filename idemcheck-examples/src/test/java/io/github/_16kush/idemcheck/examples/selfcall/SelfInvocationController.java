package io.github._16kush.idemcheck.examples.selfcall;

import java.util.Optional;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/self-invocation")
class SelfInvocationController {

    private final OrderService orders;

    SelfInvocationController(OrderService orders) {
        this.orders = orders;
    }

    @PostMapping("/broken/orders")
    public ResponseEntity<String> broken(@RequestHeader("X-Client-Id") String client,
            @RequestHeader("Idempotency-Key") String key, @RequestBody String payload) {
        return reply(orders.placeBroken(client, key, payload), "selfcall_order_broken", client, key);
    }

    @PostMapping("/fixed/orders")
    public ResponseEntity<String> fixed(@RequestHeader("X-Client-Id") String client,
            @RequestHeader("Idempotency-Key") String key, @RequestBody String payload) {
        return reply(orders.placeFixed(client, key, payload), "selfcall_order_fixed", client, key);
    }

    private ResponseEntity<String> reply(Optional<Long> placed, String table, String client, String key) {
        return placed.map(id -> ResponseEntity.status(201).body("order " + id))
                .orElseGet(() -> ResponseEntity.ok("order " + orders.existing(table, client, key)));
    }
}
