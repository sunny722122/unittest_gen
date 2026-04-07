package com.aitest.project.service;

import lombok.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

public class JavaRunner implements Closeable {

    private static final Logger log = LoggerFactory.getLogger(JavaRunner.class);

    // Commands remain the same; we'll feed them into the same shell session.
    public static String PREP = "";
    public static String BUILD = "mvn clean package -DskipTests";
    public static String TEST = "mvn test";

    private final Path projectPath;
    private final Path logsDir;
    private final boolean isWindows;
    private final boolean isLinux;

    private Process shell;
    private BufferedWriter shellStdin;
    private final ExecutorService ioPool = Executors.newFixedThreadPool(2);
    private final String SENTINEL = "__CMD_DONE__" + System.nanoTime();

    // Live buffers for the latest command
    private final StringBuilder lastStdout = new StringBuilder();
    private final StringBuilder lastStderr = new StringBuilder();

    public JavaRunner(String projectPath) {
        this.projectPath = Paths.get(projectPath);
        this.logsDir = this.projectPath.resolve("target").resolve("runner");
        
        // Detect operating system
        String osName = System.getProperty("os.name").toLowerCase();
        this.isWindows = osName.contains("win");
        this.isLinux = osName.contains("nix") || osName.contains("nux") || osName.contains("aix") || osName.contains("mac");
        
        log.info("JavaRunner initialized for OS: {} (Windows: {}, Linux/Unix: {})", 
                 System.getProperty("os.name"), isWindows, isLinux);
    }

    // -------- lifecycle --------
    public void startShell() {
        try {
            Files.createDirectories(logsDir);

            ProcessBuilder pb;
            if (isWindows) {
                pb = createWindowsShell();
            } else {
                pb = createUnixShell();
            }
            
            pb.directory(projectPath.toFile());
            pb.redirectErrorStream(false); // keep stderr separate

            shell = pb.start();
            shellStdin = new BufferedWriter(new OutputStreamWriter(shell.getOutputStream(), StandardCharsets.UTF_8));

            // Start async readers
            startReader(shell.getInputStream(), s -> {
                synchronized (lastStdout) {
                    lastStdout.append(s);
                }
            });

            startReader(shell.getErrorStream(), s -> {
                synchronized (lastStderr) {
                    lastStderr.append(s);
                }
            });

            // Set working directory for the session
            setWorkingDirectory();
            
            log.info("Shell started successfully in directory: {}", projectPath.toAbsolutePath());
        } catch (IOException e) {
            throw new RuntimeException("Failed to start shell session", e);
        }
    }

    private ProcessBuilder createWindowsShell() {
        log.debug("Creating Windows PowerShell process");
        return new ProcessBuilder(
                "powershell.exe",
                "-NoLogo",
                "-NoProfile",
                "-ExecutionPolicy", "Bypass",
                "-Command", "-"
        );
    }

    private ProcessBuilder createUnixShell() {
        log.debug("Creating Unix/Linux bash process");
        return new ProcessBuilder(
                "/bin/bash",
                "-c",
                "exec bash --norc --noprofile"
        );
    }

    private void setWorkingDirectory() throws IOException {
        if (isWindows) {
            runInShell("Set-Location -Path \"" + projectPath.toAbsolutePath().toString() + "\"");
        } else {
            runInShell("cd \"" + projectPath.toAbsolutePath().toString() + "\"");
        }
    }

