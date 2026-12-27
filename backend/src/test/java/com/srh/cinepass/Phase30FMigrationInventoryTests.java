package com.srh.cinepass;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Static migration inventory checks. Not MySQL runtime validation. */
class Phase30FMigrationInventoryTests {

    private static final Path DIR = Path.of("database", "migrations");

    private String sql(String file) throws IOException {
        return Files.readString(DIR.resolve(file));
    }

    @Test
    void migrationsAreOrderedAndComplete() throws IOException {
        List<String> names = Files.list(DIR)
                .map(path -> path.getFileName().toString())
                .filter(name -> name.endsWith(".sql"))
                .sorted()
                .toList();

        assertThat(names).startsWith(
                "000_core_schema.sql",
                "001_create_tickets.sql",
                "002_payment_recovery_and_webhook_events.sql",
                "003_show_generation_and_lifecycle.sql");
        assertThat(names).endsWith(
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
    }

    @Test
    void automationRunRetentionRepairIsAdditiveAndIdempotent() throws IOException {
        String repair = sql("019_automation_run_retention_columns_repair.sql");

        for (String column : List.of(
                "shows_snapshotted", "shows_deleted", "shows_retention_skipped",
                "movies_snapshotted", "movies_deleted", "movies_retention_skipped")) {
            assertThat(repair).contains("'" + column + "'");
            assertThat(repair).contains("ADD COLUMN " + column + " INT NULL");
        }

        assertThat(repair)
                .contains("INFORMATION_SCHEMA.COLUMNS")
                .contains("TABLE_NAME = 'automation_run'")
                .doesNotContain("DROP", "DELETE", "TRUNCATE", "FOREIGN_KEY_CHECKS");
    }

    @Test
    void baselineCreatesEveryPreviouslyHibernateOnlyTable() throws IOException {
        String baseline = sql("000_core_schema.sql");
        for (String table : List.of(
                "users", "locations", "movie", "theatres", "shows", "seats",
                "bookings", "booking_seats", "theatre_verifications")) {
            assertThat(baseline).contains("CREATE TABLE IF NOT EXISTS " + table);
        }
        assertThat(baseline).contains("uk_bookings_razorpay_order");
        assertThat(baseline).contains("uk_shows_movie_theatre_time");
    }

    @Test
    void additiveMigrationsContainNoDestructiveStatements() throws IOException {
        List<String> names = Files.list(DIR)
                .map(path -> path.getFileName().toString())
                .filter(name -> name.endsWith(".sql"))
                .toList();
        for (String name : names) {
            String content = sql(name).lines()
                    .filter(line -> !line.trim().startsWith("--"))
                    .reduce("", (a, b) -> a + "\n" + b)
                    .toUpperCase();
            assertThat(content).as(name).doesNotContain("DROP TABLE", "TRUNCATE", "DELETE FROM");
        }
    }

    @Test
    void rewardLedgerIndexAndRedemptionUniquenessAreExplicit() throws IOException {
        assertThat(sql("013_reward_ledger_index.sql"))
                .contains("idx_reward_transactions_ref")
                .contains("reference_type, reference_id");
        assertThat(sql("014_reward_redemption_booking_unique.sql"))
                .contains("uk_reward_redemptions_booking")
                .contains("HAVING COUNT(*) > 1");
    }
}
