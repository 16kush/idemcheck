package io.github._16kush.idemcheck.core;

/**
 * What goes wrong at an injection point.
 *
 * <p>Sealed, so code that applies faults can switch over every kind and the compiler tells it
 * when a new kind is added.
 */
public sealed interface Fault permits Fault.Crash, Fault.Duplicate {

    InjectionPoint point();

    /**
     * The call at {@link #point()} that gets the fault, counted from 1 across all requests;
     * 0 means "let the seed choose".
     */
    int onCall();

    /** The process dies at this point: whatever ran before stays, nothing after it runs. */
    record Crash(InjectionPoint point, int onCall) implements Fault {
        public Crash {
            Fault.check(onCall);
        }
    }

    /** The step runs twice, as a retrying client or producer would make it. */
    record Duplicate(InjectionPoint point, int onCall) implements Fault {
        public Duplicate {
            Fault.check(onCall);
            if (point != InjectionPoint.BEFORE_SEND && point != InjectionPoint.AFTER_SEND_BEFORE_ACK) {
                throw new IllegalArgumentException("a duplicate only makes sense around a send, not at " + point);
            }
        }
    }

    private static void check(int onCall) {
        if (onCall < 0) {
            throw new IllegalArgumentException("onCall must be 0 (seeded) or a call number from 1, got " + onCall);
        }
    }
}
