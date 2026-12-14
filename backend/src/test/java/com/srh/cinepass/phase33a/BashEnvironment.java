package com.srh.cinepass.phase33a;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Cross-platform discovery and execution of a real POSIX bash for the
 * {@code backend/scripts} shell scripts.
 *
 * <p>Windows hosts can expose more than one {@code bash}:
 * <ul>
 *   <li>WSL ({@code C:\Windows\System32\bash.exe}), a real Linux kernel with
 *       real FIFOs; it sees {@code C:\work\file} as
 *       {@code /mnt/host/c/work/file} (the drive mount point depends on the
 *       distro's {@code automount.root});</li>
 *   <li>Git for Windows bash, which shares the Windows filesystem and sees
 *       {@code C:\work\file} as {@code /c/work/file}, but emulates FIFOs on
 *       top of Windows named pipes, which is slow and can deadlock the
 *       migration runner;</li>
 *   <li>a {@code bash} shim on {@code PATH} that is not a POSIX shell at
 *       all.</li>
 * </ul>
 *
 * <p>Nothing here replaces the scripts or weakens the assertions: the tests
 * still execute the real {@code run-migrations.sh} against a streaming fake
 * mysql client. This class only makes shell selection, path translation,
 * output capture, timeouts and temp-directory cleanup deterministic, and it
 * refuses to use a shell that cannot prove it (a) has the required POSIX
 * tools, (b) sees host files through its own path mapping, (c) can
 * {@code chmod +x} a file, and (d) can carry a request/response round trip
 * over a FIFO pair, which is exactly what the migration runner does.</p>
 */
final class BashEnvironment {

    /** Bash dialect used to translate host paths. */
    enum Flavor {
        /** Native Linux/macOS bash; host paths are used verbatim. */
        POSIX,
        /** Git for Windows / Cygwin: {@code C:\a b} is {@code /c/a b}. */
        MSYS,
        /** WSL: {@code C:\a b} is {@code <mount>/c/a b}. */
        WSL
    }

    /** Upper bound for the one-off discovery probes. */
    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(20);

    /** Safety valve for the FIFO probe so a deadlocking shell is rejected. */
    private static final Duration FIFO_PROBE_TIMEOUT = Duration.ofSeconds(15);

    /** Tools the migration runner relies on. */
    private static final List<String> REQUIRED_TOOLS = List.of(
            "mktemp", "mkfifo", "sha256sum", "sed", "tail", "chmod", "cat",
            "basename", "cut", "tr", "rm");

    private static final String FALLBACK_PATH = "/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin";

    private final Path executable;
    private final Flavor flavor;
    private final Map<String, String> drivePrefixes = new LinkedHashMap<>();
    private volatile String shellPath;

    private BashEnvironment(Path executable, Flavor flavor) {
        this.executable = executable;
        this.flavor = flavor;
    }

    // ------------------------------------------------------------------
    // Discovery
    // ------------------------------------------------------------------

    /** Resolves the shell, honouring an explicit {@code CINEPASS_BASH} override. */
    static Optional<BashEnvironment> locate() {
        return locate(System.getenv("CINEPASS_BASH"));
    }

    /**
     * Resolves the shell. A blank/absent {@code configured} value means
     * automatic detection; a non-blank value is used exclusively, so a broken
     * override is reported instead of being silently replaced.
     */
    static Optional<BashEnvironment> locate(String configured) {
        if (configured != null && !configured.isBlank()) {
            return resolve(configured.trim()).flatMap(BashEnvironment::probe);
        }

        for (Path candidate : candidates()) {
            Optional<BashEnvironment> environment = probe(candidate);
            if (environment.isPresent()) {
                return environment;
            }
        }
        return Optional.empty();
    }

    private static List<Path> candidates() {
        Set<Path> candidates = new LinkedHashSet<>();

        if (isWindows()) {
            // WSL first: it runs the scripts on a real Linux kernel with real
            // FIFOs, so it exercises the same code path as production and is
            // not subject to MSYS FIFO emulation deadlocks.
            Path systemBash = Path.of("C:\\Windows\\System32\\bash.exe");
            if (Files.isRegularFile(systemBash)) {
                candidates.add(systemBash);
            }
            addGitForWindowsCandidates(candidates);
        }

        candidates.addAll(which("bash"));
        candidates.add(Path.of("/bin/bash"));
        candidates.add(Path.of("/usr/bin/bash"));

        return List.copyOf(candidates);
    }

    private static void addGitForWindowsCandidates(Set<Path> candidates) {
        List<Path> gitExecutables = new ArrayList<>(which("git"));

        runQuietly(Path.of("git"), List.of("--exec-path"), PROBE_TIMEOUT)
                .map(result -> result.output().strip())
                .filter(value -> !value.isEmpty())
                .flatMap(BashEnvironment::toPath)
                .ifPresent(gitExecutables::add);

        for (Path git : gitExecutables) {
            Path directory = Files.isDirectory(git) ? git : git.getParent();
            for (int depth = 0; directory != null && depth < 5; depth++) {
                candidates.add(directory.resolve("bin").resolve("bash.exe"));
                candidates.add(directory.resolve("usr").resolve("bin").resolve("bash.exe"));
                directory = directory.getParent();
            }
        }

        candidates.add(Path.of("C:\\Program Files\\Git\\bin\\bash.exe"));
        candidates.add(Path.of("C:\\Program Files (x86)\\Git\\bin\\bash.exe"));
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData != null && !localAppData.isBlank()) {
            toPath(localAppData)
                    .map(path -> path.resolve("Programs").resolve("Git").resolve("bin").resolve("bash.exe"))
                    .ifPresent(candidates::add);
        }
    }

    private static Optional<BashEnvironment> probe(Path executable) {
        try {
            if (!Files.isRegularFile(executable)) {
                return Optional.empty();
            }
            if (!isWindows() && !Files.isExecutable(executable)) {
                return Optional.empty();
            }

            Path absolute = executable.toAbsolutePath().normalize();
            Optional<Flavor> flavor = detectFlavor(absolute);
            if (flavor.isEmpty()) {
                return Optional.empty();
            }

            BashEnvironment environment = new BashEnvironment(absolute, flavor.get());
            if (!environment.runsPosixTools()) {
                return Optional.empty();
            }
            if (!environment.seesHostFileSystem()) {
                return Optional.empty();
            }
            if (!environment.canChmodAndExecute()) {
                return Optional.empty();
            }
            if (!environment.canUseFifos()) {
                return Optional.empty();
            }
            environment.shellPath = environment.capturePath();
            return Optional.of(environment);
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    private static Optional<Flavor> detectFlavor(Path executable) {
        return runQuietly(executable, List.of("-c", "uname -s"), PROBE_TIMEOUT)
                .filter(result -> !result.timedOut() && result.exitCode() == 0)
                .map(ExecutionResult::output)
                .map(String::strip)
                .filter(name -> !name.isEmpty())
                .map(name -> {
                    String upper = name.toUpperCase(Locale.ROOT);
                    if (!isWindows()) {
                        return Flavor.POSIX;
                    }
                    if (upper.contains("LINUX")) {
                        return Flavor.WSL;
                    }
                    return Flavor.MSYS;
                });
    }

    private static Optional<Path> resolve(String candidate) {
        Optional<Path> direct = toPath(candidate);
        if (direct.isPresent() && Files.isRegularFile(direct.get())) {
            return direct.map(path -> path.toAbsolutePath().normalize());
        }
        return which(candidate).stream().findFirst();
    }

    private static Optional<Path> toPath(String value) {
        try {
            return Optional.of(Path.of(value));
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    /**
     * Locates a command on {@code PATH} (and through {@code where.exe} on
     * Windows). Output that is not a real path — for example
     * {@code where.exe}'s "INFO: Could not find files …" message, which is
     * printed on stdout — is ignored rather than parsed as a path.
     */
    static List<Path> which(String command) {
        List<Path> matches = new ArrayList<>();

        if (isWindows()) {
            runQuietly(Path.of("where.exe"), List.of(command), PROBE_TIMEOUT)
                    .ifPresent(result -> result.output().lines()
                            .map(String::strip)
                            .filter(line -> line.matches("^[A-Za-z]:[\\\\/].*"))
                            .forEach(line -> toPath(line)
                                    .filter(Files::isRegularFile)
                                    .filter(path -> !matches.contains(path))
                                    .ifPresent(matches::add)));
        }

        String path = System.getenv("PATH");
        if (path != null) {
            for (String entry : path.split(java.io.File.pathSeparator)) {
                if (entry.isBlank()) {
                    continue;
                }
                Optional<Path> directory = toPath(entry);
                if (directory.isEmpty()) {
                    continue;
                }
                for (String name : new String[]{command, command + ".exe"}) {
                    Path file = directory.get().resolve(name);
                    if (Files.isRegularFile(file) && !matches.contains(file)) {
                        matches.add(file);
                    }
                }
            }
        }

        return matches;
    }

    // ------------------------------------------------------------------
    // Shell behaviour probes
    // ------------------------------------------------------------------

    private boolean runsPosixTools() {
        String probe = String.join(" && ", REQUIRED_TOOLS.stream()
                .map(tool -> "command -v " + tool + " >/dev/null 2>&1")
                .toList());
        return run(probe, PROBE_TIMEOUT)
                .map(result -> !result.timedOut() && result.exitCode() == 0)
                .orElse(false);
    }

    /**
     * Confirms the shell shares the host filesystem view this class assumes:
     * a file created by the JVM must be visible through the translated path.
     */
    private boolean seesHostFileSystem() {
        Path probe = null;
        try {
            probe = Files.createTempFile("cinepass-bash-probe-", ".txt");
            Files.writeString(probe, "visible");
            return run("test -f " + quote(toShellPath(probe)), PROBE_TIMEOUT)
                    .map(result -> !result.timedOut() && result.exitCode() == 0)
                    .orElse(false);
        } catch (IOException ex) {
            return false;
        } finally {
            if (probe != null) {
                try {
                    Files.deleteIfExists(probe);
                } catch (IOException ignored) {
                    // Best effort cleanup of the probe file.
                }
            }
        }
    }

    /**
     * Confirms a host file can be marked executable and is then executable
     * from inside the shell. MSYS and drvfs differ in how they model the
     * permission bits, so this is verified rather than assumed.
     */
    private boolean canChmodAndExecute() {
        Path directory = null;
        try {
            directory = Files.createTempDirectory("cinepass-bash-chmod-");
            Path script = Files.writeString(directory.resolve("probe.sh"),
                    "#!/usr/bin/env bash\nprintf 'executable\\n'\n");
            String mapped = quote(toShellPath(script));

            ExecutionResult chmod = run("chmod +x " + mapped, PROBE_TIMEOUT).orElse(null);
            if (chmod == null || chmod.timedOut() || chmod.exitCode() != 0) {
                return false;
            }

            return run("test -x " + mapped + " && " + mapped, PROBE_TIMEOUT)
                    .map(result -> !result.timedOut()
                            && result.exitCode() == 0
                            && result.output().contains("executable"))
                    .orElse(false);
        } catch (IOException ex) {
            return false;
        } finally {
            deleteRecursively(directory);
        }
    }

    /**
     * Runs the same request/response pattern the migration runner depends on:
     * two FIFOs, a background reader, and descriptors kept open across
     * statements. A shell that cannot do this (or deadlocks) is rejected.
     */
    private boolean canUseFifos() {
        Path directory = null;
        try {
            directory = Files.createTempDirectory("cinepass-bash-fifo-");
            Path probe = Files.writeString(directory.resolve("fifo-probe.sh"), """
                    #!/usr/bin/env bash
                    set -euo pipefail
                    d="$(dirname "$0")"
                    mkfifo "$d/in" "$d/out"
                    ( while IFS= read -r line; do printf 'T|%s\\n' "$line"; done \
                        < "$d/in" > "$d/out" ) &
                    exec 3>"$d/in"
                    exec 4<"$d/out"
                    printf 'hello\\n' >&3
                    IFS= read -r reply <&4
                    exec 3>&- 4<&-
                    wait
                    [ "$reply" = "T|hello" ]
                    echo fifo-ok
                    """);

            ExecutionResult result = execute(
                    List.of(executable.toString(), toShellPath(probe)),
                    Map.of(),
                    FIFO_PROBE_TIMEOUT).orElse(null);

            return result != null
                    && !result.timedOut()
                    && result.exitCode() == 0
                    && result.output().contains("fifo-ok");
        } catch (IOException ex) {
            return false;
        } finally {
            deleteRecursively(directory);
        }
    }

    private String capturePath() {
        return run("printf '%s' \"${PATH:-}\"", PROBE_TIMEOUT)
                .filter(result -> !result.timedOut() && result.exitCode() == 0)
                .map(ExecutionResult::output)
                .map(String::strip)
                .filter(value -> !value.isEmpty())
                .orElse(FALLBACK_PATH);
    }

    // ------------------------------------------------------------------
    // Path translation and environment
    // ------------------------------------------------------------------

    /**
     * Translates a host path into the POSIX form this shell understands:
     * {@code C:\work\a b} becomes {@code /c/work/a b} (MSYS) or
     * {@code /mnt/host/c/work/a b} (WSL), depending on the detected flavor.
     */
    String toShellPath(Path path) {
        String normalized = path.toAbsolutePath().normalize().toString().replace('\\', '/');

        if (flavor == Flavor.POSIX) {
            return normalized;
        }

        if (normalized.length() >= 2 && Character.isLetter(normalized.charAt(0))
                && normalized.charAt(1) == ':') {
            char drive = Character.toLowerCase(normalized.charAt(0));
            String rest = normalized.substring(2);
            return drivePrefix(drive) + rest;
        }

        return normalized;
    }

    private String drivePrefix(char drive) {
        return drivePrefixes.computeIfAbsent(String.valueOf(drive), this::resolveDrivePrefix);
    }

    /**
     * Resolves the full mount path of a Windows drive inside the shell, for
     * example {@code /mnt/host/c} on WSL or {@code /c} on MSYS. For WSL the
     * candidate reported by {@code wslpath} is verified first because distros
     * may relocate {@code automount.root}.
     */
    private String resolveDrivePrefix(String drive) {
        if (flavor == Flavor.MSYS) {
            return "/" + drive;
        }

        List<String> candidates = new ArrayList<>();
        run("wslpath -u '" + drive + ":/' 2>/dev/null || true", PROBE_TIMEOUT)
                .map(ExecutionResult::output)
                .map(String::strip)
                .filter(value -> value.startsWith("/"))
                .ifPresent(value -> candidates.add(
                        value.endsWith("/") ? value.substring(0, value.length() - 1) : value));

        candidates.add("/mnt/host/" + drive);
        candidates.add("/mnt/" + drive);
        candidates.add("/" + drive);

        for (String candidate : new LinkedHashSet<>(candidates)) {
            boolean exists = run("test -d " + quote(candidate) + " 2>/dev/null", PROBE_TIMEOUT)
                    .map(result -> !result.timedOut() && result.exitCode() == 0)
                    .orElse(false);
            if (exists) {
                return candidate;
            }
        }

        // Sane default; the filesystem probe during discovery already passed,
        // so this only matters when a different drive appears later.
        return "/mnt/host/" + drive;
    }

    /**
     * Environment overrides for a script run: a shell-native {@code PATH}
     * with the supplied host directory first, and a writable {@code TMPDIR}
     * (WSL images can mount {@code /tmp} read-only).
     */
    Map<String, String> environment(Path hostBinDirectory, Path hostTempDirectory) {
        Map<String, String> environment = new LinkedHashMap<>();
        String path = shellPath != null ? shellPath : FALLBACK_PATH;
        if (hostBinDirectory != null) {
            environment.put("PATH", toShellPath(hostBinDirectory) + ":" + path);
        } else {
            environment.put("PATH", path);
        }
        if (hostTempDirectory != null) {
            environment.put("TMPDIR", toShellPath(hostTempDirectory));
        }
        return environment;
    }

    /** Copies a script with Unix line endings, as a Linux checkout has them. */
    void copyScriptWithUnixLineEndings(Path source, Path destination) throws IOException {
        String script = Files.readString(source).replace("\r\n", "\n");
        Files.writeString(destination, script);
    }

    /** POSIX single-quote quoting for a path or value. */
    static String quote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    String executable() {
        return executable.toString();
    }

    Flavor flavor() {
        return flavor;
    }

    @Override
    public String toString() {
        return flavor + "(" + executable + ")";
    }

    // ------------------------------------------------------------------
    // Execution
    // ------------------------------------------------------------------

    /** Runs a {@code bash -c} command with a timeout, capturing all output. */
    Optional<ExecutionResult> run(String shellCommand, Duration timeout) {
        return execute(List.of(executable.toString(), "-c", shellCommand), Map.of(), timeout);
    }

    /** Runs a script file through the shell with a timeout, capturing all output. */
    ExecutionResult runScript(Path script, Map<String, String> environment, Duration timeout)
            throws IOException {
        if (flavor == Flavor.WSL && !environment.isEmpty()) {
            /*
             * wsl.exe does not reliably forward the Windows environment into
             * the distro, so the variables are applied inside the Linux
             * session with `env`. Values are single-quoted, and bash is
             * addressed absolutely so a PATH override cannot hide it.
             */
            StringBuilder command = new StringBuilder("exec env");
            environment.forEach((name, value) -> command
                    .append(' ').append(name).append('=').append(quote(value)));
            command.append(" /bin/bash ").append(quote(toShellPath(script)));

            return execute(List.of(executable.toString(), "-c", command.toString()),
                    Map.of(), timeout).orElseThrow(() -> new IOException(
                            "Could not start bash: " + executable));
        }

        return execute(
                List.of(executable.toString(), toShellPath(script)),
                environment,
                timeout).orElseThrow(() -> new IOException(
                        "Could not start bash: " + executable));
    }

    private Optional<ExecutionResult> execute(
            List<String> command, Map<String, String> environment, Duration timeout) {

        ProcessBuilder builder = new ProcessBuilder(command);
        builder.redirectErrorStream(true);
        builder.environment().putAll(environment);

        Process process;
        try {
            process = builder.start();
        } catch (IOException ex) {
            return Optional.empty();
        }

        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        Thread pump = Thread.ofPlatform().daemon().name("bash-output-pump").start(() -> {
            try (var input = process.getInputStream()) {
                input.transferTo(captured);
            } catch (IOException ignored) {
                // The stream closes when the process is killed; the bytes read
                // so far are still returned to the caller.
            }
        });

        boolean finished;
        try {
            finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            finished = false;
        }

        List<Long> survivors = List.of();
        if (!finished) {
            survivors = killTree(process);
        }

        try {
            pump.join(2_000);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }

        int exitCode = finished ? process.exitValue() : -1;
        String output = captured.toString(StandardCharsets.UTF_8);
        return Optional.of(new ExecutionResult(exitCode, output, !finished, survivors));
    }

    /**
     * Kills a timed-out run and everything it started. On Windows
     * {@code taskkill /T} is the only reliable way to tear down a process
     * tree before the parent exits and its children are re-parented; on
     * POSIX the descendants are destroyed leaf-first.
     *
     * @return the processes that were still alive after the kill attempts
     */
    private List<Long> killTree(Process process) {
        List<ProcessHandle> descendants = process.descendants().toList();
        List<Long> pids = descendants.stream().map(ProcessHandle::pid).toList();

        if (isWindows()) {
            runQuietly(Path.of("taskkill"),
                    List.of("/F", "/T", "/PID", Long.toString(process.pid())),
                    Duration.ofSeconds(15));
        }

        for (int index = descendants.size() - 1; index >= 0; index--) {
            try {
                descendants.get(index).destroyForcibly();
            } catch (RuntimeException ignored) {
                // Already gone.
            }
        }
        process.destroyForcibly();

        try {
            process.waitFor(10, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }

        for (int attempt = 0; attempt < 5 && anyAlive(pids); attempt++) {
            for (Long pid : pids) {
                ProcessHandle.of(pid).filter(ProcessHandle::isAlive)
                        .ifPresent(handle -> {
                            try {
                                handle.destroyForcibly();
                            } catch (RuntimeException ignored) {
                                // Already gone.
                            }
                        });
            }
            sleep(200);
        }

        return pids.stream().filter(pid -> ProcessHandle.of(pid)
                .map(ProcessHandle::isAlive).orElse(false)).toList();
    }

    private static boolean anyAlive(List<Long> pids) {
        return pids.stream().anyMatch(pid -> ProcessHandle.of(pid)
                .map(ProcessHandle::isAlive).orElse(false));
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static Optional<ExecutionResult> runQuietly(
            Path executable, List<String> arguments, Duration timeout) {
        List<String> command = new ArrayList<>();
        command.add(executable.toString());
        command.addAll(arguments);

        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        try {
            Process process = builder.start();
            ByteArrayOutputStream captured = new ByteArrayOutputStream();
            Thread pump = Thread.ofPlatform().daemon().start(() -> {
                try (var input = process.getInputStream()) {
                    input.transferTo(captured);
                } catch (IOException ignored) {
                    // Best effort: the output is optional for discovery.
                }
            });
            boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!finished) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
            }
            pump.join(2_000);
            return Optional.of(new ExecutionResult(
                    finished ? process.exitValue() : -1,
                    captured.toString(StandardCharsets.UTF_8),
                    !finished,
                    List.of()));
        } catch (IOException ex) {
            return Optional.empty();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    // ------------------------------------------------------------------
    // Temp workspace
    // ------------------------------------------------------------------

    /**
     * A temp directory that removes itself, including on test failure, so
     * failed runs do not leak script copies, FIFOs or logs.
     */
    static final class Workspace implements AutoCloseable {

        private final Path root;

        private Workspace(Path root) {
            this.root = root;
        }

        static Workspace create(String prefix) throws IOException {
            return new Workspace(Files.createTempDirectory(prefix));
        }

        Path root() {
            return root;
        }

        Path resolve(String first, String... more) {
            return root.resolve(Path.of(first, more));
        }

        @Override
        public void close() {
            deleteRecursively(root);
        }
    }

    static void deleteRecursively(Path root) {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes)
                        throws IOException {
                    Files.deleteIfExists(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path directory, IOException failure)
                        throws IOException {
                    Files.deleteIfExists(directory);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not delete " + root, ex);
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "")
                .toLowerCase(Locale.ROOT)
                .contains("win");
    }

    /** Exit code, captured output and timeout information for one execution. */
    record ExecutionResult(
            int exitCode,
            String output,
            boolean timedOut,
            List<Long> survivingDescendants) {

        ExecutionResult {
            survivingDescendants = List.copyOf(survivingDescendants);
        }
    }
}
