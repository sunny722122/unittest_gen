package com.aitest.project.service;

import com.aitest.project.exception.CommandExecutionException;
import com.aitest.project.model.CommandResponse;
import com.aitest.project.model.ProcessInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import jakarta.annotation.PreDestroy;
import java.io.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Service
public class BashExecutorService {

    private static final Logger logger = LoggerFactory.getLogger(BashExecutorService.class);
    
    private Process bashProcess;
    private BufferedWriter processInput;
    private BufferedReader processOutput;
    private BufferedReader processError;
    private final List<String> executedCommands = new ArrayList<>();
    private LocalDateTime processStartTime;
    private String workingDirectory = System.getProperty("user.home");

    /**
     * Starts a new bash process that will be reused for multiple commands
     */
    public synchronized void startProcess() {
        if (bashProcess != null && bashProcess.isAlive()) {
            logger.info("Bash process is already running with PID: {}", bashProcess.pid());
            return;
        }

        try {
            logger.info("Starting new bash process...");
            ProcessBuilder processBuilder = new ProcessBuilder("/bin/bash");
            processBuilder.directory(new File(workingDirectory));
            processBuilder.redirectErrorStream(false);
            
            bashProcess = processBuilder.start();
            processStartTime = LocalDateTime.now();
            
            processInput = new BufferedWriter(new OutputStreamWriter(bashProcess.getOutputStream()));
            processOutput = new BufferedReader(new InputStreamReader(bashProcess.getInputStream()));
            processError = new BufferedReader(new InputStreamReader(bashProcess.getErrorStream()));
            
            logger.info("Bash process started successfully with PID: {}", bashProcess.pid());
            logger.debug("Process working directory: {}", workingDirectory);
            
        } catch (IOException e) {
            logger.error("Failed to start bash process", e);
            throw new CommandExecutionException("Failed to start bash process", e);
        }
    }

    /**
     * Executes a command in the existing bash process
     */
    public synchronized CommandResponse executeCommand(String command, String customWorkingDir) {
        logger.info("Received command to execute: {}", command);
        
        if (bashProcess == null || !bashProcess.isAlive()) {
            logger.warn("Bash process not running, starting new process");
            startProcess();
        }

        long startTime = System.currentTimeMillis();
        StringBuilder output = new StringBuilder();
        StringBuilder error = new StringBuilder();
        
        try {
            // Change directory if specified
            if (customWorkingDir != null && !customWorkingDir.isEmpty()) {
                logger.debug("Changing working directory to: {}", customWorkingDir);
                executeDirectoryChange(customWorkingDir);
            }
            
            // Create a unique marker to identify command completion
            String marker = "___CMD_COMPLETE_" + System.nanoTime() + "___";
            String fullCommand = command + "; echo " + marker + "; echo " + marker + " >&2";
            
            logger.debug("Executing command in bash process (PID: {}): {}", bashProcess.pid(), command);
            
            // Send command to bash process
            processInput.write(fullCommand);
            processInput.newLine();
            processInput.flush();
            
            // Read output until marker is found
            String line;
            while ((line = processOutput.readLine()) != null) {
                if (line.equals(marker)) {
                    break;
                }
                output.append(line).append("\n");
                logger.trace("STDOUT: {}", line);
            }
            
            // Read error output until marker is found
            while (processError.ready() && (line = processError.readLine()) != null) {
                if (line.equals(marker)) {
                    break;
                }
                error.append(line).append("\n");
                logger.trace("STDERR: {}", line);
            }
            
            long duration = System.currentTimeMillis() - startTime;
            executedCommands.add(command);
            
            String outputStr = output.toString().trim();
            String errorStr = error.toString().trim();
            
            // Determine success based on error output
            boolean hasError = !errorStr.isEmpty();
            String status = hasError ? "FAILED" : "SUCCESS";
            int exitCode = hasError ? 1 : 0;
            
            logger.info("Command executed in {}ms with status: {}", duration, status);
            if (hasError) {
                logger.warn("Command produced error output: {}", errorStr);
            } else {
                logger.debug("Command output: {}", outputStr.length() > 100 ? 
                    outputStr.substring(0, 100) + "..." : outputStr);
            }
            
            return CommandResponse.builder()
                    .command(command)
                    .output(outputStr)
                    .error(errorStr)
                    .exitCode(exitCode)
                    .status(status)
                    .durationMs(duration)
                    .timestamp(LocalDateTime.now())
                    .processId(String.valueOf(bashProcess.pid()))
                    .build();
                    
        } catch (IOException e) {
            logger.error("Error executing command: {}", command, e);
            throw new CommandExecutionException("Failed to execute command: " + command, e);
        }
    }

    /**
     * Helper method to change directory in the bash process
     */
    private void executeDirectoryChange(String directory) throws IOException {
        String cdCommand = "cd " + directory;
        processInput.write(cdCommand);
        processInput.newLine();
        processInput.flush();
        
        // Small delay to ensure directory change is processed
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Gets information about the current bash process
     */
    public synchronized ProcessInfo getProcessInfo() {
        if (bashProcess == null) {
            logger.debug("No bash process information available - process not started");
            return ProcessInfo.builder()
                    .isAlive(false)
                    .commandCount(0)
                    .executedCommands(new ArrayList<>())
                    .build();
        }

        logger.debug("Retrieving process information for PID: {}", bashProcess.pid());
        
        return ProcessInfo.builder()
                .processId(String.valueOf(bashProcess.pid()))
                .isAlive(bashProcess.isAlive())
                .startTime(processStartTime)
                .executedCommands(new ArrayList<>(executedCommands))
                .commandCount(executedCommands.size())
                .build();
    }

    /**
     * Stops the bash process
     */
    public synchronized void stopProcess() {
        if (bashProcess == null) {
            logger.info("No bash process to stop");
            return;
        }

        try {
            logger.info("Stopping bash process with PID: {}", bashProcess.pid());
            
            if (processInput != null) {
                processInput.write("exit\n");
                processInput.flush();
                processInput.close();
            }
            
            if (processOutput != null) {
                processOutput.close();
            }
            
            if (processError != null) {
                processError.close();
            }
            
            bashProcess.waitFor(5, TimeUnit.SECONDS);
            
            if (bashProcess.isAlive()) {
                logger.warn("Process did not terminate gracefully, forcing destruction");
                bashProcess.destroyForcibly();
            }
            
            logger.info("Bash process stopped successfully. Total commands executed: {}", executedCommands.size());
            executedCommands.clear();
            bashProcess = null;
            
        } catch (IOException | InterruptedException e) {
            logger.error("Error stopping bash process", e);
            if (bashProcess != null && bashProcess.isAlive()) {
                bashProcess.destroyForcibly();
            }
        }
    }

    /**
     * Cleanup method called when the application shuts down
     */
    @PreDestroy
    public void cleanup() {
        logger.info("Application shutting down, cleaning up bash process");
        stopProcess();
    }
}
