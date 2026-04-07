package com.aitest.project.controller;

import com.aitest.project.model.CommandRequest;
import com.aitest.project.model.CommandResponse;
import com.aitest.project.model.ProcessInfo;
import com.aitest.project.service.BashExecutorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/bash")
@Tag(name = "Bash Command Executor", description = "APIs for executing bash commands in a persistent process")
public class BashExecutorController {

    private static final Logger logger = LoggerFactory.getLogger(BashExecutorController.class);

    @Autowired
    private BashExecutorService bashExecutorService;

    @PostMapping("/start")
    @Operation(summary = "Start bash process", 
               description = "Starts a new bash process that will be reused for executing multiple commands")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Process started successfully"),
        @ApiResponse(responseCode = "500", description = "Failed to start process")
    })
    public ResponseEntity<String> startProcess() {
        logger.info("API call: Start bash process");
        bashExecutorService.startProcess();
        return ResponseEntity.ok("Bash process started successfully");
    }

    @PostMapping("/execute")
    @Operation(summary = "Execute bash command", 
               description = "Executes a bash command in the existing process. If no process is running, one will be started automatically.")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Command executed successfully"),
        @ApiResponse(responseCode = "400", description = "Invalid command request"),
        @ApiResponse(responseCode = "500", description = "Command execution failed")
    })
    public ResponseEntity<CommandResponse> executeCommand(
            @Parameter(description = "Command request with bash command to execute", required = true)
            @Valid @RequestBody CommandRequest request) {
        
        logger.info("API call: Execute command - {}", request.getCommand());
        CommandResponse response = bashExecutorService.executeCommand(
            request.getCommand(), 
            request.getWorkingDirectory()
        );
        return ResponseEntity.ok(response);
    }

    @GetMapping("/process/info")
    @Operation(summary = "Get process information", 
               description = "Retrieves information about the current bash process including PID, status, and command history")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Process information retrieved successfully")
    })
    public ResponseEntity<ProcessInfo> getProcessInfo() {
        logger.info("API call: Get process info");
        ProcessInfo processInfo = bashExecutorService.getProcessInfo();
        return ResponseEntity.ok(processInfo);
    }

    @PostMapping("/process/stop")
    @Operation(summary = "Stop bash process", 
               description = "Stops the running bash process gracefully")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Process stopped successfully"),
        @ApiResponse(responseCode = "500", description = "Failed to stop process")
    })
    public ResponseEntity<String> stopProcess() {
        logger.info("API call: Stop bash process");
        bashExecutorService.stopProcess();
        return ResponseEntity.ok("Bash process stopped successfully");
    }

    @GetMapping("/health")
    @Operation(summary = "Health check", description = "Check if the service is running")
    @ApiResponse(responseCode = "200", description = "Service is healthy")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("Bash Executor Service is running");
    }
}
