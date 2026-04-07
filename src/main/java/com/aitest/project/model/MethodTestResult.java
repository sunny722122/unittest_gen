package com.aitest.project.model;

import lombok.Data;

import java.util.List;

@Data
public class MethodTestResult {
    private String className;
    private String packageName;
    private boolean success;
    private String generatedTestCode;
    private String finalTestCode;
    private String errorMessage;
    private int rectificationAttempts;
    private TestExecutionResult executionResult;
    private CommandResponse commandResponses= new CommandResponse();
    private boolean compilationSuccessful;
    private boolean executionSuccessful;
}
