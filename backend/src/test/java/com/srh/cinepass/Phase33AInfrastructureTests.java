package com.srh.cinepass;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Static checks for the Phase 33A migration deployment infrastructure. */
class Phase33AInfrastructureTests {

    private static String read(String... parts) throws IOException {
        Path path = Path.of(parts[0]);
        for (int i = 1; i < parts.length; i++) {
            path = path.resolve(parts[i]);
        }
        return Files.readString(path);
    }

    @Test
    void runtimeImageContainsMigrationScriptsAndSql() throws IOException {
        String docker = read("Dockerfile");

        assertThat(docker)
                .contains("COPY --from=build /app/target/cinepass-0.0.1-SNAPSHOT.jar app.jar")
                .contains("COPY --from=build /app/scripts ./scripts")
                .contains("COPY --from=build /app/database/migrations ./database/migrations")
                .contains("COPY --from=build /app/database/migration-validation ./database/migration-validation");

        // No secrets, build caches or unrelated tree may be copied into runtime.
        String runtimeStage = docker.substring(
                docker.indexOf("FROM eclipse-temurin:21-jre"));
        assertThat(runtimeStage)
                .doesNotContain(".env")
                .doesNotContain("node_modules")
                .doesNotContain("COPY . .");
    }

    @Test
    void allMigrationsArePresentAndOrdered() throws IOException {
        List<String> names = Files.list(Path.of("database", "migrations"))
                .map(p -> p.getFileName().toString())
                .filter(n -> n.endsWith(".sql"))
                .sorted()
                .toList();

        assertThat(names).containsExactly(
                "000_core_schema.sql",
                "001_create_tickets.sql",
                "002_payment_recovery_and_webhook_events.sql",
                "003_show_generation_and_lifecycle.sql",
                "004_movie_lifecycle_and_automation.sql",
                "005_movie_cast_and_trailer.sql",
                "006_recommendations.sql",
                "007_rewards_and_loyalty.sql",
                "008_support_tickets.sql",
                "009_ai_conversations.sql",
                "010_cancellations_and_refunds.sql",
                "011_refund_integrity.sql",
                "012_seat_admissions.sql",
                "013_reward_ledger_index.sql",
                "014_reward_redemption_booking_unique.sql",
                "015_support_ticket_version.sql",
                "016_show_retention_index.sql",
                "017_permanent_retention_snapshots.sql",
                "018_email_otp_verification.sql",
                "019_automation_run_retention_columns_repair.sql",
                "020_audience_reviews.sql",
                "021_user_seat_preferences.sql",
                "022_repair_review_moderation_history.sql",
                "023_repair_user_seat_preferences.sql",
                "024_user_profile_and_account_lifecycle.sql",
                "025_user_social_identities.sql",
                "026_notification_centre.sql",
                "027_movie_vibe_votes.sql",
                "028_movie_vibe_review_text.sql",
                "029_widen_email_otp_registration_hash.sql");

        assertThat(read("database", "migrations", "010_cancellations_and_refunds.sql"))
                .contains("CREATE TABLE IF NOT EXISTS booking_cancellation_units");
        assertThat(read("database", "migrations", "011_refund_integrity.sql"))
                .contains("refundable_amount_paise")
                .contains("version")
                .contains("razorpay_unmatched_refund_events")
                .contains("fk_refund_cancellation_unit");
        assertThat(read("database", "migrations", "012_seat_admissions.sql"))
                .contains("CREATE TABLE IF NOT EXISTS ticket_admissions")
                .contains("fk_ticket_admission_unit");
        assertThat(read("database", "migrations", "013_reward_ledger_index.sql"))
                .contains("idx_reward_transactions_ref");
        assertThat(read("database", "migrations", "014_reward_redemption_booking_unique.sql"))
                .contains("uk_reward_redemptions_booking");
        assertThat(read("database", "migrations", "015_support_ticket_version.sql"))
                .contains("ALTER TABLE support_tickets ADD COLUMN version BIGINT NOT NULL DEFAULT 0")
                .contains("INFORMATION_SCHEMA.COLUMNS")
                .doesNotContain("DROP TABLE", "DELETE FROM", "TRUNCATE");
        assertThat(read("database", "migrations", "016_show_retention_index.sql"))
                .contains("CREATE INDEX idx_shows_show_time_status ON shows (show_time, status)")
                .contains("INFORMATION_SCHEMA.STATISTICS")
                .doesNotContain("DROP TABLE", "DELETE FROM", "TRUNCATE");
        assertThat(read("database", "migrations", "017_permanent_retention_snapshots.sql"))
                .contains("CREATE TABLE IF NOT EXISTS retained_show_snapshots")
                .contains("CREATE TABLE IF NOT EXISTS retained_movie_snapshots")
                .contains("CREATE TABLE IF NOT EXISTS retained_booking_snapshots")
                .contains("CREATE TABLE IF NOT EXISTS retained_ticket_snapshots")
                .contains("CREATE TABLE IF NOT EXISTS retired_movies")
                .contains("ALTER TABLE bookings MODIFY COLUMN show_id BIGINT NULL")
                .contains("ON DELETE SET NULL")
                .doesNotContain("DROP TABLE", "DELETE FROM", "TRUNCATE", "FOREIGN_KEY_CHECKS");
        assertThat(read("database", "migrations", "018_email_otp_verification.sql"))
                .contains("CREATE TABLE IF NOT EXISTS email_otp_challenges")
                .contains("uk_email_otp_email")
                .contains("otp_hash")
                .contains("ALTER TABLE users ADD COLUMN token_version")
                .contains("INFORMATION_SCHEMA.COLUMNS")
                .doesNotContain("DROP TABLE", "DELETE FROM", "TRUNCATE", "FOREIGN_KEY_CHECKS");
        assertThat(read("database", "migrations", "019_automation_run_retention_columns_repair.sql"))
                .contains("ALTER TABLE automation_run ADD COLUMN shows_snapshotted INT NULL")
                .contains("ALTER TABLE automation_run ADD COLUMN shows_deleted INT NULL")
                .contains("ALTER TABLE automation_run ADD COLUMN shows_retention_skipped INT NULL")
                .contains("ALTER TABLE automation_run ADD COLUMN movies_snapshotted INT NULL")
                .contains("ALTER TABLE automation_run ADD COLUMN movies_deleted INT NULL")
                .contains("ALTER TABLE automation_run ADD COLUMN movies_retention_skipped INT NULL")
                .contains("INFORMATION_SCHEMA.COLUMNS")
                .doesNotContain("DROP TABLE", "DELETE FROM", "TRUNCATE", "FOREIGN_KEY_CHECKS");
    }

