package io.github._16kush.idemcheck.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ScheduleTest {

    @Test
    void sameSeedGivesSameOrder() {
        assertThat(Schedule.of(42, 10).order()).isEqualTo(Schedule.of(42, 10).order());
    }

    @Test
    void orderIsAPermutationOfAllIds() {
        assertThat(Schedule.of(7, 25).order())
                .containsExactlyInAnyOrderElementsOf(IntStream.range(0, 25).boxed().toList());
    }

    @Test
    void differentSeedsGiveDifferentOrders() {
        Set<List<Integer>> orders = new HashSet<>();
        for (long seed = 0; seed < 20; seed++) {
            orders.add(Schedule.of(seed, 6).order());
        }
        assertThat(orders).hasSizeGreaterThan(10);
    }

    @Test
    void rejectsNoParties() {
        assertThatThrownBy(() -> Schedule.of(1, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
