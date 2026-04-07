package com.aitest.project.model;

import lombok.Data;
import java.util.ArrayList;
import java.util.List;

@Data
public class TestExecutionResult {
    private String testClassName;
    private String testMethodName;
    private boolean compilationSuccessful;
    private List<String> compilationErrors = new ArrayList<>();
    private boolean executionSuccessful;
    private long testsRun;
    private long testsPassed;
    private long testsFailed;
    private List<String> failureMessages = new ArrayList<>();
    private String message;
    public void addFailureMessages(String error){
        failureMessages.add(error);
    }
    private CommandResponse commandResponses= new CommandResponse();
}
