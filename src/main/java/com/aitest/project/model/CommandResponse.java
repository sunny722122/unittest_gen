package com.aitest.project.model;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Response object containing command execution results")
public class CommandResponse {

    @Schema(description = "The command that was executed")
    private String command;

    @Schema(description = "Standard output from the command")
    private String output;

    @Schema(description = "Standard error from the command")
    private String error;

    @Schema(description = "Exit code of the command")
    private int exitCode;

    @Schema(description = "Execution status (SUCCESS, FAILED, RUNNING)")
    private String status;

    @Schema(description = "Execution duration in milliseconds")
    private long durationMs;

    @Schema(description = "Timestamp when the command was executed")
    private LocalDateTime timestamp;

    @Schema(description = "Process ID if available")
    private String processId;
}
