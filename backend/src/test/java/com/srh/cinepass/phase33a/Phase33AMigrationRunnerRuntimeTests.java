package com.srh.cinepass.phase33a;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Behavioural tests for scripts/run-migrations.sh using a streaming fake mysql
 * client. The shell is resolved by {@link BashEnvironment}, which probes for a
 * real POSIX bash that shares the host filesystem instead of trusting whichever
 * {@code bash} happens to be first on {@code PATH}: WSL (a real Linux kernel)
 * or Git Bash on Windows, {@code /bin/bash} on Linux. The script is copied with
 * Unix line endings, exactly as a Linux checkout has it. When no usable bash
 * exists the tests are skipped; they are never substituted with H2 or a
 * fabricated pass.
 */
class Phase33AMigrationRunnerRuntimeTests {

    private static final Duration CHMOD_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration RUNNER_TIMEOUT = Duration.ofSeconds(60);

    private static final Optional<BashEnvironment> BASH = BashEnvironment.locate();

    private record MigrationFile(String name, String sql) {
    }

    private record Result(int exitCode, String output, List<String> invocations,
                          String releaseLog, String sessionLog) {
    }

    private static boolean bashAvailable() {
        return BASH.isPresent();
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
        BashEnvironment shell = BASH.orElseThrow();

        try (BashEnvironment.Workspace workspace = BashEnvironment.Workspace.create("p33a-runner-")) {
            return runRunner(shell, workspace, migrations, extraEnv);
        }
    }

    private static Result runRunner(BashEnvironment shell,
                                    BashEnvironment.Workspace workspace,
                                    List<MigrationFile> migrations,
                                    Map<String, String> extraEnv) throws Exception {
        Path root = workspace.root();
        Path scripts = Files.createDirectories(root.resolve("scripts"));
        Path migrationDir = Files.createDirectories(root.resolve("database/migrations"));
        Path bin = Files.createDirectories(root.resolve("bin"));
        Path tmp = Files.createDirectories(root.resolve("tmp"));

        shell.copyScriptWithUnixLineEndings(
                Path.of("scripts", "run-migrations.sh"),
                scripts.resolve("run-migrations.sh"));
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
        BashEnvironment.ExecutionResult chmod = shell.run(
                        "chmod +x " + BashEnvironment.quote(shell.toShellPath(fakeMysql)),
                        CHMOD_TIMEOUT)
                .orElseThrow();
        assertThat(chmod.timedOut()).isFalse();
        assertThat(chmod.exitCode()).isEqualTo(0);

        Path invocationLog = root.resolve("invocations.log");
        Path releaseLog = root.resolve("release.log");
        Path sessionLog = root.resolve("session.log");

        Map<String, String> environment = new java.util.HashMap<>(
                shell.environment(bin, tmp));
        environment.put("MIGRATION_DB_URL", "jdbc:mysql://fake-host:3306/fake_db");
        environment.put("MIGRATION_DB_USER", "fake-user");
        environment.put("MIGRATION_DB_PASSWORD", "fake-password");
        environment.put("MIGRATION_MYSQL_BIN", shell.toShellPath(fakeMysql));
        environment.put("FAKE_MYSQL_LOG", shell.toShellPath(invocationLog));
        environment.put("FAKE_RELEASE_LOG", shell.toShellPath(releaseLog));
        environment.put("FAKE_SESSION_LOG", shell.toShellPath(sessionLog));
        environment.putAll(extraEnv);

        BashEnvironment.ExecutionResult run = shell.runScript(
                scripts.resolve("run-migrations.sh"), environment, RUNNER_TIMEOUT);
        assertThat(run.timedOut()).isFalse();

        List<String> invocations = Files.exists(invocationLog)
                ? Files.readAllLines(invocationLog) : List.of();
        String released = Files.exists(releaseLog)
                ? Files.readString(releaseLog) : "";
        String session = Files.exists(sessionLog)
                ? Files.readString(sessionLog) : "";
        return new Result(run.exitCode(), run.output(), invocations, released, session);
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
