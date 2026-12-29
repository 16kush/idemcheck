package io.github._16kush.idemcheck.junit5;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Runs the test once per seed. The test takes an {@link IdemcheckRun} parameter and builds its
 * schedule and fault plan from it.
 *
 * <p>Seeds are drawn from a base seed, random by default. To replay a failure, set {@code seed}
 * to the seed the failure printed (or pass {@code -Didemcheck.seed=...}); that runs exactly that
 * seed once.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@TestTemplate
@ExtendWith(IdemcheckExtension.class)
public @interface IdempotencyTest {

    /** How many seeds to try when no seed is fixed. */
    int runs() default 10;

    /** A fixed seed to replay; 0 means draw {@link #runs()} seeds. */
    long seed() default 0;
}
