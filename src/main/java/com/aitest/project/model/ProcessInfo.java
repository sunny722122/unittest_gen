package com.aitest.project.model;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Information about the bash process")
public class ProcessInfo {

    @Schema(description = "Process ID")
    private String processId;

    @Schema(description = "Whether the process is currently running")
    private boolean isAlive;

    @Schema(description = "Process start time")
    private LocalDateTime startTime;

    @Schema(description = "List of commands executed in this process")
    private List<String> executedCommands;

    @Schema(description = "Total number of commands executed")
    private int commandCount;
}
