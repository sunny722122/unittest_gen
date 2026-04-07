package com.aitest.project.model;

import lombok.Data;
import java.util.List;

@Data
public class ParsedMethod {
    private String methodName;
    private String returnType;
    private String methodSignature;
    private String methodBody;
    private String methodCode;
    private List<String> parameters;
    private List<String> annotations;
    private boolean isPublic;
    private boolean isPrivate;
    private boolean isStatic;
}
