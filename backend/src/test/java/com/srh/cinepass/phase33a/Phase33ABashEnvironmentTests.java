package com.srh.cinepass.phase33a;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression tests for the cross-platform bash selection and process
 * execution used by the migration-runner tests.
 *
 * <p>These cover the failure mode that made four Phase33A tests fail on
 * Windows: {@code PATH} pointed at WSL bash, the shell probe succeeded, but
 * every translated MSYS path ({@code /c/...}) was invisible to WSL, so
 * {@code chmod +x} exited 1. They also cover the operational edges the
 * runner depends on: non-zero exits, output capture, timeouts, child-process
 * termination, unreadable script targets and temp-directory cleanup.</p>
 */
class Phase33ABashEnvironmentTests {

    private static final Optional<BashEnvironment> BASH = BashEnvironment.locate();

    @Test
    void resolvesAPosixShellThatSeesTheHostFileSystem() throws Exception {
        Assumptions.assumeTrue(BASH.isPresent(), "no usable POSIX bash on this host");

        BashEnvironment shell = BASH.orElseThrow();

        try (BashEnvironment.Workspace workspace =
                     BashEnvironment.Workspace.create("p33a-shell-")) {

            Path script = workspace.resolve("probe.sh");
            Files.writeString(script, """
                    #!/usr/bin/env bash
                    printf 'cwd=%s\\n' "$(pwd)"
                    printf 'user=%s\\n' "$USER"
                    """);

            BashEnvironment.ExecutionResult result =
                    shell.runScript(script, Map.of(), Duration.ofSeconds(10));

            assertThat(result.timedOut()).isFalse();
            assertThat(result.exitCode()).isZero();
            assertThat(result.output())
                    .startsWith("cwd=/")
                    .contains("user=");
        }
    }

    @Test
    void translatedPathsAreVisibleToTheSelectedShell() throws Exception {
        Assumptions.assumeTrue(BASH.isPresent(), "no usable POSIX bash on this host");

        BashEnvironment shell = BASH.orElseThrow();

        try (BashEnvironment.Workspace workspace =
                     BashEnvironment.Workspace.create("p33a-paths-")) {

            Path directory = Files.createDirectories(
                    workspace.resolve("directory with spaces"));
            Path file = directory.resolve("payload with spaces.txt");
            Files.writeString(file, "visible");

            String mapped = shell.toShellPath(file);

            if (isWindows()) {
                assertThat(mapped)
                        .startsWith("/")
                        .doesNotContain("\\")
                        .doesNotContain(":");
            }

            BashEnvironment.ExecutionResult result = shell.run(
                            "test -f " + BashEnvironment.quote(mapped)
                                    + " && cat " + BashEnvironment.quote(mapped),
                            Duration.ofSeconds(10))
                    .orElseThrow();

            assertThat(result.timedOut()).isFalse();
            assertThat(result.exitCode()).isZero();
            assertThat(result.output()).contains("visible");
        }
    }

    @Test
    void explicitShellOverrideIsHonoured() {
        Assumptions.assumeTrue(BASH.isPresent(), "no usable POSIX bash on this host");

        BashEnvironment shell = BASH.orElseThrow();

        Optional<BashEnvironment> configured =
                BashEnvironment.locate(shell.executable());

        assertThat(configured).isPresent();
        assertThat(configured.orElseThrow().executable())
                .isEqualTo(shell.executable());
    }

    @Test
    void unresolvableShellIsReportedAsUnavailableInsteadOfFailingHard() {
        String missing = "cinepass-no-such-bash-" + UUID.randomUUID();

        assertThat(BashEnvironment.locate(missing)).isEmpty();
    }

    @Test
    void nonZeroExitCodesAndBothOutputChannelsAreCaptured() throws Exception {
        Assumptions.assumeTrue(BASH.isPresent(), "no usable POSIX bash on this host");

        BashEnvironment shell = BASH.orElseThrow();

        try (BashEnvironment.Workspace workspace =
                     BashEnvironment.Workspace.create("p33a-exit-")) {

            Path script = workspace.resolve("fails.sh");
            Files.writeString(script, """
                    #!/usr/bin/env bash
                    echo to-stdout
                    echo to-stderr >&2
                    exit 7
                    """);

            BashEnvironment.ExecutionResult result =
                    shell.runScript(script, Map.of(), Duration.ofSeconds(10));

            assertThat(result.timedOut()).isFalse();
            assertThat(result.exitCode()).isEqualTo(7);
            assertThat(result.output())
                    .contains("to-stdout")
                    .contains("to-stderr");
        }
    }

