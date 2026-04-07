package com.aitest.project.controller;

import com.aitest.project.model.ClassTestResult;
import com.aitest.project.model.ProjectTestResult;
import com.aitest.project.service.TestGenerationOrchestrator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/tests")
@Slf4j
@Tag(name = "Test Generation", description = "APIs for generating JUnit tests using AI")
@CrossOrigin(origins = "http://localhost:4200")
public class TestGenerationController {

    private final TestGenerationOrchestrator orchestrator;
    private static final Logger log = LoggerFactory.getLogger(TestGenerationController.class);  // ← Add this

    public TestGenerationController(TestGenerationOrchestrator orchestrator) {
        this.orchestrator = orchestrator;
    }

    @Operation(
            summary = "Generate tests for entire Java project",
            description = "Analyzes all Java files in the specified project path and generates comprehensive " +
                    "JUnit 5 unit tests using Claude 3.0. Includes self-rectification for compilation errors."
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "Tests generated successfully",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ProjectTestResult.class),
                            examples = @ExampleObject(
                                    name = "Success Response",
                                    value = """
                                            {
                                              "projectPath": "/path/to/project",
                                              "totalClasses": 10,
                                              "successfulTests": 8,
                                              "failedTests": 2,
                                              "classResults": [
                                                {
                                                  "className": "UserService",
                                                  "packageName": "com.example.service",
                                                  "success": true,
                                                  "rectificationAttempts": 1
                                                }
                                              ]
                                            }
                                            """
                            )
                    )
            ),
            @ApiResponse(
                    responseCode = "500",
                    description = "Internal server error during test generation"
            )
    })
    @PostMapping("/generate-project")
    public ResponseEntity<ProjectTestResult> generateProjectTests(
            @Parameter(
                    description = "Absolute path to the Java project directory",
                    required = true,
                    example = "/home/user/projects/my-java-app/src/main/java"
            )
            @RequestParam String projectPath,
            
            @Parameter(
                    description = "Optional path where generated tests should be saved",
                    example = "/home/user/projects/my-java-app/src/test/java"
            )
            @RequestParam(required = false) String outputPath,
            
            @Parameter(
                    description = "Optional classpath for compilation (uses system classpath if not provided)",
                    example = "/home/user/projects/my-java-app/target/classes"
            )
            @RequestParam(required = false) String classpath) {
        
        log.info("Received request to generate tests for project: {}", projectPath);
        
        if (classpath == null || classpath.isEmpty()) {
            classpath = System.getProperty("java.class.path");
        }
        
        try {
            ProjectTestResult result = orchestrator.generateTestsForProject(
                projectPath, outputPath, classpath
            );
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            log.error("Error generating tests for project", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @Operation(
            summary = "Health check endpoint",
            description = "Simple endpoint to verify that the Test Generator service is running"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "Service is healthy",
                    content = @Content(
                            mediaType = "text/plain",
                            examples = @ExampleObject(value = "Test Generator Service is running")
                    )
            )
    })
    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("Test Generator Service is running");
    }
}
