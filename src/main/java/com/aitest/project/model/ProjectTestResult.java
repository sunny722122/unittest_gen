package com.aitest.project.model;

import lombok.Data;
import java.util.ArrayList;
import java.util.List;

@Data
public class ProjectTestResult {
    private String projectPath;
    private String projMessage;
    private List<ClassTestResult> classResults = new ArrayList<>();
    private List<MethodTestResult> methodResults = new ArrayList<>();

    public void addClassResult(ClassTestResult result) {
        classResults.add(result);
    }
    public void addMethodResult(MethodTestResult result) {
        methodResults.add(result);
    }

    public int getTotalClasses() {
        return methodResults.size();
    }
    
    public long getSuccessfulTests() {
        return methodResults.stream().filter(MethodTestResult::isSuccess).count();
    }
    
    public long getFailedTests() {
        return classResults.stream().filter(r -> !r.isSuccess()).count();
    }
}
