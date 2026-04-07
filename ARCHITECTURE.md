# Architecture Documentation

## Overview

The Java Unit Test Generator is designed to automatically create comprehensive unit tests for Java methods using AI (Claude 3.0) with a self-rectification mechanism. The system processes large Java files method-by-method to ensure scalability and quality.

## Design Principles

### 1. Method-Level Processing
**Rationale**: Large Java files can contain hundreds of methods. Processing by method rather than by class provides:
- **Memory Efficiency**: Only one method's context is loaded at a time
- **Better AI Context**: Claude receives focused, relevant information
- **Granular Control**: Each method test can be generated and rectified independently
- **Parallel Processing Potential**: Easy to extend for concurrent generation

### 2. Self-Rectification Loop
**Rationale**: AI-generated code may have compilation or runtime errors. The self-rectification mechanism:
- Automatically fixes common errors
- Learns from compilation feedback
- Attempts up to 3 rectifications
- Tracks success rates for quality monitoring

### 3. Spring Boot Integration
**Rationale**: Provides enterprise-grade features:
- Dependency injection for loose coupling
- Configuration management
- Logging infrastructure
- Easy extension and testing

## Component Architecture

```
┌─────────────────────────────────────────────────────────────────┐
│                     Application Layer                            │
│  ┌─────────────────────────────────────────────────────────┐   │
│  │         TestGeneratorApplication                         │   │
│  │         (Spring Boot Entry Point)                        │   │
│  └─────────────────────────────────────────────────────────┘   │
└──────────────────────────┬──────────────────────────────────────┘
                           │
                           ▼
┌─────────────────────────────────────────────────────────────────┐
│                     Orchestration Layer                          │
│  ┌─────────────────────────────────────────────────────────┐   │
│  │         TestGenerationOrchestrator                       │   │
│  │  • Coordinates workflow                                  │   │
│  │  • Implements retry logic (3 attempts)                   │   │
│  │  • Manages state & results                               │   │
│  │  • Generates summary reports                             │   │
│  └─────────────────────────────────────────────────────────┘   │
└──┬────────────────────┬────────────────────┬────────────────────┘
   │                    │                    │
   ▼                    ▼                    ▼
┌──────────────┐  ┌──────────────┐  ┌─────────────────┐
│   Parsing    │  │  Generation  │  │   Compilation   │
│    Layer     │  │    Layer     │  │      Layer      │
└──────────────┘  └──────────────┘  └─────────────────┘
```

### Parsing Layer (JavaParserService)

**Responsibility**: Extract structured method information from Java source files

**Key Features**:
- Uses JavaParser library for robust parsing
- Extracts comprehensive method metadata:
  - Signature, parameters, return type
  - Method body and annotations
  - Javadoc comments
  - Import statements
  - Access modifiers
  - Exception declarations
- Walks directory trees for project-wide analysis
- Handles parse errors gracefully

**Data Flow**:
```
Java Files → JavaParser → CompilationUnit → MethodInfo objects
```

### Generation Layer (TestGenerationAgent)

**Responsibility**: Generate unit tests using Claude 3.0 via LangChain4j

**Key Features**:
- **Initial Generation**: Creates comprehensive tests from method metadata
- **Rectification**: Fixes errors based on compiler feedback
- **Prompt Engineering**: Constructs detailed, context-rich prompts
- **Code Extraction**: Parses AI responses and extracts clean Java code

**Prompt Strategy**:
1. **Context Provision**: Class name, package, method signature, parameters
2. **Code Analysis**: Method body, Javadoc, annotations
3. **Requirements**: Specific testing requirements (JUnit 5, Mockito, AssertJ)
4. **Test Scenarios**: Happy path, edge cases, exceptions, null handling
5. **Quality Standards**: Naming conventions, assertions, mocking patterns

**LangChain4j Integration**:
```java
ChatLanguageModel model = AnthropicChatModel.builder()
    .apiKey(apiKey)
    .modelName("claude-3-sonnet-20240229")
    .temperature(0.3)  // Lower for more consistent code generation
    .maxTokens(4096)   // Sufficient for test classes
    .build();
```

