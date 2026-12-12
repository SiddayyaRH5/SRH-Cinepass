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
 * Static contract between the JPA review entities and the SQL migrations.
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
            "MovieReviewModerationHistory.java");

    private static final Pattern TABLE_NAME =
            Pattern.compile("@Table\\s*\\(\\s*name\\s*=\\s*\"([a-z_]+)\"");
    private static final Pattern COLUMN_NAME =
            Pattern.compile("@(?:Column|JoinColumn)\\s*\\([^)]*name\\s*=\\s*\"([a-z_]+)\"");

    @Test
    void everyReviewEntityTableAndNamedColumnExistsInAMigration() throws IOException {
        String allSql = migrationSql().toLowerCase(Locale.ROOT);

        for (String entityName : REVIEW_ENTITIES) {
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

    @Test
    void moderationHistoryRepairMigrationIsIdempotentAndForwardOnly() throws IOException {
        String sql = Files.readString(
                        MIGRATIONS.resolve("022_repair_review_moderation_history.sql"))
                .toUpperCase(Locale.ROOT);

        assertThat(sql).contains("CREATE TABLE IF NOT EXISTS MOVIE_REVIEW_MODERATION_HISTORY");
        assertThat(sql).contains("INFORMATION_SCHEMA");
        assertThat(sql).doesNotContainPattern("(?m)^\\s*(DROP|TRUNCATE|DELETE|UPDATE)\\b");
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
