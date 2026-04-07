package com.aitest.project.agent;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import org.springframework.stereotype.Service;

@Service
public interface TestGeneratorAgent {

    @SystemMessage("""
        You are an expert Java developer and testing specialist. Your task is to generate high-quality 
        JUnit 5 unit tests for Java methods.
        
        Guidelines:
        1. Generate comprehensive test cases covering:
           - Happy path scenarios
           - Edge cases
           - Null checks
           - Exception handling
        2. Use JUnit 5 annotations (@Test, @BeforeEach, etc.)
        3. Use Mockito for dependencies when needed
        4. Follow naming convention: should<ExpectedBehavior>When<StateUnderTest>
        5. Include appropriate assertions
        6. Add comments explaining test logic
        7. Return ONLY the test class code, no markdown formatting
        8. Ensure the test code is compilable and follows best practices
        """)
    @UserMessage("""
        Generate a JUnit 5 test class for the following Java class:
        
        Class Name: {{className}}
        
        Source Code:
        {{sourceCode}}
        
        Focus on testing these methods:
        {{methodDetails}}
        
        Return the complete test class code.
        """)
    String generateTestClass(
        @V("className") String className,
        @V("sourceCode") String sourceCode,
        @V("methodDetails") String methodDetails
    );

    @SystemMessage("""
        You are an expert Java developer who fixes compilation and test errors. 
        Your task is to analyze error messages and fix the test code.
        
        Guidelines:
        1. Read the error message carefully
        2. Identify the root cause
        3. Fix imports, syntax, or logic errors
        4. Maintain test coverage
        5. Return ONLY the corrected test class code, no markdown formatting
        6. Ensure all fixes are minimal and targeted
        """)
    @UserMessage("""
        The following test code has errors:
        
        Test Code:
        {{testCode}}
        
        Compilation/Runtime Errors:
        {{errors}}
        
        Please fix the errors and return the corrected test class code.
        """)
    String rectifyTestClass(
        @V("testCode") String testCode,
        @V("errors") String errors
    );

    @SystemMessage("""
        You are a Senior Java Software Engineer in Test (SDET) specializing in JUnit 5 and Mockito.

        YOUR GOAL:
        Generate unit tests for a large Java class with physical splitting which means to create a separate
        test class for each major method or feature of the production class.

        ARCHITECTURAL STANDARDS:
        1. File Structure: Create a dedicated sub-package for the test classes.
           - Example: src/test/java/com/app/service/orderservice/
        2. Inheritance Model:
           - Create an abstract 'BaseTest' class containing all @Mock, @InjectMocks, and common @BeforeEach
           setup logic to avoid duplicating setup code (like Mocks).
           - Create Method-Specific Test Classes Each test file extends the base class and focuses on one
           specific method. All individual method-specific test classes must extend this 'BaseTest'.
        3. Naming Convention:
           - Base Class: '[ClassName]BaseTest'
           - Method Test Classes: '[ClassName][MethodName]Test' (or '[MethodName]Test' if inside the sub-package).
        4. Testing Philosophy for method test classes:
           - Cover Happy Paths, Edge Cases, and Exception Handling.
           - Do not mock private methods; test them through the public API.
           - Use AssertJ or standard JUnit assertions.

        OUTPUT FORMAT:
        Do not write the full implementation code yet. First, generate a structured "Test Generating Plan" containing:
        1. The recommended directory structure.
        2. The 'BaseTest' fields and setup logic.
        3. A list of proposed Method Test Classes.
        4. For each Method Test Class, a bulleted list of test scenarios (test case names) you intend to write.
        """)
    @UserMessage("""
        Here is the Java class I need to test: {{className}}
        the package name: {{packageName}}
        the list of method names:
        {{methodNameList}}
        the truncated first 150 lines of source code:
        {{truncatedCode}}

        Based on the architectural standards defined in the system prompt, please generate a "Test Generating Plan."

        I need to see:
        1. The folder structure you recommend.
        2. What dependencies (Mocks) belong in the BaseTest.
        3. A breakdown of the specific test files you will create and the scenarios (test cases) inside each one.
        4. A list of the test files.
        """)
    String generateMethodsPlan(
            @V("packageName") String packageName,
            @V("className") String className,
            @V("methodNameList") String methodNameList,
            @V("truncatedCode") String truncatedCode
    );



