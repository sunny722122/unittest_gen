package com.aitest.project.model;

import lombok.Data;
import java.util.List;

@Data
public class ParsedJavaClass {
    private String filePath;
    private String packageName;
    private String className;
    private String fullyQualifiedName;
    private String sourceCode;
    private List<ParsedMethod> methods;
}
