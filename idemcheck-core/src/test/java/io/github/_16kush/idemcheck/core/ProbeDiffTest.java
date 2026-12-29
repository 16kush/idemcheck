package io.github._16kush.idemcheck.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class ProbeDiffTest {

    @Test
    void deltasCountEffectsThatAppearOnlyAfter() {
        ProbeDiff diff = ProbeDiff.between(Map.of("rows", 4L), Map.of("rows", 5L, "messages", 1L));

        assertThat(diff.delta("rows")).isEqualTo(1);
        assertThat(diff.delta("messages")).isEqualTo(1);
        assertThat(diff.delta("never-seen")).isZero();
    }

    @Test
    void exactlyOnceHasNoMismatch() {
        ProbeDiff diff = ProbeDiff.between(Map.of("rows", 0L), Map.of("rows", 1L));

        assertThat(diff.mismatches(Map.of("rows", 1L))).isEmpty();
    }

    @Test
    void aDuplicateAndAnUnexpectedEffectAreBothReported() {
        ProbeDiff diff = ProbeDiff.between(Map.of(), Map.of("rows", 2L, "emails", 1L));

        assertThat(diff.mismatches(Map.of("rows", 1L)))
                .extracting(Object::toString)
                .containsExactly("emails: expected 0, got 1", "rows: expected 1, got 2");
    }

    @Test
    void aMissingEffectIsReported() {
        ProbeDiff diff = ProbeDiff.between(Map.of("rows", 3L), Map.of("rows", 3L));

        assertThat(diff.mismatches(Map.of("rows", 1L)))
                .containsExactly(new ProbeDiff.Mismatch("rows", 1, 0));
    }
}