    @Test
    void aTimedOutRunIsKilledTogetherWithItsChildren() throws Exception {
        Assumptions.assumeTrue(BASH.isPresent(), "no usable POSIX bash on this host");

        BashEnvironment shell = BASH.orElseThrow();

        try (BashEnvironment.Workspace workspace =
                     BashEnvironment.Workspace.create("p33a-timeout-")) {

            Path heartbeat = workspace.resolve("heartbeat.log");
            Path script = workspace.resolve("hangs.sh");
            Files.writeString(script, """
                    #!/usr/bin/env bash
                    while true; do
                      printf 'beat' >> "$CINEPASS_HEARTBEAT"
                      sleep 0.2
                    done &
                    sleep 120
                    echo never-reached
                    """);

            long startedAt = System.nanoTime();
            BashEnvironment.ExecutionResult result = shell.runScript(
                    script,
                    Map.of("CINEPASS_HEARTBEAT", shell.toShellPath(heartbeat)),
                    Duration.ofSeconds(2));
            long elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000;

            assertThat(result.timedOut()).isTrue();
            assertThat(result.output()).doesNotContain("never-reached");
            assertThat(result.exitCode()).isNotZero();
            assertThat(elapsedMillis).isLessThan(30_000);
            assertThat(result.survivingDescendants()).isEmpty();

            // The background child must be dead too: a surviving writer would
            // keep appending to the heartbeat file.
            long heartbeatsAfterKill = Files.size(heartbeat);
            assertThat(heartbeatsAfterKill).isPositive();

            Thread.sleep(1_500);

            assertThat(Files.size(heartbeat))
                    .as("a timed-out run must not leave a child process writing")
                    .isEqualTo(heartbeatsAfterKill);
        }
    }

    @Test
    void tempWorkspacesAreRemovedEvenWhenAScriptFails() throws Exception {
        Assumptions.assumeTrue(BASH.isPresent(), "no usable POSIX bash on this host");

        BashEnvironment shell = BASH.orElseThrow();
        Path root;

        try (BashEnvironment.Workspace workspace =
                     BashEnvironment.Workspace.create("p33a-cleanup-")) {

            root = workspace.root();
            Path script = workspace.resolve("boom.sh");
            Files.writeString(script, "#!/usr/bin/env bash\nexit 3\n");

            BashEnvironment.ExecutionResult result =
                    shell.runScript(script, Map.of(), Duration.ofSeconds(10));

            assertThat(result.exitCode()).isEqualTo(3);
            assertThat(Files.exists(script)).isTrue();
        }

        assertThat(Files.exists(root)).isFalse();
    }

    @Test
    void aScriptWithoutTheExecutableBitStillRunsThroughTheShell() throws Exception {
        Assumptions.assumeTrue(BASH.isPresent(), "no usable POSIX bash on this host");

        BashEnvironment shell = BASH.orElseThrow();

        try (BashEnvironment.Workspace workspace =
                     BashEnvironment.Workspace.create("p33a-mode-")) {

            // Deliberately not chmod-ed: both the migration runner and these
            // tests invoke scripts as `bash <script>`, which only needs read
            // access. This documents why Windows hosts do not break.
            Path script = workspace.resolve("readable-only.sh");
            Files.writeString(script, """
                    #!/usr/bin/env bash
                    echo ran-through-shell
                    """);

            BashEnvironment.ExecutionResult result =
                    shell.runScript(script, Map.of(), Duration.ofSeconds(10));

            assertThat(result.timedOut()).isFalse();
            assertThat(result.exitCode()).isZero();
            assertThat(result.output()).contains("ran-through-shell");
        }
    }

    @Test
    void aScriptTargetThatCannotBeReadFailsWithANonZeroExit() throws Exception {
        Assumptions.assumeTrue(BASH.isPresent(), "no usable POSIX bash on this host");

        BashEnvironment shell = BASH.orElseThrow();

        try (BashEnvironment.Workspace workspace =
                     BashEnvironment.Workspace.create("p33a-unreadable-")) {

            // A directory can never be read as a script. bash must report the
            // error and exit non-zero instead of pretending success.
            Path directory = Files.createDirectories(workspace.resolve("not-a-script"));

            BashEnvironment.ExecutionResult result =
                    shell.runScript(directory, Map.of(), Duration.ofSeconds(10));

            assertThat(result.timedOut()).isFalse();
            assertThat(result.exitCode()).isNotZero();
            assertThat(result.output()).isNotBlank();
        }
    }

    @Test
    void aMissingScriptFailsWithANonZeroExit() throws Exception {
        Assumptions.assumeTrue(BASH.isPresent(), "no usable POSIX bash on this host");

        BashEnvironment shell = BASH.orElseThrow();

        try (BashEnvironment.Workspace workspace =
                     BashEnvironment.Workspace.create("p33a-missing-")) {

            Path missing = workspace.resolve("does-not-exist.sh");

            BashEnvironment.ExecutionResult result =
                    shell.runScript(missing, Map.of(), Duration.ofSeconds(10));

            assertThat(result.timedOut()).isFalse();
            assertThat(result.exitCode()).isNotZero();
            assertThat(result.output()).isNotBlank();
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "")
                .toLowerCase(Locale.ROOT)
                .contains("win");
    }
}