    @Test
    void runnerUsesOnePersistentConnectionAndSessionScopedLock() throws IOException {
        String runner = read("scripts", "run-migrations.sh");

        assertThat(runner)
                .contains("set -euo pipefail")
                .contains("GET_LOCK(")
                .contains("RELEASE_LOCK(")
                .contains("MIGRATION_LOCK_TIMEOUT")
                .contains("trap cleanup EXIT")
                .contains("Checksum mismatch")
                .contains("\"$MIGRATIONS_DIR\"/*.sql")
                .contains("schema_migrations");

        // Exactly one mysql client process is started for the whole run.
        assertThat(runner.lines().filter(line -> line.contains("\"$MYSQL_BIN\"")).count())
                .isEqualTo(1);
        // No per-statement short-lived connections may remain.
        assertThat(runner).doesNotContain("mysql_exec");
        // --force would keep going after an SQL error.
        assertThat(runner).doesNotContain("--force");
        // Lock acquisition and release both travel over the persistent stdin fd.
        assertThat(runner)
                .contains("session_value \"GET_LOCK(")
                .contains("session_value \"RELEASE_LOCK(")
                .contains(">&3");
    }

    @Test
    void renderConfigsEnforceSchemaBeforeWebStartup() throws IOException {
        String job = read("..", "render-migration.yaml");
        String web = read("..", "render.yaml");
        String gate = read("scripts", "verify-deployment-schema.sh");

        assertThat(job)
                .contains("type: job")
                .contains("name: srh-cinepass-migrations")
                .contains("startCommand: bash ./scripts/run-migrations.sh")
                .contains("MIGRATION_DB_URL")
                .contains("MIGRATION_DB_USER")
                .contains("MIGRATION_DB_PASSWORD")
                .doesNotContain("dependsOn")
                // Jobs use startCommand; preDeployCommand is a web-service field.
                .doesNotContain("preDeployCommand");

        assertThat(web)
                .contains("type: web")
                .contains("name: srh-cinepass")
                .contains("DB_URL")
                .contains("DB_USERNAME")
                .contains("DB_PASSWORD")
                .contains("preDeployCommand: bash ./scripts/verify-deployment-schema.sh")
                .doesNotContain("dependsOn");

        // The pre-deploy gate must prove the complete schema and baseline, and
        // must never execute migrations or DDL from application startup.
        assertThat(gate)
                .contains("gate-complete")
                .contains("reconcile-baseline.sh")
                .contains(" gate")
                .doesNotContain("run-migrations.sh", "ALTER TABLE", "CREATE TABLE", "INSERT INTO");

        // The scripts require --ssl-mode=REQUIRED, which the MariaDB client
        // shipped as Ubuntu's default-mysql-client does not understand.
        assertThat(read("Dockerfile"))
                .contains("apt-get install -y --no-install-recommends mysql-client")
                .doesNotContain("apt-get install -y --no-install-recommends default-mysql-client");
    }

    @Test
    void releaseDocumentationRequiresManualMigrationFirstGate() throws IOException {
        String report = read("..", "PHASE-33A-MIGRATION-INFRASTRUCTURE-REPAIR.md");
        String validation = read("database", "migration-validation", "README.md");

        assertThat(report)
                .contains("migration job must complete successfully before")
                .contains("manual")
                .contains("MIGRATION_DB_URL")
                .contains("DB_URL")
                .contains("same database")
                .doesNotContain("Render automatically gates");

        assertThat(validation)
                .contains("migration job must complete successfully before")
                .contains("same database")
                .contains("MIGRATION_LOCK_TIMEOUT")
                .contains("stop the release");
    }
}
