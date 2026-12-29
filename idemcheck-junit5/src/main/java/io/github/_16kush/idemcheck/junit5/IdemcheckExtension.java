package io.github._16kush.idemcheck.junit5;

import io.github._16kush.idemcheck.core.Redactor;
import io.github._16kush.idemcheck.core.TimelineReporter;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.extension.Extension;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.jupiter.api.extension.TestExecutionExceptionHandler;
import org.junit.jupiter.api.extension.TestTemplateInvocationContext;
import org.junit.jupiter.api.extension.TestTemplateInvocationContextProvider;
import org.junit.platform.commons.support.AnnotationSupport;

/** Backs {@link IdempotencyTest}: one invocation per seed, and the replay recipe on failure. */
public final class IdemcheckExtension implements TestTemplateInvocationContextProvider {

    static final String SEED_PROPERTY = "idemcheck.seed";

    @Override
    public boolean supportsTestTemplate(ExtensionContext context) {
        return AnnotationSupport.isAnnotated(context.getTestMethod(), IdempotencyTest.class);
    }

    @Override
    public Stream<TestTemplateInvocationContext> provideTestTemplateInvocationContexts(ExtensionContext context) {
        IdempotencyTest config = AnnotationSupport
                .findAnnotation(context.getRequiredTestMethod(), IdempotencyTest.class).orElseThrow();
        return seeds(config, System.getProperty(SEED_PROPERTY))
                .mapToObj(seed -> invocation(seed, context.getRequiredTestMethod().getName()));
    }

    static LongStream seeds(IdempotencyTest config, String override) {
        if (override != null && !override.isBlank()) {
            return LongStream.of(Long.parseLong(override.trim()));
        }
        if (config.seed() != 0) {
            return LongStream.of(config.seed());
        }
        if (config.runs() < 1) {
            throw new IllegalArgumentException("@IdempotencyTest runs must be at least 1");
        }
        // Seeds are logged on failure, so a random base is fine: nothing is lost by not fixing it.
        SplittableRandom random = new SplittableRandom();
        return LongStream.generate(() -> {
            long seed = random.nextLong();
            return seed == 0 ? 1 : seed;
        }).limit(config.runs());
    }

    private static TestTemplateInvocationContext invocation(long seed, String method) {
        IdemcheckRun run = new IdemcheckRun(seed, Redactor.defaults());
        return new TestTemplateInvocationContext() {
            @Override
            public String getDisplayName(int index) {
                return "seed " + seed;
            }

            @Override
            public List<Extension> getAdditionalExtensions() {
                return List.of(resolver(run), failureReport(run, method));
            }
        };
    }

    private static ParameterResolver resolver(IdemcheckRun run) {
        return new ParameterResolver() {
            @Override
            public boolean supportsParameter(ParameterContext parameter, ExtensionContext context) {
                return parameter.getParameter().getType() == IdemcheckRun.class;
            }

            @Override
            public Object resolveParameter(ParameterContext parameter, ExtensionContext context) {
                return run;
            }
        };
    }

    private static TestExecutionExceptionHandler failureReport(IdemcheckRun run, String method) {
        return (context, failure) -> {
            failure.addSuppressed(new ReplayInfo(report(run, method)));
            throw failure;
        };
    }

    static String report(IdemcheckRun run, String method) {
        return "idemcheck: " + method + " failed with seed " + run.seed() + "\n"
                + "replay with @IdempotencyTest(seed = " + run.seed() + "L) or -D" + SEED_PROPERTY + "=" + run.seed()
                + "\n\n" + TimelineReporter.toText(run.seed(), run.timeline());
    }

    /** Carries the replay recipe on the failure, where IDEs and Surefire reports show it. */
    static final class ReplayInfo extends RuntimeException {
        ReplayInfo(String message) {
            super(message, null, false, false);
        }
    }
}
