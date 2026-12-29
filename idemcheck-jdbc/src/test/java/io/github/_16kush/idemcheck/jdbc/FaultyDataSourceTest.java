package io.github._16kush.idemcheck.jdbc;

import static io.github._16kush.idemcheck.core.InjectionPoint.AFTER_COMMIT;
import static io.github._16kush.idemcheck.core.InjectionPoint.BEFORE_COMMIT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github._16kush.idemcheck.core.Fault;
import io.github._16kush.idemcheck.core.FaultPlan;
import io.github._16kush.idemcheck.core.Redactor;
import io.github._16kush.idemcheck.core.RequestContext;
import io.github._16kush.idemcheck.core.Timeline;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

/** Runs against a fake driver that only records calls; the Postgres test checks the real thing. */
class FaultyDataSourceTest {

    private final List<String> calls = new ArrayList<>();
    private final Timeline timeline = new Timeline(Redactor.defaults());

    private DataSource fakeDataSource() {
        Connection connection = (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {Connection.class}, (self, method, args) -> {
                    calls.add(method.getName());
                    if (method.getName().equals("prepareStatement")) {
                        throw new SQLException("syntax error", "42601");
                    }
                    return null;
                });
        return (DataSource) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {DataSource.class}, (self, method, args) -> connection);
    }

    private Connection connect(FaultPlan plan) throws SQLException {
        return FaultyDataSource.wrap(fakeDataSource(), plan, timeline).getConnection();
    }

    @Test
    void withoutAFaultTheCommitGoesThrough() throws SQLException {
        connect(FaultPlan.none()).commit();

        assertThat(calls).containsExactly("commit");
        assertThat(timeline.events()).extracting(Timeline.Event::outcome).containsExactly("commit");
    }

    @Test
    void aCrashBeforeCommitRollsBackAndNeverCommits() throws SQLException {
        Connection connection = connect(FaultPlan.of(1, 1, List.of(new Fault.Crash(BEFORE_COMMIT, 1))));

        assertThatThrownBy(connection::commit)
                .isInstanceOfSatisfying(InjectedCrashException.class, e -> {
                    assertThat(e.point()).isEqualTo(BEFORE_COMMIT);
                    assertThat(e.getSQLState()).isEqualTo("08006");
                });
        assertThat(calls).containsExactly("rollback");
    }

    @Test
    void aCrashAfterCommitKeepsTheDataButFailsTheCaller() throws Exception {
        Connection connection = connect(FaultPlan.of(1, 1, List.of(new Fault.Crash(AFTER_COMMIT, 1))));

        assertThatThrownBy(() -> RequestContext.call(4, () -> {
            connection.commit();
            return null;
        })).isInstanceOf(InjectedCrashException.class);

        assertThat(calls).containsExactly("commit");
        assertThat(timeline.events())
                .extracting(Timeline.Event::requestId, Timeline.Event::outcome)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(4, "commit"),
                        org.assertj.core.groups.Tuple.tuple(4, "crash AFTER_COMMIT"));
    }

    @Test
    void onlyThePlannedCommitFails() throws SQLException {
        DataSource dataSource = FaultyDataSource.wrap(fakeDataSource(),
                FaultPlan.of(1, 3, List.of(new Fault.Crash(AFTER_COMMIT, 2))), timeline);

        dataSource.getConnection().commit();
        assertThatThrownBy(() -> dataSource.getConnection().commit()).isInstanceOf(InjectedCrashException.class);
        dataSource.getConnection().commit();

        assertThat(calls).containsExactly("commit", "commit", "commit");
    }

    @Test
    void theDriversOwnExceptionsComeThroughUnwrapped() throws SQLException {
        Connection connection = connect(FaultPlan.none());

        assertThatThrownBy(() -> connection.prepareStatement("selec 1"))
                .isExactlyInstanceOf(SQLException.class)
                .hasMessage("syntax error");
    }

    @Test
    void aLongLivedDataSourcePicksUpTheCurrentPlanForEachConnection() throws SQLException {
        java.util.concurrent.atomic.AtomicReference<FaultPlan> current = new java.util.concurrent.atomic.AtomicReference<>(FaultPlan.none());
        DataSource dataSource = FaultyDataSource.wrap(fakeDataSource(), current::get, () -> timeline);

        dataSource.getConnection().commit();
        current.set(FaultPlan.of(1, 1, List.of(new Fault.Crash(AFTER_COMMIT, 1))));

        assertThatThrownBy(() -> dataSource.getConnection().commit()).isInstanceOf(InjectedCrashException.class);
    }
}
