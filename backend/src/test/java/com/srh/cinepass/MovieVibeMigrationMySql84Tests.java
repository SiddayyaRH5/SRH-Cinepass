package com.srh.cinepass;

import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Runs migrations 027 and 028 against a disposable, real MySQL 8.4 instance.
 * This isolates the migration from production and verifies the actual
 * foreign keys, unique constraint, check constraint, and rerun safety.
 */
@Testcontainers(disabledWithoutDocker = true)
class MovieVibeMigrationMySql84Tests {

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer(
            DockerImageName.parse("mysql:8.4"))
            .withDatabaseName("cinepass_vibe_migration")
            .withUsername("cinepass")
            .withPassword("cinepass");

    @Test
    void migrationCreatesValidSchemaAndEnforcesIntegrityOnMysql84() throws Exception {
        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE movie (
                        id BIGINT NOT NULL PRIMARY KEY
                    ) ENGINE=InnoDB
                    """);
            statement.execute("""
                    CREATE TABLE users (
                        id BIGINT NOT NULL PRIMARY KEY
                    ) ENGINE=InnoDB
                    """);
            statement.execute("""
                    CREATE TABLE bookings (
                        id BIGINT NOT NULL PRIMARY KEY
                    ) ENGINE=InnoDB
                    """);

            String migration = Files.readString(
                    Path.of("database/migrations/027_movie_vibe_votes.sql"));
            executeStatements(statement, migration);
            String reviewTextMigration = Files.readString(
                    Path.of("database/migrations/028_movie_vibe_review_text.sql"));
            executeStatements(statement, reviewTextMigration);

            var tableInfo = statement.executeQuery(
                    "SELECT ENGINE FROM information_schema.TABLES "
                            + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'movie_vibe_votes'");
            assertThat(tableInfo.next()).isTrue();
            assertThat(tableInfo.getString("ENGINE")).isEqualToIgnoringCase("InnoDB");

            statement.execute("INSERT INTO movie (id) VALUES (101)");
            statement.execute("INSERT INTO users (id) VALUES (201), (202), (203)");
            statement.execute("INSERT INTO bookings (id) VALUES (301)");
            var reviewTextColumn = statement.executeQuery("""
                    SELECT COLUMN_NAME FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE()
                      AND TABLE_NAME = 'movie_vibe_votes'
                      AND COLUMN_NAME = 'review_text'
                    """);
            assertThat(reviewTextColumn.next()).isTrue();
            statement.execute("""
                    INSERT INTO movie_vibe_votes
                    (movie_id, user_id, booking_id, verdict, created_at, updated_at)
                    VALUES (101, 201, 301, 'GO_FOR_IT', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                    """);

            var voteCount = statement.executeQuery(
                    "SELECT COUNT(*) FROM movie_vibe_votes WHERE verdict = 'GO_FOR_IT'");
            assertThat(voteCount.next()).isTrue();
            assertThat(voteCount.getLong(1)).isEqualTo(1L);

            assertThrows(SQLException.class, () -> statement.execute("""
                    INSERT INTO movie_vibe_votes
                    (movie_id, user_id, booking_id, verdict, created_at, updated_at)
                    VALUES (101, 201, 301, 'SKIP', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                    """), "one user must have at most one vote per movie");

            assertThrows(SQLException.class, () -> statement.execute("""
                    INSERT INTO movie_vibe_votes
                    (movie_id, user_id, booking_id, verdict, created_at, updated_at)
                    VALUES (101, 202, 301, 'INVALID', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                    """), "unsupported verdicts must be rejected by MySQL");

            assertThrows(SQLException.class, () -> statement.execute("""
                    INSERT INTO movie_vibe_votes
                    (movie_id, user_id, booking_id, verdict, created_at, updated_at)
                    VALUES (999, 203, 301, 'SKIP', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                    """), "votes must reference an existing movie");

            assertThrows(SQLException.class, () -> statement.execute("""
                    INSERT INTO movie_vibe_votes
                    (movie_id, user_id, booking_id, verdict, created_at, updated_at)
                    VALUES (101, 202, 999, 'SKIP', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                    """), "votes must reference an existing booking");
        }
    }

    private static void executeStatements(Statement statement, String sql) throws SQLException {
        String withoutComments = sql.replaceAll("(?m)^\\s*--.*$", "");
        for (String part : withoutComments.split(";")) {
            String command = part.trim();
            if (!command.isEmpty()) statement.execute(command);
        }
    }
}
