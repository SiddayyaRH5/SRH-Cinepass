package com.srh.cinepass;

import com.srh.cinepass.entity.AutomationRun;

import jakarta.persistence.Column;
import jakarta.persistence.Table;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Static proof that the AutomationRun entity and the SQL migration inventory
 * describe the same table. These tests do not need a database: they catch the
 * class of drift that produced the production failure
 * "missing column [movies_deleted] in table [automation_run]".
 */
class AutomationRunSchemaTests {

    private static final Path MIGRATIONS = Path.of("database", "migrations");
    private static final Path MANIFEST =
            Path.of("database", "migration-validation", "object-manifest.tsv");

    private static final List<String> RETENTION_COLUMNS = List.of(
            "shows_snapshotted",
            "shows_deleted",
            "shows_retention_skipped",
            "movies_snapshotted",
            "movies_deleted",
            "movies_retention_skipped");

    private static String allMigrationSql() throws IOException {
        StringBuilder sql = new StringBuilder();
        try (var paths = Files.list(MIGRATIONS)) {
            for (Path path : paths
                    .filter(p -> p.getFileName().toString().endsWith(".sql"))
                    .sorted()
                    .toList()) {
                sql.append(Files.readString(path)).append('\n');
            }
        }
        return sql.toString();
    }

    private static Field mappedField(String columnName) {
        for (Field field : AutomationRun.class.getDeclaredFields()) {
            Column column = field.getAnnotation(Column.class);
            if (column != null && column.name().equals(columnName)) {
                return field;
            }
        }
        throw new AssertionError("AutomationRun has no @Column(name = \"" + columnName + "\")");
    }

    @Test
    void entityMapsTheAutomationRunTable() {
        Table table = AutomationRun.class.getAnnotation(Table.class);

        assertThat(table).isNotNull();
        assertThat(table.name()).isEqualTo("automation_run");
    }

    @Test
    void everyMappedColumnIsDefinedByAMigration() throws IOException {
        String sql = allMigrationSql();

        for (Field field : AutomationRun.class.getDeclaredFields()) {
            Column column = field.getAnnotation(Column.class);
            if (column == null) {
                continue;
            }
            assertThat(sql)
                    .as("migration coverage for AutomationRun.%s -> %s",
                            field.getName(), column.name())
                    .contains(column.name());
        }
    }

    @Test
    void retentionCountersAreNullableIntegersInEntityAndRepairMigration() throws IOException {
        String repair = Files.readString(
                MIGRATIONS.resolve("019_automation_run_retention_columns_repair.sql"));
        String manifest = Files.readString(MANIFEST);

        for (String columnName : RETENTION_COLUMNS) {
            Field field = mappedField(columnName);

            assertThat(field.getType())
                    .as("%s must remain an Integer so legacy rows can be NULL", columnName)
                    .isEqualTo(Integer.class);
            assertThat(field.getAnnotation(Column.class).nullable())
                    .as("%s must stay nullable for existing rows", columnName)
                    .isTrue();

            assertThat(repair)
                    .contains("ALTER TABLE automation_run ADD COLUMN "
                            + columnName + " INT NULL");
            assertThat(manifest)
                    .contains("019\tcolumn\tautomation_run\t" + columnName + "\tint\tYES");
        }
    }

    @Test
    void repairMigrationIsAdditiveAndIdempotent() throws IOException {
        String repair = Files.readString(
                MIGRATIONS.resolve("019_automation_run_retention_columns_repair.sql"));

        assertThat(repair)
                .contains("INFORMATION_SCHEMA.COLUMNS")
                .contains("TABLE_SCHEMA = @dbname")
                .contains("TABLE_NAME = 'automation_run'")
                .doesNotContain("DROP TABLE", "DROP COLUMN", "TRUNCATE", "DELETE FROM",
                        "UPDATE ", "FOREIGN_KEY_CHECKS");
    }

    @Test
    void productionJpaValidationRemainsValidate() throws IOException {
        String properties = Files.readString(
                Path.of("src", "main", "resources", "application.properties"));

        assertThat(properties).contains(
                "spring.jpa.hibernate.ddl-auto=${HIBERNATE_DDL_AUTO:validate}");
    }
}
