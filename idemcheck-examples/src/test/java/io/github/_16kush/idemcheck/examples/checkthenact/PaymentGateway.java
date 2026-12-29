package io.github._16kush.idemcheck.examples.checkthenact;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A stand-in for an external payment provider. Each charge commits in its own transaction, so,
 * like a real card charge, it stays when the caller's transaction rolls back.
 */
@Component
public class PaymentGateway {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate ownTransaction;

    PaymentGateway(JdbcTemplate jdbc, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.ownTransaction = new TransactionTemplate(transactions);
        this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void charge(String client, String key) {
        ownTransaction.executeWithoutResult(status -> jdbc.update(
                "insert into gateway_charge (client_id, idempotency_key) values (?, ?)", client, key));
    }
}