### Compilation Layer (TestCompilerService)

**Responsibility**: Compile and validate generated tests

**Key Features**:
- Uses Java Compiler API for in-memory compilation
- Captures detailed compilation errors
- Provides error feedback for rectification
- Validates test execution (basic check)

**Compilation Flow**:
```
Test Code → Write to File → Java Compiler → Class Files → Execution Check
                                  ↓
                            Error Capture → Feedback Loop
```

### Model Layer (Data Transfer Objects)

**MethodInfo**: Rich representation of a Java method
- Contains all metadata needed for test generation
- Immutable using Lombok @Builder pattern
- Serializable for potential distributed processing

**TestGenerationResult**: Tracks generation outcome
- Compilation status and errors
- Execution status and errors
- Rectification attempt count
- Final test code

**ParameterInfo**: Method parameter details
- Type, name, modifiers
- Annotations

## Self-Rectification Algorithm

```
function generateTestWithRectification(methodInfo):
    testCode = agent.generateInitialTest(methodInfo)
    
    for attempt in 0 to MAX_ATTEMPTS:
        compilationResult = compile(testCode)
        
        if compilationResult.success:
            executionResult = execute(compiledTest)
            
            if executionResult.success:
                return SUCCESS(testCode, attempt)
            
            if attempt < MAX_ATTEMPTS:
                testCode = agent.rectify(methodInfo, testCode, executionResult.error)
        else:
            if attempt < MAX_ATTEMPTS:
                testCode = agent.rectify(methodInfo, testCode, compilationResult.error)
            else:
                return FAILURE(testCode, compilationResult.error, attempt)
    
    return PARTIAL_SUCCESS(testCode, attempt)
```

**Key Aspects**:
1. **Graduated Attempts**: Starts with fresh generation, then rectifies
2. **Error Feedback**: Compiler errors are sent back to Claude
3. **Attempt Tracking**: Monitors quality and success rates
4. **Graceful Degradation**: Saves best attempt even if not perfect

## Data Flow

### Complete Test Generation Flow

```
1. User Input (File/Project Path)
        ↓
2. JavaParserService.parseJavaProject()
        ↓
3. For each Java file:
   - Parse compilation unit
   - Extract method declarations
   - Build MethodInfo objects
        ↓
4. TestGenerationOrchestrator.generateTestForMethod()
        ↓
5. TestGenerationAgent.generateUnitTest()
   - Build rich prompt with method context
   - Call Claude 3.0 via LangChain4j
   - Extract Java code from response
        ↓
6. TestCompilerService.compileTest()
   - Write test to temp file
   - Invoke Java compiler
   - Capture diagnostics
        ↓
7. If compilation fails AND attempts < MAX:
   - TestGenerationAgent.rectifyTest()
   - Provide error context to Claude
   - Generate corrected version
   - Go to step 6
        ↓
8. If compilation succeeds:
   - Save test file to output directory
   - Record result
        ↓
9. Generate summary report
```

## Error Handling Strategy

### Parse Errors
- Log and skip problematic files
- Continue with remaining files
- Report skipped files in summary

### Generation Errors
- Catch AI service exceptions
- Retry with exponential backoff (if needed)
- Fall back to template-based generation (future enhancement)

### Compilation Errors
- Capture full diagnostic information
- Feed back to AI for rectification
- Track error patterns for improvement

### Execution Errors
- Similar to compilation errors
- Distinguish between compile-time and runtime issues

## Configuration Management

### Spring Properties
```properties
anthropic.api.key              # Claude API key
test.generation.output.dir     # Output directory
test.generation.max.attempts   # Rectification limit
logging.level.com.testgen      # Debug verbosity
```

### Environment Variables
```bash
ANTHROPIC_API_KEY              # Overrides application.properties
JAVA_OPTS                      # JVM configuration
```

## Scalability Considerations

### Current Design
- **Sequential Processing**: Methods processed one at a time
- **Memory Efficient**: Only current method in memory
- **File-Based**: Results written immediately

### Future Enhancements
- **Parallel Processing**: Process multiple methods concurrently
- **Batch API Calls**: Send multiple method contexts in one request
- **Distributed Processing**: Use message queues for large projects
- **Caching**: Cache generated tests for unchanged methods

