package io.github._16kush.idemcheck.jdbc;

import io.github._16kush.idemcheck.core.InjectionPoint;
import java.sql.SQLException;

/**
 * Thrown where the harness pretends the process or the connection died.
 *
 * <p>SQLState {@code 08006} (connection failure) is what a driver reports when the link drops, so
 * application code and connection pools treat it as they would the real thing: Spring maps it to
 * a transient data-access error and HikariCP evicts the connection.
 */
public final class InjectedCrashException extends SQLException {

    public static final String SQL_STATE = "08006";

    private final InjectionPoint point;

    public InjectedCrashException(InjectionPoint point) {
        super("idemcheck: injected crash at " + point, SQL_STATE);
        this.point = point;
    }

    public InjectionPoint point() {
        return point;
    }
}