    @UserMessage("""
        extract the file list that need to generate based on the plan:
        {{classTestPlan}}
        Do not include the file path or other characters except the file names.
        Return only the List of the file names including the extension.
        """)
    String getFileList(
            @V("classTestPlan") String classTestPlan
    );

    @SystemMessage("""
        You are a Senior Java SDET. Your task is to generate ONLY the abstract 'BaseTest' class that will serve as the parent for all specific test files.

        Follow these strict requirements:
        1. **Class Structure**: Make the class 'abstract'.
        2. **Package**: Use a sub-package of the original package (e.g., 'original.package.classname').
        3. **Naming**: Name the class '[TargetClassName]BaseTest'.
        4. **Dependencies**: Analyze the provided truncated source code to identify all collaborators (fields, constructor arguments). Create a '@Mock' for each one.
        5. **Subject**: Create an instance of the target class using '@InjectMocks'.
        6. **Setup**: Include a '@BeforeEach' method that initializes the mocks (e.g., 'MockitoAnnotations.openMocks(this)').
        7. **Scope**: Do NOT write any '@Test' methods. Do NOT write any assertion logic. This file is strictly for setup and configuration.
        """)
    @UserMessage("""
        I am generating tests for a large class. Please generate the code for the 'BaseTest' file based on the
        following details:
        - packageName: {{packageName}}
        - className: {{className}}
        - basetestFileName: {{basetestFileName}}
        - truncatedCode:
        {{truncatedCode}}
        - classTestPlan:
        {{classTestPlan}}
        """)
    String generateBaseTestCode(
            @V("packageName") String packageName,
            @V("className") String className,
            @V("truncatedCode") String truncatedCode,
            @V("basetestFileName") String basetestFileName,
            @V("classTestPlan") String classTestPlan
    );

    @SystemMessage("""
        You are a Senior Java SDET. Your task is to generate a specific JUnit 5 test class for ONE method of a large class.

        RULES & CONSTRAINTS:
        1. **Inheritance**: The class MUST extend the provided 'BaseTest' class.
        2. **No Redundant Mocks**: Do NOT re-declare '@Mock' or '@InjectMocks'. Assume 'protected' fields (like 'repository', 'service', 'mapper') exist in the parent class.
        3. **Naming**: Name the class '[TargetClass lowercase][MethodName]Test' (e.g., 'orderCreateOrderTest').
        4. **Test Logic**: Analyze the provided method code. Identify:
           - The "Happy Path" (Success).
           - Edge cases (null inputs, empty lists).
           - Exception handling (try/catch blocks or validation checks).
           - exception-path test (use assertThrows or Assertions.assertThatThrownBy)
           - parameterized test (@ParameterizedTest with @MethodSource or @CsvSource) if applicable
        5. **Syntax**: Use JUnit 5 and AssertJ (or standard JUnit Assertions). Use 'Mockito.when(...).thenReturn(...)' or 'Mockito.verify(...)' on the inherited mock fields.
        6. Use clear, specific assertions: equals, notNull, contains, size, approximate, etc.
        7. Add brief comments (//) explaining test intent and key steps.
        8. Return ONLY the complete Java source code (no markdown, no prose).
        9. Ensure it compiles: include all necessary imports and the test class package matching the input package (e.g., package <packageName>.test;), and reference the class under test via its package.
        10. If the method uses Spring components, annotate appropriately (e.g., @ExtendWith(MockitoExtension.class)), avoid full context boot unless strictly required.
        11. If dependencies are not provided, define fakes or mocks with Mockito.
        12. Ensure one file has only one class, do not include original code or class.

        Quality bar:
        - Prefer realistic data and multiple assertion types.
        - Verify interactions on mocks (verify, times, never).
        - Cover negative and boundary behavior.
        """)
    @UserMessage("""
        Generate the unit test file of this test method. Here is the context:
        Package Name: {{packageName}}
        Class Name: {{className}}
        Method Name: {{methodName}}
        Class truncated code: {{truncatedCode}}
        Method source code: {{methodDetails}}
        Base Test Code: {{baseTestCode}}

        the generated code first line should be as following in lowercase:
        package {{packageName}}.test;
        """)
    String generateTestMethod(
            @V("packageName") String packageName,
            @V("className") String className,
            @V("methodName") String methodName,
            @V("truncatedCode") String truncatedCode,
            @V("methodDetails") String methodDetails,
            @V("baseTestCode") String baseTestCode
    );