## Testing Strategy

### Unit Tests
- Mock JavaParser for parsing tests
- Mock LangChain4j for generation tests
- Mock compiler for compilation tests

### Integration Tests
- End-to-end flow with real Java files
- Verify file output and structure
- Validate summary reports

### Quality Metrics
- Success rate tracking
- Average rectification attempts
- Code coverage of generated tests
- Execution time per method

## Extension Points

### Custom Test Templates
```java
public interface TestTemplateProvider {
    String getTemplate(MethodInfo methodInfo);
}
```

### Custom Rectification Strategies
```java
public interface RectificationStrategy {
    String rectify(MethodInfo method, String testCode, String error);
}
```

### Alternative AI Providers
```java
public interface TestGenerationProvider {
    String generateTest(MethodInfo methodInfo);
    String rectifyTest(MethodInfo methodInfo, String code, String error);
}
```

## Performance Characteristics

### Time Complexity
- Parsing: O(n) where n = lines of code
- Generation: O(m) where m = number of methods
- Compilation: O(k) where k = test code size

### Space Complexity
- Memory: O(1) per method (method-level processing)
- Disk: O(m * t) where t = average test size

### Typical Performance
- Parse: ~100ms per Java file
- Generate: ~5-15s per method (AI call)
- Compile: ~500ms per test class
- Total: ~6-16s per method

## Security Considerations

1. **API Key Protection**: Never commit keys, use environment variables
2. **Code Injection**: Validate and sanitize generated code
3. **File System Access**: Restrict to configured directories
4. **Resource Limits**: Set timeouts on AI calls
5. **Input Validation**: Verify Java file paths

## Conclusion

This architecture provides a robust, scalable solution for automated test generation. The method-level approach ensures efficiency with large codebases, while the self-rectification mechanism maintains high quality. The Spring Boot foundation makes it easy to extend and integrate into existing CI/CD pipelines.

/mnt/user-data/outputs/java-test-generator/.gitignore
/mnt/user-data/outputs/java-test-generator/ARCHITECTURE.md
/mnt/user-data/outputs/java-test-generator/EXAMPLES.md
/mnt/user-data/outputs/java-test-generator/PROJECT_SUMMARY.md
/mnt/user-data/outputs/java-test-generator/README.md
/mnt/user-data/outputs/java-test-generator/demo.sh
/mnt/user-data/outputs/java-test-generator/pom.xml
/mnt/user-data/outputs/java-test-generator/quickstart.sh
/mnt/user-data/outputs/java-test-generator/run.sh
/mnt/user-data/outputs/java-test-generator/sample-project/src/com/example/Calculator.java
/mnt/user-data/outputs/java-test-generator/sample-project/src/com/example/StringUtils.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/aitest/JavaTestGeneratorApplication.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/aitest/agent/AgentFactory.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/aitest/agent/TestGeneratorAgent.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/aitest/config/LangChainConfig.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/aitest/controller/TestGenerationController.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/aitest/demo/DemoRunner.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/aitest/service/ClassTestResult.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/aitest/service/CompilationResult.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/aitest/service/JavaParserService.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/aitest/service/ParsedJavaClass.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/aitest/service/ParsedMethod.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/aitest/service/ProjectTestResult.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/aitest/service/TestExecutionResult.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/aitest/service/TestExecutionService.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/aitest/service/TestGenerationOrchestrator.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/example/demo/UserService.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/testgen/TestGeneratorApplication.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/testgen/agent/TestGenerationAgent.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/testgen/model/MethodInfo.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/testgen/model/ParameterInfo.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/testgen/model/TestGenerationResult.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/testgen/parser/JavaParserService.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/testgen/service/TestCompilerService.java
/mnt/user-data/outputs/java-test-generator/src/main/java/com/testgen/service/TestGenerationOrchestrator.java
/mnt/user-data/outputs/java-test-generator/src/main/resources/application.properties


To Use:
# Set API key
export ANTHROPIC_API_KEY="your-key"

# Build
mvn clean package

# Run on a file or project
./run.sh path/to/file.java

