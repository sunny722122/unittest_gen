package com.aitest.utils;

import lombok.*;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;

public class ShellCommand {

    public static ShellCommandResponse execute(String command) throws IOException, InterruptedException {
        return execute(command, null);
    }

    public static ShellCommandResponse execute(String command, String directory) throws IOException, InterruptedException {
        ProcessBuilder processBuilder = new ProcessBuilder();
        // For Windows, execute with cmd.exe
        if (System.getProperty("os.name").toLowerCase().startsWith("windows")) {
            processBuilder.command("cmd.exe", "/c", command);
        } else {
            // For Unix-like systems
            processBuilder.command("sh", "-c", command);
        }

        if (directory != null) {
            processBuilder.directory(new File(directory));
        }

        processBuilder.redirectErrorStream(true);

        Process process = processBuilder.start();

        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append(System.lineSeparator());
            }
        }

        int exitCode = process.waitFor();

        return ShellCommandResponse.builder()
                .exitCode(exitCode)
                .output(output)
                .build();
    }

    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class ShellCommandResponse {
        private int exitCode;
        private StringBuilder output;
    }
}