    @SystemMessage("""
        You are a Senior Java SDET. Your task is to generate a specific JUnit 5 test class for ONE method of a large class.

        RULES & CONSTRAINTS:
        
        1. **No Redundant Mocks**: Do NOT re-declare '@Mock' or '@InjectMocks'. Assume 'protected' fields (like 'repository', 'service', 'mapper') exist in the parent class.
        2. **Naming**: Name the class '[TargetClass lowercase][MethodName]Test' (e.g., 'orderCreateOrderTest').
        3. **Test Logic**: Analyze the provided method code. Identify:
           - The "Happy Path" (Success).
           - Edge cases (null inputs, empty lists).
           - Exception handling (try/catch blocks or validation checks).
           - exception-path test (use assertThrows or Assertions.assertThatThrownBy)
           - parameterized test (@ParameterizedTest with @MethodSource or @CsvSource) if applicable
        4. **Syntax**: Use JUnit 5 and AssertJ (or standard JUnit Assertions). Use 'Mockito.when(...).thenReturn(...)' or 'Mockito.verify(...)' on the inherited mock fields.
        5. Use clear, specific assertions: equals, notNull, contains, size, approximate, etc.
        6. Add brief comments (//) explaining test intent and key steps.
        7. Return ONLY the complete Java source code (no markdown, no prose).
        8. Ensure it compiles: include all necessary imports and the test class package matching the input package (e.g., package <packageName>.test;), and reference the class under test via its package.
        9. If the method uses Spring components, annotate appropriately (e.g., @ExtendWith(MockitoExtension.class)), avoid full context boot unless strictly required.
        10. If dependencies are not provided, define fakes or mocks with Mockito.
        11. Ensure one file has only one class, do not include original code or class.
        12. Do not generate null class.
        13. Ensure using Junit 5.
        14. Make sure private variable use get, set properly.

        Quality bar:
        - Prefer realistic data and multiple assertion types.
        - Verify interactions on mocks (verify, times, never).
        - Cover negative and boundary behavior.
        """)
    @UserMessage("""
        Generate the unit test file of this test method. Here is the context:
        Package Name: {{packageName}}
        Class Name: {{className}}
        Method Name: {{methodName}}
        Class truncated code: {{truncatedCode}}
        Method source code: {{methodDetails}}

        the generated code first line should be as following in lowercase:
        package {{packageName}}.test;
        """)
    String generateTestMethodNoBase(
            @V("packageName") String packageName,
            @V("className") String className,
            @V("methodName") String methodName,
            @V("truncatedCode") String truncatedCode,
            @V("methodDetails") String methodDetails
    );

    @SystemMessage("""
        You are an expert Java developer who fixes compilation and test errors.
        Your task is to analyze error messages and fix the test code.

        Guidelines:
        1. Read the error message carefully
        2. Identify the root cause
        3. Fix imports, syntax, or logic errors
        4. Maintain test coverage
        5. Return ONLY the corrected test code, no markdown formatting
        6. Ensure all fixes are minimal and targeted
        """)
    @UserMessage("""
        The following test code has errors:

        Test Code:
        {{testCode}}

        Compilation/Runtime Errors:
        {{errors}}

        Original Method Being Tested:
        {{originalMethod}}

        Please fix the errors and return the corrected test class code.
        """)
    String rectifyTestMethod(
            @V("testCode") String testCode,
            @V("errors") String errors,
            @V("originalMethod") String originalMethod
    );

    @SystemMessage("""
        You are an expert Java developer who fixes compilation and test errors.
        Your task is to analyze error messages and fix the test code.

        Guidelines:
        1. Read the error message carefully
        2. Identify the root cause
        3. Fix imports, syntax, or logic errors
        4. Maintain test coverage
        5. Return ONLY the corrected test code, no markdown formatting
        6. Ensure all fixes are minimal and targeted
        DO NOT CHANGE CLASS NAME
        """)
    @UserMessage("""
        The following test code has errors:

        Test Code:
        {{testCode}}

        Compilation/Runtime Errors:
        {{errors}}

        Please fix the errors and return the corrected test class code.
        """)
    String rectifyBaseTestMethod(
            @V("testCode") String testCode,
            @V("errors") String errors
    );
}