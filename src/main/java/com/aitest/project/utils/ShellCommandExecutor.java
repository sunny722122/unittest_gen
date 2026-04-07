package com.aitest.utils;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

/**
 * Utility class for executing shell commands and logging output to files.
 * 
 * Features:
 * - Execute shell commands with real-time output
 * - Log stdout and stderr to separate or combined files
 * - Preserve exact shell output formatting
 * - Handle command timeouts
 * - Support for different shells (bash, sh, cmd, powershell)
 * 
 * @author Your Name
 */
public class ShellCommandExecutor {
    
    private static final DateTimeFormatter TIMESTAMP_FORMAT = 
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    
    /**
     * Execute a shell command and log output to a file.
     * 
     * @param command The command to execute
     * @param logFile Path to the log file
     * @return Exit code of the command
     * @throws IOException If an I/O error occurs
     * @throws InterruptedException If the thread is interrupted
     */
    public static int executeCommand(String command, String logFile) 
            throws IOException, InterruptedException {
        return executeCommand(command, logFile, null, false);
    }
    
    /**
     * Execute a shell command with full control over logging.
     * 
     * @param command The command to execute
     * @param stdoutLogFile Path to stdout log file
     * @param stderrLogFile Path to stderr log file (null to combine with stdout)
     * @param appendToLog Whether to append to existing log file
     * @return Exit code of the command
     * @throws IOException If an I/O error occurs
     * @throws InterruptedException If the thread is interrupted
     */
    public static int executeCommand(
            String command, 
            String stdoutLogFile, 
            String stderrLogFile,
            boolean appendToLog) throws IOException, InterruptedException {
        
        // Create log directory if it doesn't exist
        createLogDirectory(stdoutLogFile);
        if (stderrLogFile != null) {
            createLogDirectory(stderrLogFile);
        }
        
        // Determine the shell based on OS
        String[] shellCommand = getShellCommand(command);
        
        // Log command execution start
        String startMessage = String.format(
            "[%s] Executing command: %s\n", 
            LocalDateTime.now().format(TIMESTAMP_FORMAT), 
            command
        );
        writeToLog(stdoutLogFile, startMessage, appendToLog);
        
        // Execute the command
        ProcessBuilder processBuilder = new ProcessBuilder(shellCommand);
        processBuilder.redirectErrorStream(stderrLogFile == null);
        
        Process process = processBuilder.start();
        
        // Handle stdout
        Thread stdoutThread = new Thread(() -> {
            try {
                logOutputStream(
                    process.getInputStream(), 
                    stdoutLogFile, 
                    "STDOUT", 
                    true
                );
            } catch (IOException e) {
                System.err.println("Error logging stdout: " + e.getMessage());
            }
        });
        
        // Handle stderr (if separate file specified)
        Thread stderrThread = null;
        if (stderrLogFile != null) {
            stderrThread = new Thread(() -> {
                try {
                    logOutputStream(
                        process.getErrorStream(), 
                        stderrLogFile, 
                        "STDERR", 
                        appendToLog
                    );
                } catch (IOException e) {
                    System.err.println("Error logging stderr: " + e.getMessage());
                }
            });
        }
        
        // Start logging threads
        stdoutThread.start();
        if (stderrThread != null) {
            stderrThread.start();
        }
        
        // Wait for process to complete
        int exitCode = process.waitFor();
        
        // Wait for logging threads to finish
        stdoutThread.join();
        if (stderrThread != null) {
            stderrThread.join();
        }
        
        // Log command completion
        String endMessage = String.format(
            "[%s] Command completed with exit code: %d\n",
            LocalDateTime.now().format(TIMESTAMP_FORMAT),
            exitCode
        );
        writeToLog(stdoutLogFile, endMessage, true);
        
        return exitCode;
    }
    
    /**
     * Execute command with timeout.
     */
    public static CommandResult executeCommandWithTimeout(
            String command,
            String logFile,
            long timeoutSeconds) throws IOException, InterruptedException {
        
        createLogDirectory(logFile);
        
        String[] shellCommand = getShellCommand(command);
        
        String startMessage = String.format(
            "[%s] Executing command with %d second timeout: %s\n",
            LocalDateTime.now().format(TIMESTAMP_FORMAT),
            timeoutSeconds,
            command
        );
        writeToLog(logFile, startMessage, false);
        
        ProcessBuilder processBuilder = new ProcessBuilder(shellCommand);
        processBuilder.redirectErrorStream(true);
        
        Process process = processBuilder.start();
        
        // Create output logging thread
        Thread logThread = new Thread(() -> {
            try {
                logOutputStream(process.getInputStream(), logFile, "OUTPUT", true);
            } catch (IOException e) {
                System.err.println("Error logging output: " + e.getMessage());
            }
        });
        logThread.start();
        
        // Wait for process with timeout
        boolean completed = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
        
        if (!completed) {
            // Timeout occurred - kill the process
            process.destroyForcibly();
            logThread.join(5000); // Wait up to 5 seconds for logging to finish
            
            String timeoutMessage = String.format(
                "[%s] Command timed out after %d seconds\n",
                LocalDateTime.now().format(TIMESTAMP_FORMAT),
                timeoutSeconds
            );
            writeToLog(logFile, timeoutMessage, true);
            
            return new CommandResult(-1, true, "Command timed out");
        }
        
        logThread.join();
        
        int exitCode = process.exitValue();
        String endMessage = String.format(
            "[%s] Command completed with exit code: %d\n",
            LocalDateTime.now().format(TIMESTAMP_FORMAT),
            exitCode
        );
        writeToLog(logFile, endMessage, true);
        
        return new CommandResult(exitCode, false, null);
    }
    
