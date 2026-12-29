package io.github._16kush.idemcheck.examples.unique;

/**
 * Stands in for the work a real handler does between deciding and writing (pricing, a fraud
 * check, a call to another service). Without it the race window is a few microseconds and the
 * broken handler would only fail now and then, which proves nothing either way.
 */
public final class Downstream {

    private Downstream() {
    }

    public static void call() {
        try {
            Thread.sleep(50);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
