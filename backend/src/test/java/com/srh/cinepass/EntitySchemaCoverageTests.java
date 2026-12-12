package com.srh.cinepass;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Whole-model contract between the JPA entities and the SQL migrations.
 *
 * <p>Hibernate runs with {@code ddl-auto=validate} in production, so any entity
 * whose table or column is not created by a migration is a startup failure.
 * This test audits every {@code @Entity}: its {@code @Table} (or the default
 * snake_case name), every explicitly named {@code @Column}/{@code @JoinColumn},
 * and the element-collection tables declared beside them.</p>
 */
class EntitySchemaCoverageTests {

    private static final Path ENTITIES =
            Path.of("src", "main", "java", "com", "srh", "cinepass", "entity");
    private static final Path MIGRATIONS = Path.of("database", "migrations");

    private static final Pattern TABLE =
            Pattern.compile("@Table\\s*\\([^)]*?name\\s*=\\s*\"([a-z_]+)\"", Pattern.DOTALL);
    private static final Pattern COLLECTION_TABLE =
            Pattern.compile("@(?:CollectionTable|JoinTable)\\s*\\([^)]*?name\\s*=\\s*\"([a-z_]+)\"",
                    Pattern.DOTALL);
    private static final Pattern COLUMN =
            Pattern.compile("@(?:Column|JoinColumn)\\s*\\([^)]*?name\\s*=\\s*\"([a-z_]+)\"",
                    Pattern.DOTALL);

    @Test
    void everyEntityTableIsCreatedByAMigration() throws IOException {
        String allSql = migrationSql();
        List<String> problems = new ArrayList<>();

        for (Path entity : entityFiles()) {
            String table = tableName(entity);
            if (!Pattern.compile("(?i)create\\s+table\\s+(if\\s+not\\s+exists\\s+)?`?"
                    + Pattern.quote(table) + "`?\\b").matcher(allSql).find()) {
                problems.add(entity.getFileName() + " -> " + table);
            }
        }

        assertThat(problems)
                .as("entity tables without a CREATE TABLE migration")
                .isEmpty();
    }

    @Test
    void everyExplicitlyNamedColumnBelongsToAMigratedTable() throws IOException {
        List<String> statements = migrationStatements();
        List<String> problems = new ArrayList<>();

        for (Path entity : entityFiles()) {
            String source = stripJavaComments(Files.readString(entity));

            Set<String> tables = new LinkedHashSet<>();
            tables.add(tableName(entity));
            Matcher collection = COLLECTION_TABLE.matcher(source);
            while (collection.find()) tables.add(collection.group(1));

            String scope = statements.stream()
                    .filter(statement -> tables.stream().anyMatch(table ->
                            Pattern.compile("(?i)(create\\s+table\\s+(if\\s+not\\s+exists\\s+)?"
                                    + "|alter\\s+table\\s+)`?" + Pattern.quote(table) + "`?\\b")
                                    .matcher(statement).find()))
                    .collect(Collectors.joining("\n"));

            Matcher column = COLUMN.matcher(source);
            while (column.find()) {
                String name = column.group(1);
                if (!Pattern.compile("(?i)\\b" + Pattern.quote(name) + "\\b")
                        .matcher(scope).find()) {
                    problems.add(entity.getFileName() + " -> " + tables + "." + name);
                }
            }
        }

        assertThat(problems)
                .as("mapped columns not present in their table's migration SQL")
                .isEmpty();
    }

    private List<Path> entityFiles() throws IOException {
        try (Stream<Path> files = Files.list(ENTITIES)) {
            return files
                    .filter(path -> path.getFileName().toString().endsWith(".java"))
                    .filter(path -> {
                        try {
                            return Files.readString(path).contains("@Entity");
                        } catch (IOException error) {
                            throw new UncheckedIOException(error);
                        }
                    })
                    .sorted()
                    .toList();
        }
    }

    private String tableName(Path entity) throws IOException {
        String source = stripJavaComments(Files.readString(entity));
        Matcher table = TABLE.matcher(source);
        if (table.find()) return table.group(1);

        String simpleName = entity.getFileName().toString().replace(".java", "");
        return simpleName.replaceAll("([a-z0-9])([A-Z])", "$1_$2")
                .toLowerCase(Locale.ROOT);
    }

    private String migrationSql() throws IOException {
        return String.join("\n", migrationStatements());
    }

    private List<String> migrationStatements() throws IOException {
        List<String> statements = new ArrayList<>();
        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            List<Path> ordered = files
                    .filter(path -> path.getFileName().toString().endsWith(".sql"))
                    .sorted()
                    .toList();
            for (Path path : ordered) {
                String sql = stripSqlComments(Files.readString(path));
                for (String statement : sql.split(";")) {
                    if (!statement.isBlank()) statements.add(statement.trim());
                }
            }
        }
        return statements;
    }

    private String stripSqlComments(String sql) {
        return sql.replaceAll("(?m)--.*$", "")
                .replaceAll("(?s)/\\*.*?\\*/", "");
    }

    private String stripJavaComments(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//.*$", "");
    }
}
