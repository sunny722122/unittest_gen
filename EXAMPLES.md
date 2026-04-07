# Usage Examples

Comprehensive examples showing different ways to use the Java Unit Test Generator.

## Example 1: Single File Generation (CLI)

Generate a test for one Java file:

```bash
./run.sh generate ./example/Calculator.java
```

**Output:**
```
========================================
Generating test for: Calculator
========================================
Attempt 1: Generating initial test...
Compilation check: SUCCESS
✓ SUCCESS: Calculator (12.5s, 1 attempts)
  Output: generated-tests/CalculatorTest.java
  Tests: 8 passed, 0 failed
```

## Example 2: Full Project Generation (CLI)

Generate tests for all classes in a project:

```bash
./run.sh generate /path/to/my-java-project/src/main/java
```

**Output:**
```
Found 15 classes

========================================
Generating test for: UserService
========================================
✓ SUCCESS: UserService (18.2s, 2 attempts)

========================================
Generating test for: OrderProcessor
========================================
✓ SUCCESS: OrderProcessor (15.7s, 1 attempts)

... (13 more classes)

========================================
Summary:
  Total classes: 15
  Successful: 14
  Failed: 1
  Total time: 245,123ms
  Average time: 16,341ms
========================================
```

## Example 3: REST API Usage

### Start the Server

```bash
./run.sh server
```

### Parse Project (GET structure)

```bash
curl -X POST http://localhost:8080/api/test-generator/parse-project \
  -H "Content-Type: application/json" \
  -d '{
    "projectPath": "/path/to/project/src/main/java"
  }' | jq
```

**Response:**
```json
{
  "success": true,
  "classCount": 5,
  "classes": [
    {
      "className": "Calculator",
      "packageName": "com.example",
      "methods": [
        {
          "methodName": "add",
          "returnType": "int",
          "parameters": ["int a", "int b"]
        }
      ]
    }
  ]
}
```

### Generate Test for Single Class

```bash
curl -X POST http://localhost:8080/api/test-generator/generate-test \
  -H "Content-Type: application/json" \
  -d '{
    "filePath": "/path/to/Calculator.java"
  }' | jq
```

**Response:**
```json
{
  "className": "Calculator",
  "success": true,
  "attempts": 1,
  "outputPath": "generated-tests/CalculatorTest.java",
  "testsPassed": 8,
  "testsFailed": 0,
  "duration": 12543,
  "generatedTest": "package com.example;\n\nimport org.junit..."
}
```

### Generate Tests for Entire Project

```bash
curl -X POST http://localhost:8080/api/test-generator/generate-project-tests \
  -H "Content-Type: application/json" \
  -d '{
    "projectPath": "/path/to/project/src/main/java"
  }' | jq
```

**Response:**
```json
{
  "success": true,
  "totalClasses": 5,
  "successCount": 5,
  "failureCount": 0,
  "results": [
    {
      "className": "Calculator",
      "success": true,
      "attempts": 1,
      "duration": 12543
    }
  ]
}
```

## Example 4: Self-Rectification in Action

When a test fails to compile, the system automatically fixes it:

**Initial Generation (Attempt 1):**
```java
// Missing import for ArrayList
public class UserServiceTest {
    private List<User> users = new ArrayList<>();  // Compilation error!
}
```

**Compilation Error:**
```
Error on line 5: cannot find symbol
  symbol:   class ArrayList
  location: class UserServiceTest
```

**Rectification (Attempt 2):**
```java
import java.util.ArrayList;  // Import added!
import java.util.List;

public class UserServiceTest {
    private List<User> users = new ArrayList<>();  // Fixed!
}
```

**Result:** ✓ SUCCESS after 2 attempts

## Example 5: Complex Class with Dependencies

**Input Class:**
```java
public class OrderService {
    private final OrderRepository repository;
    private final PaymentProcessor paymentProcessor;
    private final EmailService emailService;
    
    public Order createOrder(User user, List<Item> items) {
        Order order = new Order(user, items);
        order = repository.save(order);
        paymentProcessor.process(order);
        emailService.sendConfirmation(order);
        return order;
    }
}
```

**Generated Test:**
```java
@ExtendWith(MockitoExtension.class)
class OrderServiceTest {
    
    @Mock
    private OrderRepository repository;
    
    @Mock
    private PaymentProcessor paymentProcessor;
    
    @Mock
    private EmailService emailService;
    
    @InjectMocks
    private OrderService orderService;
    
    @Test
    @DisplayName("Should create order and send confirmation")
    void testCreateOrder() {
        // Given
        User user = new User("john@example.com");
        List<Item> items = List.of(new Item("Product", 100.0));
        Order savedOrder = new Order(user, items);
        
        when(repository.save(any(Order.class))).thenReturn(savedOrder);
        
        // When
        Order result = orderService.createOrder(user, items);
        
        // Then
        assertNotNull(result);
        verify(repository).save(any(Order.class));
        verify(paymentProcessor).process(savedOrder);
        verify(emailService).sendConfirmation(savedOrder);
    }
}
```

