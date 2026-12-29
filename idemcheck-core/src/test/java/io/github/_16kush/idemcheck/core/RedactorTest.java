package io.github._16kush.idemcheck.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class RedactorTest {

    private final Redactor redactor = Redactor.defaults();

    @ParameterizedTest
    @ValueSource(strings = {"Authorization", "Set-Cookie", "x-api-key", "db_password", "passwordHash",
            "cardNumber", "card_pan", "cardPan", "CVV", "account-number", "refresh_token", "iban"})
    void sensitiveNamesAreHidden(String key) {
        assertThat(redactor.redact(key, "value")).isEqualTo(Redactor.MASK);
    }

    @ParameterizedTest
    @ValueSource(strings = {"company_id", "span", "expand", "order_id", "amount", "Idempotency-Key",
            "traceparent", "spinner", "Caribbean"})
    void ordinaryNamesAreKept(String key) {
        assertThat(redactor.redact(key, "value")).isEqualTo("value");
    }

    @Test
    void extraWordsAreAdded() {
        Redactor custom = Redactor.withExtraWords(Set.of("Customer-Name"));

        assertThat(custom.isSensitive("customer_name")).isTrue();
        assertThat(custom.isSensitive("password")).isTrue();
    }

    @Test
    void redactAllKeepsKeyOrder() {
        Map<String, String> in = new LinkedHashMap<>();
        in.put("b", "1");
        in.put("Authorization", "Bearer abc");
        in.put("a", "2");

        assertThat(redactor.redactAll(in)).containsExactly(
                Map.entry("b", "1"), Map.entry("Authorization", Redactor.MASK), Map.entry("a", "2"));
    }
}
