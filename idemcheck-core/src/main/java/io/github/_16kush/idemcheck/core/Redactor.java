package io.github._16kush.idemcheck.core;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Hides values whose key name looks sensitive, before they are stored in a timeline.
 *
 * <p>Matching is on the key name, not the value: {@code Authorization}, {@code x-api-key} and
 * {@code cardNumber} are hidden, whatever they contain. Two kinds of marker:
 * <ul>
 *   <li>words, matched anywhere in the name with case and {@code -}/{@code _} ignored
 *       ({@code password} catches {@code db_password} and {@code passwordHash});</li>
 *   <li>short codes, matched only as a whole word, so {@code pan} catches {@code card_pan}
 *       but not {@code company_id}.</li>
 * </ul>
 */
public final class Redactor {

    public static final String MASK = "[REDACTED]";

    private static final Set<String> DEFAULT_WORDS = Set.of(
            "authorization", "cookie", "password", "passwd", "secret", "token", "apikey",
            "cardnumber", "accountnumber");
    private static final Set<String> DEFAULT_CODES = Set.of("pan", "cvv", "ssn", "iban", "pin");

    private final Set<String> words;
    private final Set<String> codes;

    private Redactor(Set<String> words, Set<String> codes) {
        this.words = Set.copyOf(words);
        this.codes = Set.copyOf(codes);
    }

    public static Redactor defaults() {
        return new Redactor(DEFAULT_WORDS, DEFAULT_CODES);
    }

    /** The defaults plus extra words (matched anywhere in a key name). */
    public static Redactor withExtraWords(Set<String> extra) {
        Set<String> all = new HashSet<>(DEFAULT_WORDS);
        extra.forEach(w -> all.add(squash(w)));
        return new Redactor(all, DEFAULT_CODES);
    }

    public boolean isSensitive(String key) {
        String squashed = squash(key);
        if (words.stream().anyMatch(squashed::contains)) {
            return true;
        }
        return Arrays.stream(splitWords(key)).anyMatch(codes::contains);
    }

    public String redact(String key, String value) {
        return isSensitive(key) ? MASK : value;
    }

    public Map<String, String> redactAll(Map<String, String> values) {
        Map<String, String> out = new LinkedHashMap<>();
        values.forEach((k, v) -> out.put(k, redact(k, v)));
        return out;
    }

    private static String squash(String key) {
        return key.toLowerCase(Locale.ROOT).replaceAll("[-_\\s.]", "");
    }

    /** {@code cardPan}, {@code card-pan} and {@code CARD_PAN} all give [card, pan]. */
    static String[] splitWords(String key) {
        return key.replaceAll("([a-z0-9])([A-Z])", "$1 $2")
                .toLowerCase(Locale.ROOT)
                .split("[-_\\s.]+");
    }
}
