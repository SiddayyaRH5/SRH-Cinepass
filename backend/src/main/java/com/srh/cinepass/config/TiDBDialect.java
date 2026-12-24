package com.srh.cinepass.config;

import org.hibernate.dialect.MySQLDialect;

/**
 * Hibernate dialect adjustments for TiDB Cloud.
 *
 * TiDB implements MySQL-compatible row-level locking using
 * {@code SELECT ... FOR UPDATE}, but it does not support MySQL's
 * alias-scoped {@code FOR UPDATE OF alias} clause. Hibernate's stock
 * MySQLDialect advertises alias-lock support, so JPA pessimistic locks
 * otherwise generate SQL that TiDB parses incorrectly (for example,
 * treating the Hibernate alias as a table name).
 *
 * Keep the MySQL dialect for all other SQL behavior and disable only
 * alias-scoped locking. Hibernate then emits the TiDB-compatible
 * unqualified {@code FOR UPDATE} clause while retaining database row locks.
 */
public class TiDBDialect extends MySQLDialect {

    @Override
    protected boolean supportsAliasLocks() {
        return false;
    }
}
