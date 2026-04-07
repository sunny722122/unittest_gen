# Java Unit Test Generator with AI

An intelligent Java unit test generator that uses JavaParser to analyze Java code and LangChain4j with Claude 3.0 to automatically generate comprehensive unit tests. Features include method-level parsing for large files and self-rectification capabilities.

## Features

- **Method-Level Parsing**: Processes Java files method by method, suitable for large codebases
- **AI-Powered Generation**: Uses Claude 3.0 (via LangChain4j) to generate intelligent, comprehensive unit tests
- **Self-Rectification**: Automatically fixes compilation and execution errors (up to 3 attempts)
- **Spring Boot Integration**: Built as a Spring Boot application for easy configuration and extension
- **Comprehensive Test Coverage**: Generates tests for happy paths, edge cases, exceptions, and null handling
- **Modern Testing Stack**: Uses JUnit 5, Mockito, and AssertJ

## Architecture

```
┌─────────────────────────────────────────────────────────────┐
│                    TestGeneratorApplication                  │
│                    (Spring Boot Entry Point)                 │
└──────────────────────┬──────────────────────────────────────┘
                       │
                       ▼
┌─────────────────────────────────────────────────────────────┐
│                TestGenerationOrchestrator                    │
│              (Main coordination & retry logic)               │
└──────┬───────────────┬────────────────┬─────────────────────┘
       │               │                │
       ▼               ▼                ▼
┌──────────────┐ ┌──────────────┐ ┌──────────────────┐
│ JavaParser   │ │ TestGeneration│ │ TestCompiler    │
│ Service      │ │ Agent         │ │ Service          │
│              │ │ (Claude 3.0)  │ │                  │
└──────────────┘ └──────────────┘ └──────────────────┘
       │               │                │
       ▼               ▼                ▼
   Parse Java     Generate Tests   Compile & Run
   by Method      with LangChain4j   Validate
```

## Prerequisites

- Java 17 or higher
- Maven 3.6+
- Anthropic API key (for Claude access)

## Setup

1. **Clone and navigate to project:**
   ```bash
   cd java-test-generator
   ```

2. **Set your Anthropic API key:**
   ```bash
   export ANTHROPIC_API_KEY="your-api-key-here"
   ```
   
   Or edit `src/main/resources/application.properties`:
   ```properties
   anthropic.api.key=your-api-key-here
   ```

3. **Build the project:**
   ```bash
   mvn clean package
   ```

## Usage

### Option 1: Run as Spring Boot Application

**Generate tests for a single Java file:**
```bash
mvn spring-boot:run -Dspring-boot.run.arguments="/path/to/YourClass.java"
```

**Generate tests for an entire project:**
```bash
mvn spring-boot:run -Dspring-boot.run.arguments="/path/to/java/project"
```

### Option 2: Run as JAR

```bash
java -jar target/java-test-generator-1.0.0.jar /path/to/java/project
```

### Example with Provided Demo File

Test with the included example:
```bash
mvn spring-boot:run -Dspring-boot.run.arguments="src/main/java/com/example/demo/UserService.java"
```

## How It Works

### 1. Parsing Phase
The `JavaParserService` analyzes Java files and extracts detailed information for each method:
- Method signature, parameters, return type
- Method body and annotations
- Javadoc comments
- Import statements
- Access modifiers and exceptions

### 2. Test Generation Phase
The `TestGenerationAgent` uses Claude 3.0 to generate comprehensive unit tests:
- Analyzes method context and purpose
- Creates multiple test scenarios
- Generates proper JUnit 5 test structure
- Includes Mockito mocks for dependencies
- Uses AssertJ for fluent assertions

### 3. Compilation & Validation Phase
The `TestCompilerService` compiles and validates generated tests:
- Compiles test code using Java Compiler API
- Captures compilation errors
- Attempts to execute tests
- Reports results

### 4. Self-Rectification Phase
If compilation or execution fails, the system automatically:
1. Sends error messages back to Claude
2. Requests corrected test code
3. Retries compilation (up to 3 attempts)
4. Tracks rectification attempts

## Configuration

Edit `src/main/resources/application.properties`:

```properties
# Claude API Configuration
anthropic.api.key=${ANTHROPIC_API_KEY}

# Output directory for generated tests
test.generation.output.dir=generated-tests

# Maximum rectification attempts
test.generation.max.rectification.attempts=3

# Logging levels
logging.level.com.testgen=DEBUG
```

## Output

Generated tests are saved to:
```
generated-tests/
└── com/
    └── example/
        └── demo/
            └── UserServiceTest.java
```

## Example Generated Test

For a method like:
```java
public User findById(Long userId) {
    if (userId == null || userId <= 0) {
        throw new IllegalArgumentException("User ID must be positive");
    }
    return userRepository.findById(userId);
}
```

The generator creates:
```java
@Test
@DisplayName("should_FindUser_When_ValidIdProvided")
void should_FindUser_When_ValidIdProvided() {
    // Arrange
    Long userId = 1L;
    User expectedUser = new User(userId, "test@example.com", "Test User", true);
    when(userRepository.findById(userId)).thenReturn(expectedUser);
    
    // Act
    User result = userService.findById(userId);
    
    // Assert
    assertThat(result).isNotNull();
    assertThat(result.getId()).isEqualTo(userId);
}

@Test
@DisplayName("should_ThrowException_When_NullIdProvided")
void should_ThrowException_When_NullIdProvided() {
    // Act & Assert
    assertThatThrownBy(() -> userService.findById(null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("User ID must be positive");
}
```

## Key Classes

### JavaParserService
- Parses Java files using JavaParser
- Extracts method-level metadata
- Handles large files efficiently

### TestGenerationAgent
- Integrates with Claude 3.0 via LangChain4j
- Generates context-aware unit tests
- Implements self-rectification logic

### TestCompilerService
- Compiles generated test code
- Validates test execution
- Provides detailed error feedback

### TestGenerationOrchestrator
- Coordinates the entire workflow
- Manages retry logic
- Generates summary reports

## Advantages of Method-Level Processing

1. **Memory Efficient**: Processes one method at a time instead of entire classes
2. **Better Test Quality**: More focused context for Claude to generate relevant tests
3. **Scalability**: Can handle very large Java files without memory issues
4. **Granular Control**: Individual test generation and rectification per method
5. **Parallel Processing**: Easy to extend for concurrent test generation

## Dependencies

- **JavaParser**: For parsing Java source code
- **LangChain4j**: For AI model integration
- **Claude 3.0 Sonnet**: For intelligent test generation
- **Spring Boot**: Application framework
- **JUnit 5**: Testing framework
- **Mockito**: Mocking framework
- **AssertJ**: Assertion library

## Troubleshooting

### API Key Issues
```
Error: Missing API key
Solution: Ensure ANTHROPIC_API_KEY environment variable is set
```

### Compilation Errors
```
Error: Test won't compile after 3 attempts
Solution: Check method complexity; may need manual adjustment
```

### Memory Issues
```
Error: OutOfMemoryError
Solution: Increase JVM heap size: -Xmx2g
```

## Future Enhancements

- [ ] Integration test generation
- [ ] Test coverage analysis
- [ ] Parallel processing for multiple methods
- [ ] Support for Kotlin and other JVM languages
- [ ] IDE plugin integration
- [ ] Custom test template support
- [ ] Continuous learning from successful rectifications

## License

MIT License

## Contributing

Contributions are welcome! Please submit pull requests or open issues for bugs and feature requests.

## Contact

For questions or support, please open an issue on the project repository.
