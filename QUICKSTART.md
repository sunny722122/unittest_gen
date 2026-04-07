# Quick Start Guide

Get started with the Java Unit Test Generator in 5 minutes!

## Step 1: Setup

```bash
# Clone or navigate to the project
cd java-unit-test-generator

# Set your Claude API key
export ANTHROPIC_API_KEY="sk-ant-your-key-here"
```

## Step 2: Build the Project

```bash
mvn clean install
```

## Step 3: Try the Example

Generate a test for the included Calculator example:

```bash
./run.sh generate ./example/Calculator.java
```

You'll see output like:
```
Parsing project: ./example
Found 1 classes:
  - Calculator (6 methods)

========================================
Generating test for: Calculator
========================================
✓ SUCCESS: Calculator (15234ms, 1 attempts)
  Output: generated-tests/CalculatorTest.java
```

## Step 4: View the Generated Test

```bash
cat generated-tests/CalculatorTest.java
```

## Step 5: Try Your Own Project

```bash
# Parse to see what will be processed
./run.sh parse /path/to/your/project

# Generate tests
./run.sh generate /path/to/your/project
```

## Alternative: Use REST API

Start the server:
```bash
./run.sh server
```

In another terminal:
```bash
# Generate test via API
curl -X POST http://localhost:8080/api/test-generator/generate-test \
  -H "Content-Type: application/json" \
  -d '{"filePath": "./example/Calculator.java"}'
```

## What Happens During Generation?

1. **Parse**: JavaParser extracts class structure
2. **Generate**: Claude creates a comprehensive unit test
3. **Compile**: System verifies the test compiles
4. **Rectify**: If errors exist, Claude fixes them (up to 3 attempts)
5. **Save**: Final test is saved to `generated-tests/`

## Tips

- Start with simple classes to understand the output
- Review generated tests - they're comprehensive but may need tweaking
- The self-rectification usually fixes common issues like missing imports
- Check the logs for detailed information about the generation process

## Common Issues

**"Java compiler not available"**
- Use JDK, not JRE: `export JAVA_HOME=/path/to/jdk`

**API errors**
- Verify your API key is set correctly
- Check you have API credits

**Tests don't compile after 3 attempts**
- The class might be too complex
- Check compilation errors in the output
- Manually fix and learn for future prompts

## Next Steps

- Read the full README.md for all features
- Explore configuration in application.properties
- Integrate with your CI/CD pipeline
- Customize the prompts in ClaudeApiService.java

Happy testing! 🧪