    private void startReader(InputStream in, Consumer<String> sink) {
        ioPool.submit(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    sink.accept(line + System.lineSeparator());
                }
            } catch (IOException ignored) { /* shell closed */ }
        });
    }

    // Writes a command and waits until sentinel appears in stdout or stderr.
    private int runInShell(String command) {
        ensureShellRunning();

        // Clear previous buffers
        synchronized (lastStdout) {
            lastStdout.setLength(0);
        }
        synchronized (lastStderr) {
            lastStderr.setLength(0);
        }

        try {
            log.debug("Executing command: {}", command);
            
            // Write the command
            shellStdin.write(command);
            shellStdin.newLine();

            // Emit sentinel to mark end-of-command
            writeSentinel();
            shellStdin.flush();

            // Wait until sentinel observed
            waitForSentinel();

            // Get exit code
            int exitCode = captureExitCode();
            
            log.debug("Command completed with exit code: {}", exitCode);
            return exitCode;
        } catch (IOException e) {
            throw new RuntimeException("Failed to run command in shell", e);
        }
    }

    private void writeSentinel() throws IOException {
        if (isWindows) {
            shellStdin.write("Write-Output \"" + SENTINEL + "\"");
        } else {
            shellStdin.write("echo \"" + SENTINEL + "\"");
        }
        shellStdin.newLine();
    }

    private int captureExitCode() throws IOException {
        synchronized (lastStdout) {
            synchronized (lastStderr) {
                String exitCodeCmd;
                if (isWindows) {
                    exitCodeCmd = "$LASTEXITCODE";
                    shellStdin.write(exitCodeCmd);
                    shellStdin.newLine();
                    shellStdin.write("Write-Output \"" + SENTINEL + "\"");
                } else {
                    exitCodeCmd = "echo $?";
                    shellStdin.write(exitCodeCmd);
                    shellStdin.newLine();
                    shellStdin.write("echo \"" + SENTINEL + "\"");
                }
                shellStdin.newLine();
                shellStdin.flush();
            }
        }
        
        String exitProbe = waitForSentinelAndExtract();
        return parseExitCode(exitProbe);
    }

    private void ensureShellRunning() {
        if (shell == null || !shell.isAlive()) {
            throw new IllegalStateException("Shell is not started or has exited. Call startShell() first.");
        }
    }

    private void waitForSentinel() {
        // Poll until sentinel appears in stdout or stderr
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(300); // 5 min
        while (System.nanoTime() < deadline) {
            synchronized (lastStdout) {
                if (lastStdout.indexOf(SENTINEL) >= 0) return;
            }
            synchronized (lastStderr) {
                if (lastStderr.indexOf(SENTINEL) >= 0) return;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException ignored) {
            }
        }
        throw new RuntimeException("Timeout waiting for command completion sentinel");
    }

    private String waitForSentinelAndExtract() {
        waitForSentinel();
        String out;
        synchronized (lastStdout) {
            out = lastStdout.toString();
        }
        return out;
    }

    private int parseExitCode(String stdout) {
        // stdout should end with sentinel; grab the last numeric before it
        // Fallback: 0 if parse fails
        String[] lines = stdout.split("\\R");
        for (int i = lines.length - 1; i >= 0; i--) {
            String t = lines[i].trim();
            if (t.equals(SENTINEL)) continue;
            try {
                return Integer.parseInt(t);
            } catch (NumberFormatException ignored) {
            }
        }
        return 0;
    }

    private void writeLogs(String name) {
        try {
            Path outLog = logsDir.resolve(name + ".log");
            Path errLog = logsDir.resolve(name + ".err.log");

            synchronized (lastStdout) {
                Files.writeString(outLog, lastStdout.toString(),
                        StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            }
            synchronized (lastStderr) {
                Files.writeString(errLog, lastStderr.toString(),
                        StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            }
            
            log.debug("Logs written to: {} and {}", outLog, errLog);
        } catch (IOException e) {
            log.warn("Failed to write logs for {}: {}", name, e.getMessage());
            // best effort; don't fail the build flow on logging
        }
    }

    // -------- public steps --------

    public boolean prep() {
        if (PREP == null || PREP.isEmpty()) {
            log.info("PREP command is empty, skipping prep step");
            return true;
        }
        
        // dot-source the prep script so functions/vars remain in session
        String cmd;
        if (isWindows) {
            cmd = ". \"" + PREP + "\"";
        } else {
            cmd = "source \"" + PREP + "\"";
        }
        
        int exit = runInShell(cmd);
        writeLogs("prep");
        log.info("Prep completed with exit code: {}", exit);
        return exit == 0;
    }

    public boolean build() {
        log.info("Starting build: {}", BUILD);
        int exit = runInShell(BUILD);
        writeLogs("build");
        log.info("Build completed with exit code: {}", exit);
        return exit == 0;
    }

    public boolean test() {
        log.info("Starting tests: {}", TEST);
        int exit = runInShell(TEST);
        writeLogs("test");
        log.info("Tests completed with exit code: {}", exit);
        return exit == 0;
    }

    public boolean testClass(String className) {
        String testCmd = String.format("mvn test -Dtest=%s", className);
        log.info("Starting test for class: {}", className);
        int exit = runInShell(testCmd);
        writeLogs("test_" + className);
         log.info("Test for {} completed with exit code: {}", className, exit);
        return exit == 0;
    }

    public String getLastStdout() {
        synchronized (lastStdout) {
            return lastStdout.toString();
        }
    }

    public String getLastStderr() {
        synchronized (lastStderr) {
            return lastStderr.toString();
        }
    }

    public boolean isWindows() {
        return isWindows;
    }

    public boolean isLinux() {
        return isLinux;
    }

    @Override
    public void close() {
        log.info("Closing JavaRunner shell session");
        try {
            if (shellStdin != null) {
                shellStdin.write("exit");
                shellStdin.newLine();
                shellStdin.flush();
                shellStdin.close();
            }
        } catch (IOException ignored) {
        }
        
        if (shell != null) {
            try {
                boolean exited = shell.waitFor(2, TimeUnit.SECONDS);
                if (!exited) {
                    log.warn("Shell did not exit gracefully, forcing termination");
                    shell.destroyForcibly();
                }
            } catch (InterruptedException ignored) {
                shell.destroyForcibly();
            }
        }
        
        ioPool.shutdown();
        try {
            if (!ioPool.awaitTermination(3, TimeUnit.SECONDS)) {
                ioPool.shutdownNow();
            }
        } catch (InterruptedException e) {
            ioPool.shutdownNow();
        }
        
        log.info("JavaRunner closed successfully");
    }
}
