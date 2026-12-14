package com.srh.cinepass;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Static contract between the JPA entities and the SQL migrations.
 *
 * Hibernate runs with ddl-auto=validate in production, so a missing table or
 * column is a startup failure. Reading the entity sources and the migration
 * files here catches that class of mismatch before it reaches a deployment.
 */
class ReviewSchemaContractTests {

    private static final Path ENTITIES =
            Path.of("src", "main", "java", "com", "srh", "cinepass", "entity");
    private static final Path MIGRATIONS = Path.of("database", "migrations");

    private static final List<String> REVIEW_ENTITIES = List.of(
            "MovieReview.java",
            "MovieReviewVote.java",
            "MovieReviewReport.java",
            "MovieReviewModerationHistory.java",\n            "MovieVibeVote.java");

    private static final List<String> SEAT_PREFERENCE_ENTITIES = List.of(
            "UserSeatPreference.java");

    private static final Pattern TABLE_NAME =
            Pattern.compile("@Table\\s*\\(\\s*name\\s*=\\s*\"([a-z_]+)\"");
    private static final Pattern COLUMN_NAME =
            Pattern.compile("@(?:Column|JoinColumn)\\s*\\([^)]*name\\s*=\\s*\"([a-z_]+)\"");

    @Test
    void everyReviewEntityTableAndNamedColumnExistsInAMigration() throws IOException {
        assertEntitiesCovered(REVIEW_ENTITIES);
    }

    @Test
    void everySeatPreferenceEntityTableAndNamedColumnExistsInAMigration() throws IOException {
        assertEntitiesCovered(SEAT_PREFERENCE_ENTITIES);
    }

    @Test
    void repairMigrationsAreIdempotentAndForwardOnly() throws IOException {
        for (String file : List.of(
                "022_repair_review_moderation_history.sql",
                "023_repair_user_seat_preferences.sql")) {
            String sql = Files.readString(MIGRATIONS.resolve(file))
                    .toUpperCase(Locale.ROOT);

            assertThat(sql).as(file).contains("CREATE TABLE IF NOT EXISTS");
            assertThat(sql).as(file).contains("INFORMATION_SCHEMA");
            assertThat(sql).as(file)
                    .doesNotContainPattern("(?m)^\\s*(DROP|TRUNCATE|DELETE|UPDATE)\\b");
        }
    }

    @Test
    void runnerAppliesTheRepairAfterEarlierMigrationsAndRecordsHistoryOnlyAfterSql()
            throws IOException {
        String runner = Files.readString(Path.of("scripts", "run-migrations.sh"));

        // Every *.sql file is discovered in sorted (zero-padded) order...
        assertThat(runner).contains("for file in \"$MIGRATIONS_DIR\"/*.sql");
        // ...and a file is skipped only when that file's own history row exists,
        // so a repair still runs when earlier migrations are already applied.
        assertThat(runner).contains("if [ -n \"$existing\" ]");
        // History is written only after the SQL file executed successfully.
        int executed = runner.indexOf("session_exec_file \"$file\"");
        int recorded = runner.indexOf("INSERT INTO schema_migrations");
        assertThat(executed).isGreaterThanOrEqualTo(0);
        assertThat(recorded).isGreaterThan(executed);

        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            List<String> ordered = files
                    .map(path -> path.getFileName().toString())
                    .filter(name -> name.endsWith(".sql"))
                    .sorted()
                    .toList();
            assertThat(ordered).containsSubsequence(
                    "020_audience_reviews.sql",
                    "021_user_seat_preferences.sql",
                    "022_repair_review_moderation_history.sql",
                    "023_repair_user_seat_preferences.sql");
        }
    }

    private void assertEntitiesCovered(List<String> entityNames) throws IOException {
        String allSql = migrationSql().toLowerCase(Locale.ROOT);

        for (String entityName : entityNames) {
            String source = Files.readString(ENTITIES.resolve(entityName));

            Matcher table = TABLE_NAME.matcher(source);
            assertThat(table.find())
                    .as("@Table name declared in %s", entityName)
                    .isTrue();
            String tableName = table.group(1);

            assertThat(allSql)
                    .as("a migration creates %s", tableName)
                    .contains("create table if not exists " + tableName);

            Matcher column = COLUMN_NAME.matcher(source);
            while (column.find()) {
                assertThat(allSql)
                        .as("%s.%s is created by a migration", tableName, column.group(1))
                        .contains(column.group(1));
            }
        }
    }

    private String migrationSql() throws IOException {
        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            return files
                    .filter(path -> path.getFileName().toString().endsWith(".sql"))
                    .sorted()
                    .map(path -> {
                        try {
                            return Files.readString(path);
                        } catch (IOException error) {
                            throw new UncheckedIOException(error);
                        }
                    })
                    .collect(Collectors.joining("\n"));
        }
    }
}
