package com.srh.cinepass.support;

import jakarta.persistence.EntityManagerFactory;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.DefaultTransactionDefinition;

/**
 * Test-only transaction manager that adapts H2's REPEATABLE_READ limitation.
 *
 * <p>Production services declare {@code REPEATABLE_READ}, which MySQL/InnoDB
 * implements with locking reads returning the latest committed row. H2's
 * MVStore REPEATABLE_READ uses a snapshot taken at transaction start instead
 * and reports a false deadlock when a concurrent transaction updates the row
 * before a {@code SELECT ... FOR UPDATE} acquires the lock. Running H2 tests
 * at READ_COMMITTED matches MySQL/InnoDB locking-read semantics for those
 * concurrent-lock tests without changing production annotations or tests.
 * MySQL Testcontainers runs keep their declared REPEATABLE_READ isolation.</p>
 */
@TestConfiguration
public class TestTransactionManagerConfig {

    @Bean(name = "transactionManager")
    @Primary
    public JpaTransactionManager transactionManager(
            Environment environment,
            EntityManagerFactory entityManagerFactory) {
        String url = environment.getProperty("spring.datasource.url", "");
        boolean h2 = url.startsWith("jdbc:h2:");
        return new H2LockingReadCompatibilityTransactionManager(entityManagerFactory, h2);
    }

    private static final class H2LockingReadCompatibilityTransactionManager
            extends JpaTransactionManager {

        private final boolean adaptH2RepeatableRead;

        private H2LockingReadCompatibilityTransactionManager(
                EntityManagerFactory entityManagerFactory,
                boolean adaptH2RepeatableRead) {
            super(entityManagerFactory);
            this.adaptH2RepeatableRead = adaptH2RepeatableRead;
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            TransactionDefinition effective = definition;
            if (adaptH2RepeatableRead
                    && definition.getIsolationLevel()
                            == TransactionDefinition.ISOLATION_REPEATABLE_READ) {
                DefaultTransactionDefinition adjusted =
                        new DefaultTransactionDefinition(definition);
                adjusted.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
                effective = adjusted;
            }
            super.doBegin(transaction, effective);
        }
    }
}
