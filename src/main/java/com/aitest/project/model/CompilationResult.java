package com.aitest.project.service;

import lombok.Data;
import java.util.ArrayList;
import java.util.List;

@Data
public class CompilationResult {
    private boolean success;
    private List<String> errors = new ArrayList<>();
    
    public void addError(String error) {
        errors.add(error);
    }
}
