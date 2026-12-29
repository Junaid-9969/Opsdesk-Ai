package com.opsdesk.common.jdbc;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Runs a piece of database work so that its failure cannot poison the surrounding transaction.
 *
 * <p>PostgreSQL aborts the whole transaction after any failed statement. Spring's {@code PROPAGATION_NESTED} would be the
 * usual answer, but {@code JpaTransactionManager} with Hibernate does not support it, so this uses a plain JDBC
 * savepoint on the connection that the current transaction already holds. Everything done inside {@code work} through
 * {@code JdbcClient} is undone when it throws; the exception is then re-thrown for the caller to log and ignore.
 *
 * <p>Only for work that goes through JDBC. JPA entities changed inside {@code work} are not rolled back.
 */
@Component
public class SavepointRunner {

    private static final Logger log = LoggerFactory.getLogger(SavepointRunner.class);

    private final DataSource dataSource;

    public SavepointRunner(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public <T> T run(Supplier<T> work) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            return work.get(); // autocommit: a failed statement does not affect anything else
        }
        Connection connection = DataSourceUtils.getConnection(dataSource);
        Savepoint savepoint = null;
        try {
            savepoint = connection.setSavepoint();
            T result = work.get();
            connection.releaseSavepoint(savepoint);
            return result;
        } catch (SQLException ex) {
            throw new DataAccessResourceFailureException("Could not use a savepoint", ex);
        } catch (RuntimeException ex) {
            if (savepoint != null) {
                try {
                    connection.rollback(savepoint);
                } catch (SQLException rollbackFailure) {
                    log.warn("Could not roll back to the savepoint: {}", rollbackFailure.getMessage());
                    ex.addSuppressed(rollbackFailure);
                }
            }
            throw ex;
        } finally {
            DataSourceUtils.releaseConnection(connection, dataSource);
        }
    }

    public void run(Runnable work) {
        run(() -> {
            work.run();
            return null;
        });
    }
}