    /**
     * Execute command and capture output in memory (in addition to logging).
     */
    public static CommandOutput executeCommandWithCapture(
            String command,
            String logFile) throws IOException, InterruptedException {
        
        createLogDirectory(logFile);
        
        String[] shellCommand = getShellCommand(command);
        
        StringBuilder stdout = new StringBuilder();
        StringBuilder stderr = new StringBuilder();
        
        ProcessBuilder processBuilder = new ProcessBuilder(shellCommand);
        Process process = processBuilder.start();
        
        // Log and capture stdout
        Thread stdoutThread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    stdout.append(line).append("\n");
                    writeToLog(logFile, line + "\n", true);
                }
            } catch (IOException e) {
                System.err.println("Error processing stdout: " + e.getMessage());
            }
        });
        
        // Log and capture stderr
        Thread stderrThread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getErrorStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    stderr.append(line).append("\n");
                    writeToLog(logFile, "[STDERR] " + line + "\n", true);
                }
            } catch (IOException e) {
                System.err.println("Error processing stderr: " + e.getMessage());
            }
        });
        
        stdoutThread.start();
        stderrThread.start();
        
        int exitCode = process.waitFor();
        
        stdoutThread.join();
        stderrThread.join();
        
        return new CommandOutput(exitCode, stdout.toString(), stderr.toString());
    }
    
    /**
     * Execute multiple commands sequentially.
     */
    public static List<Integer> executeCommandSequence(
            List<String> commands,
            String logFile,
            boolean stopOnError) throws IOException, InterruptedException {
        
        List<Integer> exitCodes = new ArrayList<>();
        
        for (int i = 0; i < commands.size(); i++) {
            String command = commands.get(i);
            
            String separator = String.format(
                "\n%s\n[%s] Executing command %d of %d\n%s\n",
                "=".repeat(80),
                LocalDateTime.now().format(TIMESTAMP_FORMAT),
                i + 1,
                commands.size(),
                "=".repeat(80)
            );
            writeToLog(logFile, separator, i > 0);
            
            int exitCode = executeCommand(command, logFile, null, true);
            exitCodes.add(exitCode);
            
            if (stopOnError && exitCode != 0) {
                String errorMessage = String.format(
                    "[%s] Command failed with exit code %d. Stopping sequence.\n",
                    LocalDateTime.now().format(TIMESTAMP_FORMAT),
                    exitCode
                );
                writeToLog(logFile, errorMessage, true);
                break;
            }
        }
        
        return exitCodes;
    }
    
    // ==================== Helper Methods ====================
    
    /**
     * Get shell command based on operating system.
     */
    private static String[] getShellCommand(String command) {
        String os = System.getProperty("os.name").toLowerCase();
        
        if (os.contains("win")) {
            // Windows
            return new String[]{"cmd.exe", "/c", command};
        } else {
            // Linux/Mac/Unix
            return new String[]{"/bin/bash", "-c", command};
        }
    }
    
    /**
     * Log output stream to file.
     */
    private static void logOutputStream(
            InputStream inputStream,
            String logFile,
            String prefix,
            boolean append) throws IOException {
        
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(inputStream))) {
            String line;
            while ((line = reader.readLine()) != null) {
                // Write exactly as received from shell (preserving formatting)
                writeToLog(logFile, line + "\n", append);
                append = true; // After first write, always append
                
                // Also print to console for real-time monitoring
                System.out.println(line);
            }
        }
    }
    
    /**
     * Write content to log file.
     */
    private static void writeToLog(
            String logFile,
            String content,
            boolean append) throws IOException {
        
        Path path = Paths.get(logFile);
        
        if (append) {
            Files.write(
                path,
                content.getBytes(),
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
            );
        } else {
            Files.write(
                path,
                content.getBytes(),
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING
            );
        }
    }
    
    /**
     * Create log directory if it doesn't exist.
     */
    private static void createLogDirectory(String logFile) throws IOException {
        Path logPath = Paths.get(logFile);
        Path parentDir = logPath.getParent();
        
        if (parentDir != null && !Files.exists(parentDir)) {
            Files.createDirectories(parentDir);
        }
    }
    
    // ==================== Result Classes ====================
    
    /**
     * Result of command execution with timeout.
     */
    public static class CommandResult {
        public final int exitCode;
        public final boolean timedOut;
        public final String errorMessage;
        
        public CommandResult(int exitCode, boolean timedOut, String errorMessage) {
            this.exitCode = exitCode;
            this.timedOut = timedOut;
            this.errorMessage = errorMessage;
        }
        
        public boolean isSuccess() {
            return exitCode == 0 && !timedOut;
        }
    }
    
    /**
     * Captured output from command execution.
     */
    public static class CommandOutput {
        public final int exitCode;
        public final String stdout;
        public final String stderr;
        
        public CommandOutput(int exitCode, String stdout, String stderr) {
            this.exitCode = exitCode;
            this.stdout = stdout;
            this.stderr = stderr;
        }
        
        public boolean isSuccess() {
            return exitCode == 0;
        }
    }
}
