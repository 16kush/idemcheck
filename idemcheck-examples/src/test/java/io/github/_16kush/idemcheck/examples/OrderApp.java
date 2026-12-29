package io.github._16kush.idemcheck.examples;

import io.github._16kush.idemcheck.core.FaultPlan;
import io.github._16kush.idemcheck.core.Redactor;
import io.github._16kush.idemcheck.core.RequestContext;
import io.github._16kush.idemcheck.core.Timeline;
import io.github._16kush.idemcheck.jdbc.FaultyDataSource;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The service under test: a small order API. Each bug pattern has its own package with a broken
 * and a fixed handler side by side, on their own tables, so the difference is easy to read.
 */
@SpringBootApplication
public class OrderApp {

    /** The fault plan and timeline the current test installed; read for every new connection. */
    public static final class Faults {
        private final AtomicReference<FaultPlan> plan = new AtomicReference<>(FaultPlan.none());
        private final AtomicReference<Timeline> timeline = new AtomicReference<>(new Timeline(Redactor.defaults()));

        public void install(FaultPlan plan, Timeline timeline) {
            this.plan.set(plan);
            this.timeline.set(timeline);
        }

        public FaultPlan plan() {
            return plan.get();
        }

        public Timeline timeline() {
            return timeline.get();
        }

        public void clear() {
            install(FaultPlan.none(), new Timeline(Redactor.defaults()));
        }
    }

    @Bean
    static Faults faults() {
        return new Faults();
    }

    /** Tags the server's work with the shooter's request id, so the timeline lines up client and server steps. */
    @Bean
    static OncePerRequestFilter requestContext() {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                    throws ServletException, IOException {
                String id = request.getHeader(RequestContext.HEADER);
                if (id == null) {
                    chain.doFilter(request, response);
                    return;
                }
                try {
                    RequestContext.call(Integer.parseInt(id), () -> {
                        chain.doFilter(request, response);
                        return null;
                    });
                } catch (IOException | ServletException | RuntimeException e) {
                    throw e;
                } catch (Exception e) {
                    throw new ServletException(e);
                }
            }
        };
    }

    /** Wraps Spring Boot's pooled DataSource, so commits go through idemcheck. */
    @Bean
    static BeanPostProcessor faultyDataSource(org.springframework.beans.factory.ObjectProvider<Faults> faults) {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                if (bean instanceof DataSource dataSource) {
                    Faults f = faults.getObject();
                    return FaultyDataSource.wrap(dataSource, f::plan, f::timeline);
                }
                return bean;
            }
        };
    }
}
