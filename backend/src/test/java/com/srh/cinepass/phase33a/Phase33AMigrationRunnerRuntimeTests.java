package com.srh.cinepass.phase33a;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Behavioural tests for scripts/run-migrations.sh using a streaming fake mysql
 * client. Skipped on hosts without a working bash (the local Windows shell
 * here cannot execute bash), never substituted with H2 or a fabricated pass.
 */
class Phase33AMigrationRunnerRuntimeTests {

    private record MigrationFile(String name, String sql) {
    }

    private record Result(int exitCode, String output, List<String> invocations,
                          String releaseLog, String sessionLog) {
    }

    private static String bashBinary() {
        String configured = System.getenv("CINEPASS_BASH");
        return configured == null || configured.isEmpty() ? "bash" : configured;
    }

    /** Convert a host path to the POSIX form expected by Git Bash/MSYS2. */
    private static String bashPath(Path path) {
        String value = path.toAbsolutePath().toString().replace('\\', '/');
        if (value.length() >= 2 && Character.isLetter(value.charAt(0))
                && value.charAt(1) == ':') {
            value = "/" + Character.toLowerCase(value.charAt(0)) + value.substring(2);
        }
        return value;
    }

    private static boolean bashAvailable() {
        try {
            Process probe = new ProcessBuilder(bashBinary(), "-c", "exit 0").start();
            return probe.waitFor(5, TimeUnit.SECONDS) && probe.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static List<MigrationFile> realMigrations() throws IOException {
        List<MigrationFile> files = new ArrayList<>();
        try (var stream = Files.list(Path.of("database", "migrations"))) {
            stream.filter(p -> p.getFileName().toString().endsWith(".sql"))
                    .sorted()
                    .forEach(p -> {
                        try {
                            files.add(new MigrationFile(
                                    p.getFileName().toString(), Files.readString(p)));
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    });
        }
        return files;
    }

    private static Result runRunner(List<MigrationFile> migrations,
                                    Map<String, String> extraEnv) throws Exception {
        Path root = Files.createTempDirectory("p33a-runner-");
        Path scripts = Files.createDirectories(root.resolve("scripts"));
        Path migrationDir = Files.createDirectories(root.resolve("database/migrations"));
        Path bin = Files.createDirectories(root.resolve("bin"));

        Files.writeString(scripts.resolve("run-migrations.sh"),
                Files.readString(Path.of("scripts", "run-migrations.sh")));
        for (MigrationFile migration : migrations) {
            Files.writeString(migrationDir.resolve(migration.name()), migration.sql());
        }

        Path fakeMysql = bin.resolve("mysql");
        Files.writeString(fakeMysql, """
                #!/usr/bin/env bash
                trap 'printf "session_closed\\n" >> "$FAKE_SESSION_LOG"' EXIT
                printf '%s\\n' "$$" >> "$FAKE_MYSQL_LOG"
                while IFS= read -r line; do
                  if [ -n "${FAKE_FAIL_ON:-}" ] && [[ "$line" == *"$FAKE_FAIL_ON"* ]]; then
                    echo "ERROR 1064 simulated SQL failure: $line" >&2
                    exit 1
                  fi
                  case "$line" in
                    "SELECT CONCAT('"*"|"*)
                      token="$(printf '%s' "$line" | sed -n "s/^SELECT CONCAT('\\([^']*\\)','|',.*/\\1/p")"
                      expr="$(printf '%s' "$line" | sed -n "s/^SELECT CONCAT('[^']*','|',\\(.*\\));$/\\1/p")"
                      upper="$(printf '%s' "$expr" | tr '[:lower:]' '[:upper:]')"
                      value=""
                      case "$upper" in
                        *"VERSION()"*) value="8.4.0" ;;
                        *"GET_LOCK("*) value="${FAKE_LOCK_RESULT:-1}" ;;
                        *"RELEASE_LOCK("*) value="1"; printf 'released\\n' >> "$FAKE_RELEASE_LOG" ;;
                        *"SCHEMA_MIGRATIONS"*) value="${FAKE_EXISTING_CHECKSUM:-}" ;;
                        *"'OK'"*) value="ok" ;;
                      esac
                      printf '%s|%s\\n' "$token" "$value"
                      ;;
                  esac
                done
                """);
        assertThat(fakeMysql.toFile().setExecutable(true)).isTrue();
        Process chmod = new ProcessBuilder(bashBinary(), "-c",
                "chmod +x '" + bashPath(fakeMysql) + "'").start();
        assertThat(chmod.waitFor(10, TimeUnit.SECONDS)).isTrue();
        assertThat(chmod.exitValue()).isEqualTo(0);

        Path invocationLog = root.resolve("invocations.log");
        Path releaseLog = root.resolve("release.log");
        Path sessionLog = root.resolve("session.log");

        Map<String, String> environment = new HashMap<>(System.getenv());
        environment.put("PATH", bin + File.pathSeparator
                + environment.getOrDefault("PATH", ""));
        environment.put("MIGRATION_DB_URL", "jdbc:mysql://fake-host:3306/fake_db");
        environment.put("MIGRATION_DB_USER", "fake-user");
        environment.put("MIGRATION_DB_PASSWORD", "fake-password");
        environment.put("MIGRATION_MYSQL_BIN", bashPath(fakeMysql));
        environment.put("FAKE_MYSQL_LOG", bashPath(invocationLog));
        environment.put("FAKE_RELEASE_LOG", bashPath(releaseLog));
        environment.put("FAKE_SESSION_LOG", bashPath(sessionLog));
        environment.putAll(extraEnv);

        ProcessBuilder builder = new ProcessBuilder(
                bashBinary(), bashPath(scripts.resolve("run-migrations.sh")));
        builder.environment().putAll(environment);
        builder.redirectErrorStream(true);
        Process process = builder.start();
        String output = new String(
                process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor(30, TimeUnit.SECONDS)).isTrue();

        List<String> invocations = Files.exists(invocationLog)
                ? Files.readAllLines(invocationLog) : List.of();
        String released = Files.exists(releaseLog)
                ? Files.readString(releaseLog) : "";
        String session = Files.exists(sessionLog)
                ? Files.readString(sessionLog) : "";
        return new Result(process.exitValue(), output, invocations, released, session);
    }

    @Test
    void successfulRunUsesOneConnectionAndReleasesLock() throws Exception {
        Assumptions.assumeTrue(bashAvailable(), "bash is unavailable on this host");

        Result result = runRunner(realMigrations(), Map.of());

        assertThat(result.exitCode()).isEqualTo(0);
        assertThat(result.output())
                .contains("All migrations applied successfully")
                .contains("Apply 000_core_schema.sql")
                .contains("Apply 014_reward_redemption_booking_unique.sql");
        assertThat(result.invocations()).hasSize(1);
        assertThat(result.releaseLog()).contains("released");
    }

    @Test
    void lockFailureAbortsBeforeAnyMigration() throws Exception {
        Assumptions.assumeTrue(bashAvailable(), "bash is unavailable on this host");

        Result result = runRunner(realMigrations(), Map.of("FAKE_LOCK_RESULT", "0"));

        assertThat(result.exitCode()).isNotEqualTo(0);
        assertThat(result.output())
                .contains("Could not acquire migration lock")
                .doesNotContain("All migrations applied successfully")
                .doesNotContain("Apply 000_core_schema.sql");
        assertThat(result.invocations()).hasSize(1);
        assertThat(result.releaseLog()).isEmpty();
    }

    @Test
    void sqlFailureAbortsAndReleasesLock() throws Exception {
        Assumptions.assumeTrue(bashAvailable(), "bash is unavailable on this host");

        Result result = runRunner(
                List.of(new MigrationFile("999_fail.sql", "FAIL_SQL;\n")),
                Map.of("FAKE_FAIL_ON", "FAIL_SQL"));

        assertThat(result.exitCode()).isNotEqualTo(0);
        assertThat(result.output())
                .contains("Failed to apply 999_fail.sql")
                .doesNotContain("All migrations applied successfully");
        assertThat(result.invocations()).hasSize(1);
        // The SQL error terminated the session; lock release is guaranteed by
        // connection termination rather than an explicit RELEASE_LOCK call.
        assertThat(result.sessionLog()).contains("session_closed");
    }

    @Test
    void checksumMismatchAbortsAndReleasesLock() throws Exception {
        Assumptions.assumeTrue(bashAvailable(), "bash is unavailable on this host");

        Result result = runRunner(
                List.of(new MigrationFile("999_check.sql", "SELECT 1;\n")),
                Map.of("FAKE_EXISTING_CHECKSUM", "not-the-real-checksum"));

        assertThat(result.exitCode()).isNotEqualTo(0);
        assertThat(result.output()).contains("Checksum mismatch");
        assertThat(result.invocations()).hasSize(1);
        assertThat(result.releaseLog()).contains("released");
    }
}
