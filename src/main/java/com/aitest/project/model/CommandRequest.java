package com.aitest.project.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request object for executing a bash command")
public class CommandRequest {

    @NotBlank(message = "Command cannot be blank")
    @Schema(description = "The bash command to execute", example = "ls -la")
    private String command;

    @Schema(description = "Working directory for the command", example = "/tmp")
    private String workingDirectory;
}
