package io.github._16kush.idemcheck.core;

import java.time.Duration;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Lets requests through an injection point one at a time, in the order of a {@link Schedule}.
 *
 * <p>Nobody passes until every party has arrived, so a request that happens to be scheduled
 * first by the OS cannot run ahead. Use it with try-with-resources so a request that crashes
 * inside its turn still hands the turn on:
 *
 * <pre>{@code
 * try (var turn = barrier.awaitTurn(requestId)) {
 *     handler.handle(request);
 * }
 * }</pre>
 *
 * <p>A party that never arrives (it crashed earlier) would block the others forever, so every
 * wait is bounded by a timeout and fails with {@link BarrierTimeoutException}.
 *
 * <p>A barrier is used once: one instance per injection point per run.
 */
public final class SeededBarrier {

    private final Schedule schedule;
    private final long timeoutNanos;
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition changed = lock.newCondition();
    private int arrived;
    private int turn;

    public SeededBarrier(Schedule schedule, Duration timeout) {
        this.schedule = schedule;
        this.timeoutNanos = timeout.toNanos();
    }

    public Schedule schedule() {
        return schedule;
    }

    /** Blocks until every party has arrived and it is {@code requestId}'s turn. */
    public Turn awaitTurn(int requestId) throws InterruptedException {
        if (requestId < 0 || requestId >= schedule.parties()) {
            throw new IllegalArgumentException("unknown request id " + requestId);
        }
        lock.lock();
        try {
            arrived++;
            changed.signalAll();
            long left = timeoutNanos;
            while (arrived < schedule.parties() || schedule.order().get(turn) != requestId) {
                if (left <= 0) {
                    throw new BarrierTimeoutException(requestId, arrived, schedule);
                }
                left = changed.awaitNanos(left);
            }
            return new Turn();
        } finally {
            lock.unlock();
        }
    }

    /** The right to run the guarded step; closing it lets the next request in the schedule go. */
    public final class Turn implements AutoCloseable {

        private boolean closed;

        private Turn() {
        }

        @Override
        public void close() {
            lock.lock();
            try {
                if (!closed) {
                    closed = true;
                    turn++;
                    changed.signalAll();
                }
            } finally {
                lock.unlock();
            }
        }
    }

    /** Thrown when the barrier waited longer than its timeout, usually because a party crashed before arriving. */
    public static final class BarrierTimeoutException extends RuntimeException {

        BarrierTimeoutException(int requestId, int arrived, Schedule schedule) {
            super("request " + requestId + " timed out at the barrier: " + arrived + " of "
                    + schedule.parties() + " arrived (seed " + schedule.seed() + ")");
        }
    }
}