## Example 6: Integration with CI/CD

### GitHub Actions

```yaml
name: Generate Tests
on: [push]

jobs:
  generate-tests:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v3
      
      - name: Set up JDK 17
        uses: actions/setup-java@v3
        with:
          java-version: '17'
          
      - name: Generate Tests
        env:
          ANTHROPIC_API_KEY: ${{ secrets.ANTHROPIC_API_KEY }}
        run: |
          cd java-unit-test-generator
          mvn clean install
          ./run.sh generate ../src/main/java
          
      - name: Upload Generated Tests
        uses: actions/upload-artifact@v3
        with:
          name: generated-tests
          path: generated-tests/
```

### Jenkins Pipeline

```groovy
pipeline {
    agent any
    
    environment {
        ANTHROPIC_API_KEY = credentials('anthropic-api-key')
    }
    
    stages {
        stage('Generate Tests') {
            steps {
                sh '''
                    cd java-unit-test-generator
                    mvn clean install
                    ./run.sh generate ${WORKSPACE}/src/main/java
                '''
            }
        }
        
        stage('Archive Tests') {
            steps {
                archiveArtifacts artifacts: 'generated-tests/**/*.java'
            }
        }
    }
}
```

## Example 7: Customizing Configuration

Create `application-custom.properties`:

```properties
# Use more powerful model
claude.model=claude-opus-4-20250514
claude.max.tokens=8000

# More aggressive rectification
test.generation.max.retries=5

# Custom output directory
test.generation.output.dir=/tmp/my-tests

# Skip compilation for faster generation
test.generation.compile.check=false
```

Run with custom config:
```bash
mvn spring-boot:run -Dspring-boot.run.profiles=custom
```

## Example 8: Batch Processing Script

Create a script to process multiple projects:

```bash
#!/bin/bash

PROJECTS=(
    "/path/to/project1"
    "/path/to/project2"
    "/path/to/project3"
)

for project in "${PROJECTS[@]}"; do
    echo "Processing: $project"
    ./run.sh generate "$project/src/main/java"
    
    # Copy tests to project
    cp -r generated-tests "$project/src/test/java/"
    
    echo "Completed: $project"
    echo "---"
done
```

## Example 9: Using as a Library

Integrate into your own Java application:

```java
import com.testgen.service.*;
import com.testgen.model.*;

public class MyApp {
    public static void main(String[] args) {
        // Initialize services
        JavaParserService parser = new JavaParserService();
        ClaudeApiService claude = new ClaudeApiService();
        TestCompilationService compiler = new TestCompilationService();
        TestGeneratorOrchestrator orchestrator = new TestGeneratorOrchestrator(
            parser, claude, compiler, new TestExecutionService()
        );
        
        // Parse a class
        ClassInfo classInfo = parser.parseJavaFile(new File("MyClass.java"));
        
        // Generate test
        TestGenerationResult result = orchestrator.generateTestWithRectification(classInfo);
        
        if (result.isSuccess()) {
            System.out.println("Test generated: " + result.getOutputPath());
        } else {
            System.err.println("Failed: " + result.getErrorMessage());
        }
    }
}
```

## Pro Tips

1. **Start Small**: Test with a few simple classes first
2. **Review Generated Tests**: Claude does great work, but review is important
3. **Iterate on Prompts**: Modify `ClaudeApiService.buildTestGenerationPrompt()` for your needs
4. **Use Compilation Check**: It catches most issues automatically
5. **Monitor API Usage**: Keep track of Claude API costs for large projects
6. **Version Control**: Commit generated tests and review them like any code
7. **Customize Retries**: Adjust based on your project complexity

## Troubleshooting Examples

### Problem: Tests generate but don't compile locally

```bash
# Check your classpath
mvn dependency:build-classpath

# Ensure you're using JDK
java -version  # Should show "java version", not "openjdk"
```

### Problem: API rate limits

```bash
# Add delays between requests (modify orchestrator)
# Or process in smaller batches
./run.sh generate ./src/main/java/com/example/package1
# Wait a bit
./run.sh generate ./src/main/java/com/example/package2
```

### Problem: Tests too generic

Enhance the prompt in `ClaudeApiService.java`:
```java
private String buildTestGenerationPrompt(String classContext, String className) {
    return """
        ... existing prompt ...
        
        Additional requirements for our project:
        - Use AssertJ for assertions
        - Follow our naming convention: test_methodName_scenario
        - Include @Tag("unit") annotations
        - Mock all external dependencies
        
        Class to test:
        %s
        """.formatted(classContext);
}
```

---

For more examples and updates, check the GitHub repository!
