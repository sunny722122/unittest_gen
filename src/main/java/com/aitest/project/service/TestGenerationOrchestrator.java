package com.aitest.project.service;

import com.aitest.project.agent.AgentFactory;
import com.aitest.project.agent.TestGeneratorAgent;
import com.aitest.project.controller.TestGenerationController;
import com.aitest.project.model.*;
import com.aitest.project.service.BashExecutorService;
import com.aitest.project.service.CompileCheckService;
import com.fasterxml.jackson.core.exc.StreamWriteException;
import com.fasterxml.jackson.databind.DatabindException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import javax.tools.*;
import java.time.LocalDate;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Service
public class TestGenerationOrchestrator {

    private final JavaParserService javaParserService;
    private final AgentFactory agentFactory;
    private final TestExecutionService testExecutionService;
    private final int MAX_RECTIFICATION_ATTEMPTS = 3;
    private static final Logger log = LoggerFactory.getLogger(TestGenerationOrchestrator.class);  // ← Add this
    public static String BUILD = "mvn clean package -DskipTests";
    @Autowired
    private BashExecutorService bashExecutorService;
    private CompileCheckService compileCheckService;
    // Logger logger
    //     = Logger.getLogger(
    //     TestGenerationOrchestrator.class.getName());

    public TestGenerationOrchestrator(
            JavaParserService javaParserService,
            AgentFactory agentFactory,
            TestExecutionService testExecutionService) {
        this.javaParserService = javaParserService;
        this.agentFactory = agentFactory;
        this.testExecutionService = testExecutionService;
    }

    /**
     * Generate tests for an entire project
     */
    public ProjectTestResult generateTestsForProject(String projectPath, String outputPath, String classpath) throws IOException{
        log.info("Starting test generation for project: {}", projectPath);

        ProjectTestResult projectResult = new ProjectTestResult();
        projectResult.setProjectPath(projectPath);
        bashExecutorService.startProcess();
        log.info("Start process");
        //build the project, check the porject itself is good or not
        CommandResponse responseBuildInit=bashExecutorService.executeCommand(BUILD, projectPath);
        if(responseBuildInit.getStatus()!="SUCCESS") {
            ClassTestResult errorResult = new ClassTestResult();
            errorResult.setClassName("");
            errorResult.setSuccess(false);
            errorResult.setErrorMessage("Project sent has problem, build failed : " + responseBuildInit.getError());
            projectResult.addClassResult(errorResult);

            log.info(String.format( "Project sent has problem, build failed : %s",
                    responseBuildInit.getError()));
            return projectResult;
        }
        // check test folder exist or not
        Path projTestPath=Path.of(projectPath+"/src/test");
        if(Files.exists(projTestPath) && Files.isDirectory(projTestPath)){
            ClassTestResult errorResult = new ClassTestResult();
            errorResult.setClassName("");
            errorResult.setSuccess(false);
            errorResult.setErrorMessage("Project test folder is not empty! ");
            projectResult.addClassResult(errorResult);

            log.info("Project test folder is not empty!");
            return projectResult;
        }
        // Parse the project
        List<ParsedJavaClass> classes = javaParserService.parseProject(projectPath);
        log.info("Parsed {} classes from project {}", classes.size(), projectPath);

        TestGeneratorAgent agent = agentFactory.createTestGeneratorAgent();
        if (agent == null) {
            log.info("agent is null");
            return null;
        }

        // Generate tests for each class
        for (ParsedJavaClass parsedClass : classes) {
            if (parsedClass.getClassName() == null) {
                continue;
            }
            List<ParsedMethod> classMethods=parsedClass.getMethods();
            int methodCount=classMethods.size();
            if(methodCount>2) {
                List<MethodTestResult> methodResults = generateTestForMethod(parsedClass, agent, classpath, projectPath);
                for (MethodTestResult methodResult : methodResults) {
                    try {
                        projectResult.addMethodResult(methodResult);
                    } catch (Exception e) {
                        log.info("Error generating test for class: {}, {}", parsedClass.getClassName(), e);
                        ClassTestResult errorResult = new ClassTestResult();
                        errorResult.setClassName(parsedClass.getClassName());
                        errorResult.setSuccess(false);
                        errorResult.setErrorMessage("Exception during test generation: " + e.getMessage());
                        projectResult.addClassResult(errorResult);
                    }
                }
            }else{
                //generate test code without base test
                ClassTestResult classTestResult=generateTestForClass(agent, parsedClass, classpath, projectPath);
                projectResult.addClassResult(classTestResult);
            }
        }

        log.info("Test generation completed. Success rate: {}/{}",
                projectResult.getSuccessfulTests(), projectResult.getTotalClasses());

        ObjectMapper mapper = new ObjectMapper();
        // support Java 8+ date/time types
        mapper.registerModule(new JavaTimeModule());
        // ISO dates without timestamps if you want default formatting
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        // Pretty-print for readability
        mapper.enable(SerializationFeature.INDENT_OUTPUT);

        File out = new File(projectPath + "/projecttestresult.json");
        try {
            mapper.writeValue(out, projectResult);
        } catch (StreamWriteException e) {
            throw new RuntimeException(e);
        } catch (DatabindException e) {
            throw new RuntimeException(e);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return projectResult;
    }

    /**
     * Generate test for a single class with self-rectification
     */
    public ClassTestResult generateTestForClass(TestGeneratorAgent agent, ParsedJavaClass parsedClass, String classpath, String projectPath)throws IOException{
        ClassTestResult classTestResult=new ClassTestResult();
        log.info("Generating test for class: {}", parsedClass.getClassName());
        String classSourceCode = parsedClass.getSourceCode();
        List<String> methodNames = new ArrayList<>();
        for (ParsedMethod method : parsedClass.getMethods()) {
            methodNames.add(method.getMethodName());
        }
        String methodNameList = String.join("\n", methodNames);
        String testClassFilePath=parsedClass.getFilePath();
        Path sourceDir = Paths.get(testClassFilePath.replace(".java", "").replace("/main", "/test"));
        Files.createDirectories(sourceDir);
        // if no base test file, retry
        int attemptBaseTest = 0;
        String classTestCodeGen=null;
        while (attemptBaseTest< MAX_RECTIFICATION_ATTEMPTS) {

            log.info("Rectification attempt {} for base test generation for class: {}", attemptBaseTest, parsedClass.getClassName());
            // step 1 genrate test code
            classTestCodeGen = agent.generateTestClass(
                    parsedClass.getClassName(),
                    classSourceCode,
                    methodNameList);
            log.info("AI generated test code for class: {}, {}",
                    parsedClass.getClassName(), classTestCodeGen);
            //step 2 clean code
            classTestCodeGen = cleanGeneratedCode(classTestCodeGen);
            // Determine test class name

            String testClassName = javaParserService.parseJavaCode(classTestCodeGen);
            // write code into file
            Path sourceFile = sourceDir.resolve(testClassName + ".java");
            Files.writeString(sourceFile, classTestCodeGen);
            //step 3 run build with retry to rectify code
            // Attempt to compile and run
            CommandResponse responseBuild=bashExecutorService.executeCommand(BUILD, projectPath);
//            TestExecutionResult executionResult = testExecutionService.executeTest(
//                    testClassFilePath, testClassName, basetestFileName, testCodeBaseTest, classpath, projectPath, testRunnerBuild, okPrep
//            );
            TestExecutionResult executionResult =new TestExecutionResult();
            if ("SUCCESS".equals(responseBuild.getStatus())){

                executionResult.setCommandResponses(responseBuild);

                log.info("Test compilation result: {},  test class name: {}",
                        executionResult.isCompilationSuccessful(),
                        testClassName);
                // run test
                //step 4 run test if succeed store result, else retry
                //run class test
                String testCmd = String.format("mvn test -Dtest=%s", testClassName);
                log.info("Starting test for class: {}", testClassName);
                CommandResponse responseTest=bashExecutorService.executeCommand(testCmd, projectPath);

                executionResult.setCommandResponses(responseTest);

                classTestResult.setClassName(testClassName);
                classTestResult.setSuccess(responseTest.getStatus()=="SUCCESS");
                classTestResult.setGeneratedTestCode(classTestCodeGen);
                classTestResult.setErrorMessage(responseBuild.getError());
                TestExecutionResult classTestExecutionResult=new TestExecutionResult();
                classTestExecutionResult.setTestClassName(testClassName);
                classTestExecutionResult.setCompilationSuccessful(true);
                long passed=responseTest.getStatus()=="SUCCESS"?1:0;
                long failed=responseTest.getStatus()!="SUCCESS"?1:0;
                classTestExecutionResult.setTestsPassed(passed);
                classTestExecutionResult.setTestsFailed(failed);
                classTestExecutionResult.setMessage(responseBuild.getOutput());
                classTestExecutionResult.addFailureMessages(responseBuild.getError());
                classTestResult.setExecutionResult(classTestExecutionResult);
                executionResult.setExecutionSuccessful(responseTest.getStatus()=="SUCCESS");
                log.info("Test execution result: {}, test class name: {}",
                        executionResult.isExecutionSuccessful(), testClassName);
                break;
            }else{
                //retification
                log.info("Base Test compilation result failed because of: {}",
                        responseBuild.getError());
                //retry with error information
                int nretry=6;
                String classTestCodeGenR=classTestCodeGen;
                String commandResponseError=responseBuild.getError();
                while (nretry>0) {
                    String testCodeBaseTestR = agent.rectifyTestClass(
                            classTestCodeGenR,
                            commandResponseError
                    );
                    log.info("AI generated code for file: {}, test code: {}",
                            testClassName, classTestCodeGen);
                    classTestCodeGenR = cleanGeneratedCode(testCodeBaseTestR);

                    // Determine test class name

                    String testClassNameR = javaParserService.parseJavaCode(classTestCodeGenR);
                    // write rectified code
                    Path sourceFileR = sourceDir.resolve(testClassNameR + ".java");
                    Files.writeString(sourceFileR, classTestCodeGenR);
                    // Attempt to compile and run
                    CommandResponse responseBuildR=bashExecutorService.executeCommand(BUILD, projectPath);
                    if(responseBuildR.getStatus()=="SUCCESS"){
                        executionResult.setCommandResponses(responseBuildR);
                        classTestCodeGen = classTestCodeGenR;
                        executionResult.setCompilationSuccessful(responseBuildR.getStatus()=="SUCCESS");
                        log.info("Test compilation result: {},  base test name: {}",
                                executionResult.isCompilationSuccessful(),
                                testClassNameR);
                        executionResult.setCommandResponses(responseBuildR);

                        // run test
                        //step 4 run test if succeed store result, else retry
                        //run class test
                        String testCmd = String.format("mvn test -Dtest=%s", testClassNameR);
                        log.info("Starting test for class: {}", testClassNameR);
                        CommandResponse responseTest=bashExecutorService.executeCommand(testCmd, projectPath);

                        executionResult.setCommandResponses(responseTest);
                        classTestResult.setClassName(testClassNameR);
                        classTestResult.setSuccess(responseTest.getStatus()=="SUCCESS");
                        classTestResult.setGeneratedTestCode(classTestCodeGen);
                        classTestResult.setErrorMessage(responseBuild.getError());
                        TestExecutionResult classTestExecutionResult=new TestExecutionResult();
                        classTestExecutionResult.setTestClassName(testClassNameR);
                        classTestExecutionResult.setCompilationSuccessful(true);
                        long passed=responseTest.getStatus()=="SUCCESS"?1:0;
                        long failed=responseTest.getStatus()!="SUCCESS"?1:0;
                        classTestExecutionResult.setTestsPassed(passed);
                        classTestExecutionResult.setTestsFailed(failed);
                        classTestExecutionResult.setMessage(responseBuild.getOutput());
                        classTestExecutionResult.addFailureMessages(responseBuild.getError());
                        classTestResult.setExecutionResult(classTestExecutionResult);
                        executionResult.setExecutionSuccessful(responseTest.getStatus()=="SUCCESS");
                        log.info("Test compilation result: {}, execution result: {}, test class name: {}",
                                executionResult.isCompilationSuccessful(),
                                executionResult.isExecutionSuccessful(), testClassNameR);
                        break;
                    }else{
                        classTestCodeGen= classTestCodeGenR;
                        commandResponseError=responseBuildR.getError();
                        log.info("Base Test compilation  for {} attempts result failed because of: {}",
                                nretry, commandResponseError);
                    }
                    nretry--;
                }
                attemptBaseTest++;
            }
        }
        return classTestResult;
    }

    /**
     * Generate test for a single class by methods with self-rectification
     */
    public List<MethodTestResult> generateTestForMethod(
            ParsedJavaClass parsedClass,
            TestGeneratorAgent agent,
            String classpath,
            String projectPath
//            JavaRunner testRunnerBuild,
//            boolean okPrep
    ) throws IOException{
        log.info("Generating test for class: {}", parsedClass.getClassName());

        List<MethodTestResult> results = new ArrayList<>();
        List<ParsedMethod> passedMethods = parsedClass.getMethods();
        if (passedMethods == null) {
            return null;
        }

        String classSourceCode = parsedClass.getSourceCode();
        // Split into lines
        List<String> lines = Arrays.asList(classSourceCode.split("\\r?\\n"));

        // Take first 150 lines (or fewer if code is shorter)
        List<String> first150Lines = lines.stream()
                .limit(150)
                .collect(Collectors.toList());

        // Join back into a single string
        String truncatedCode = String.join("\n", first150Lines);
        List<String> methodNames = new ArrayList<>();
        for (ParsedMethod method : passedMethods) {
            methodNames.add(method.getMethodName());
        }
        String methodNameList = String.join("\n", methodNames);
        List<String> filesInPlan = new ArrayList<>();
        List<String> baseTestFiles = new ArrayList<>();
        String classtestplan = null;
        String baseTestCode = null;
        String baseTestFilePath = null;

        // if no base test file, retry
        int attemptBaseTest = 0;
        while (baseTestFiles.isEmpty()) {
            if (attemptBaseTest >= MAX_RECTIFICATION_ATTEMPTS) {
                log.info("Max rectification attempts reached for base test generation for class: {}", parsedClass.getClassName());
                break;
            }
            attemptBaseTest++;
            log.info("Rectification attempt {} for base test generation for class: {}", attemptBaseTest, parsedClass.getClassName());
            classtestplan = agent.generateMethodsPlan(
                    parsedClass.getPackageName(),
                    parsedClass.getClassName(),
                    methodNameList,
                    truncatedCode);
            log.info("AI generated plan for class: {}, {}",
                    parsedClass.getClassName(), classtestplan);
            String fileListFromPlan = agent.getFileList(classtestplan);
            log.info("AI get file list from plan, file list return: {}", fileListFromPlan);
            // extract the list of files need to generate from plan
            filesInPlan = Arrays.asList(fileListFromPlan.split( "\\n"));
            compileCheckService.extractJavaFilenamesFromMarkdown(classtestplan);
            // find basetest files
            baseTestFiles = filesInPlan.stream()
                    .map( name -> {
                        int idx = name.lastIndexOf( '/');
                        String lastPart = (idx >= 0) ? name.substring( idx + 1) : name;
                        // remove single-quote characters
                        return lastPart.replace( "'", "");
                    })
                    .filter( name -> name.contains("BaseTest"))
                    .collect(Collectors.toList());
        }
        // find non basetest files
        List<String> nonBaseTestFiles = filesInPlan.stream()
                .filter( name -> !name.contains("BaseTest"))
                .collect(Collectors.toList());

        String testClassFilePath=parsedClass.getFilePath();
        Path sourceDir = Paths.get(testClassFilePath.replace(".java", "").replace("/main", "/test"));
        Files.createDirectories(sourceDir);
        // generate base test file
        for(String basetestFileName: baseTestFiles) {
            int nattemptBase=0;
            while(nattemptBase<MAX_RECTIFICATION_ATTEMPTS){
                //step 1 generate base class test code
                // generate test and execute
                log.info("Invoking AI agent for initial base test generation");

                String testCodeBaseTest = agent.generateBaseTestCode(
                        parsedClass.getPackageName(),
                        parsedClass.getClassName(),
                        truncatedCode,
                        basetestFileName,
                        classtestplan
                );
                log.info("AI generated code for file: {}, test code: {}",
                        basetestFileName, testCodeBaseTest);
                //step 2 clean code
                testCodeBaseTest = cleanGeneratedCode(testCodeBaseTest);
                // Determine test class name

                String testClassName = javaParserService.parseJavaCode(testCodeBaseTest);
                // write code into file
                Path sourceFile = sourceDir.resolve(testClassName + ".java");
                Files.writeString(sourceFile, testCodeBaseTest);
                //step 3 run build with retry to rectify code
                // Attempt to compile and run
                CommandResponse responseBuild=bashExecutorService.executeCommand(BUILD, projectPath);
//            TestExecutionResult executionResult = testExecutionService.executeTest(
//                    testClassFilePath, testClassName, basetestFileName, testCodeBaseTest, classpath, projectPath, testRunnerBuild, okPrep
//            );
                TestExecutionResult executionResult =new TestExecutionResult();
                if ("SUCCESS".equals(responseBuild.getStatus())){

                    executionResult.setCommandResponses(responseBuild);
                    executionResult.setCompilationSuccessful("SUCCESS".equals(responseBuild.getStatus()));
                    baseTestCode = testCodeBaseTest;
                    baseTestFilePath = basetestFileName;
                    log.info("Base Test compilation result: {}, base test name: {}",
                            executionResult.isCompilationSuccessful(),
                            baseTestFilePath);
                }else{
                    log.info("Base Test compilation result failed because of: {}",
                            responseBuild.getError());
                    //retry with error information
                    int nretry=6;
                    String commandResponseError=responseBuild.getError();
                    while (nretry>0) {
                        String testCodeBaseTestR = agent.rectifyBaseTestMethod(
                                testCodeBaseTest,
                                commandResponseError
                        );
                        log.info("AI generated code for file: {}, test code: {}",
                                basetestFileName, testCodeBaseTestR);
                        testCodeBaseTestR = cleanGeneratedCode(testCodeBaseTestR);

                        // Determine test class name

                        String testClassNameR = javaParserService.parseJavaCode(testCodeBaseTestR);
                        // write rectified code
                        Path sourceFileR = sourceDir.resolve(testClassNameR + ".java");
                        Files.writeString(sourceFile, testCodeBaseTestR);
                        // Attempt to compile and run
                        CommandResponse responseBuildR=bashExecutorService.executeCommand(BUILD, projectPath);
                        if(responseBuildR.getStatus()=="SUCCESS"){
                            executionResult.setCommandResponses(responseBuild);
                            executionResult.setCompilationSuccessful(responseBuildR.getStatus()=="SUCCESS");
                            baseTestCode = testCodeBaseTestR;
                            baseTestFilePath = basetestFileName;
                            log.info("Base Test compilation result: {},  base test name: {}",
                                    executionResult.isCompilationSuccessful(),
                                    baseTestFilePath);
                            break;
                        }else{
                            testCodeBaseTest= testCodeBaseTestR;
                            commandResponseError=responseBuildR.getError();
                            log.info("Base Test compilation  for {} attempts result failed because of: {}",
                                    nretry, commandResponseError);
                        }
                        nretry--;
                    }

                }
                //step 4 run test if succeed store result, else retry
                //run class test
                String testCmd = String.format("mvn test -Dtest=%s", testClassName);
                log.info("Starting test for class: {}", testClassName);
                CommandResponse responseTest=bashExecutorService.executeCommand(testCmd, projectPath);
                if(responseTest.getStatus()=="SUCCESS"){
                    executionResult.setCommandResponses(responseTest);
                    executionResult.setExecutionSuccessful(responseTest.getStatus()=="SUCCESS");
                    baseTestCode = baseTestCode;
                    baseTestFilePath = basetestFileName;
                    log.info("Base Test compilation result: {}, execution result: {}, base test name: {}",
                            executionResult.isCompilationSuccessful(),
                            executionResult.isExecutionSuccessful(), baseTestFilePath);
                    break;
                }else{
                    //regenerate
                    nattemptBase++;
                }
            }
        }
        //generate specific method test class code
        for(ParsedMethod method:passedMethods){
            MethodTestResult result=new MethodTestResult();
            result.setClassName(parsedClass.getClassName());
            result.setPackageName(parsedClass.getPackageName());

            // Prepare method details
            String methodDetails = method.getMethodCode(); //formatSingleMethodDetails(method);
            // generate test code for method, build and test with retry
            result=genBuildTestCode(testClassFilePath, parsedClass.getPackageName(), parsedClass.getClassName(),
                    truncatedCode, method.getMethodName()
                    , methodDetails,
                    agent, projectPath, baseTestCode, sourceDir);
////
////            // Initial test generation
////            log.info("Invoking AI agent for initial test generation for method {}", method.getMethodName());
////            String testCode = agent.generateTestMethod(
////                    parsedClass.getPackageName(),
////                    parsedClass.getClassName(),
////                    method.getMethodName(),
////                    truncatedCode,
////                    methodDetails,
////                    baseTestCode
////            );
////
////            testCode = cleanGeneratedCode(testCode);
////            result.setGeneratedTestCode(testCode);
////            log.info("AI generated code for method: {}, test code: {}",
////                    method.getMethodName(), testCode);
////            String testClassName = javaParserService.parseJavaCode(testCode);
////            // Determine test class name
////    //        String testClassName = parsedClass.getPackageName() + "." +
////    //                parsedClass.getClassName();
////
////            // Attempt to compile and run
////            TestExecutionResult executionResult = testExecutionService.executeTest(
////                    testClassFilePath, testClassName, method.getMethodName(), testCode, classpath, projectPath, testRunnerBuild, okPrep
////            );
////
////            // Self-rectification loop
////            int attempt = 0;
////            while (!executionResult.isCompilationSuccessful() || !executionResult.isExecutionSuccessful()) {
////                if (attempt >= MAX_RECTIFICATION_ATTEMPTS) {
////                    log.info("Max rectification attempts reached for class: {}, method: {}", parsedClass.getClassName(), method.getMethodName());
////                    result.setSuccess(false);
////                    result.setErrorMessage("Failed after " + MAX_RECTIFICATION_ATTEMPTS + " rectification attempts");
////                    result.setFinalTestCode(testCode);
////                    result.setExecutionResult(executionResult);
////                    results.add(result);
////                    break;
////                }
////
////                attempt++;
////                log.info("Rectification attempt {} for class: {}, method: {}", attempt, parsedClass.getClassName(), method.getMethodName());
////
////                // Prepare error information
////                String errors = formatErrors(executionResult);
////
////                // Invoke rectification
////                log.info("Invoking AI agent for test rectification");
////                testCode = agent.rectifyTestMethod(testCode, errors, methodDetails);
////                testCode = cleanGeneratedCode(testCode);
////
////                // Re-compile and run
////                executionResult = testExecutionService.executeTest(
////                        testClassFilePath,
////                        testClassName,
////                        method.getMethodName(),
////                        testCode,
////                        classpath,
////                        projectPath,
////                        testRunnerBuild,
////                        okPrep);
////                }
//
//                // Success!
//                log.info("Successfully generated and verified test for class: {}, method: {}", parsedClass.getClassName(), method.getMethodName());
//                result.setSuccess(true);
//                result.setFinalTestCode(testCode);
//                result.setExecutionResult(executionResult);
//                result.setRectificationAttempts(attempt);

                results.add(result);
        }
        return results;
    }

    /**
     * Generate test code build and run with retry
     */
    private MethodTestResult genBuildTestCode(String basetestFileName, String packageName, String className,
                                                 String truncatedCode, String methodName, String methodDetails,
                                                 TestGeneratorAgent agent, String projectPath, String baseTestCode,
                                              Path sourceDir) throws IOException{
        String baseTestFilePath = null;
        String testFilePath=null;
        MethodTestResult executionResult =new MethodTestResult();
        int nattemptBase=0;
        while(nattemptBase<MAX_RECTIFICATION_ATTEMPTS){
            //step 1 generate base class test code
            // generate test and execute
            log.info("Invoking AI agent for initial base test generation");

//            String testCodeBaseTest = agent.generateBaseTestCode(
//                    packageName,
//                    className,
//                    truncatedCode,
//                    basetestFileName,
//                    classtestplan
//            );
            String testCode=null;
            if(baseTestCode==null){
                testCode = agent.generateTestMethodNoBase(
                        packageName,
                        className,
                        methodName,
                        truncatedCode,
                        methodDetails
                );
            }else {
                testCode = agent.generateTestMethod(
                        packageName,
                        className,
                        methodName,
                        truncatedCode,
                        methodDetails,
                        baseTestCode
                );
            }
            log.info("AI generated code for file: {}, test code: {}",
                    basetestFileName, testCode);
            //step 2 clean code
            testCode = cleanGeneratedCode(testCode);
            // Determine test class name

            String testClassName = javaParserService.parseJavaCode(testCode);
            // write code into file
            Path sourceFile = sourceDir.resolve(testClassName + ".java");
            Files.writeString(sourceFile, testCode);
            //step 3 run build with retry to rectify code
            // Attempt to compile and run
            CommandResponse responseBuild=bashExecutorService.executeCommand(BUILD, projectPath);
//            TestExecutionResult executionResult = testExecutionService.executeTest(
//                    testClassFilePath, testClassName, basetestFileName, testCodeBaseTest, classpath, projectPath, testRunnerBuild, okPrep
//            );

            if ("SUCCESS".equals(responseBuild.getStatus())){

                executionResult.setCommandResponses(responseBuild);
                executionResult.setCompilationSuccessful("SUCCESS".equals(responseBuild.getStatus()));
                testCode = testCode;
                testFilePath = basetestFileName;
                log.info("Base Test compilation result: {},base test name: {}",
                        executionResult.isCompilationSuccessful(),
                        baseTestFilePath);
            }else{
                log.info("Base Test compilation result failed because of: {}",
                        responseBuild.getError());
                //retry with error information
                int nretry=6;
                String commandResponseError=responseBuild.getError();
                while (nretry>0) {
                    String testCodeBaseTestR = agent.rectifyBaseTestMethod(
                            testCode,
                            commandResponseError
                    );
                    log.info("AI generated code for file: {}, test code: {}",
                            basetestFileName, testCodeBaseTestR);
                    testCodeBaseTestR = cleanGeneratedCode(testCodeBaseTestR);

                    // Determine test class name

                    String testClassNameR = javaParserService.parseJavaCode(testCodeBaseTestR);
                    Path sourceFileR = sourceDir.resolve(testClassNameR + ".java");
                    Files.writeString(sourceFile, testCodeBaseTestR);
                    // Attempt to compile and run
                    CommandResponse responseBuildR=bashExecutorService.executeCommand(BUILD, projectPath);
                    if(responseBuildR.getStatus()=="SUCCESS"){
                        executionResult.setCommandResponses(responseBuild);
                        executionResult.setCompilationSuccessful(responseBuildR.getStatus()=="SUCCESS");
                        baseTestCode = testCodeBaseTestR;
                        baseTestFilePath = basetestFileName;
                        log.info("Base Test compilation result: {},base test name: {}",
                                executionResult.isCompilationSuccessful(),
                                baseTestFilePath);
                        break;
                    }else{
                        testCode= testCodeBaseTestR;
                        commandResponseError=responseBuildR.getError();
                        log.info("Base Test compilation  for {} attempts result failed because of: {}",
                                nretry, commandResponseError);
                    }
                    nretry--;
                }

            }
            //step 4 run test if succeed store result, else retry
            //run class test
            String testCmd = String.format("mvn test -Dtest=%s", testClassName);
            log.info("Starting test for class: {}", testClassName);
            CommandResponse responseTest=bashExecutorService.executeCommand(testCmd, projectPath);
            if(responseTest.getStatus()=="SUCCESS"){
                executionResult.setCommandResponses(responseTest);
                executionResult.setExecutionSuccessful(responseTest.getStatus()=="SUCCESS");
                baseTestCode = baseTestCode;
                baseTestFilePath = basetestFileName;
                log.info("Base Test compilation result: {}, execution result: {}, base test name: {}",
                        executionResult.isCompilationSuccessful(),
                        executionResult.isExecutionSuccessful(), baseTestFilePath);
                break;
            }else{
                //regenerate
                nattemptBase++;
            }
        }
        return executionResult;
    }

    /**
     * Format method details for AI prompt
     */
    private String formatMethodDetails(List<ParsedMethod> methods) {
        return methods.stream()
                .filter( m -> m.isPublic() || !m.isPrivate())
                .map( m -> String.format(
                        "Method: %s\nReturn Type: %s\nParameters: %s\nSignature: %s\n",
                        m.getMethodName(),
                        m.getReturnType(),
                        String.join(", ", m.getParameters()),
                        m.getMethodSignature()
                ))
                .collect(Collectors.joining("\n---\n"));
    }

    /**
     * Format single method details for AI prompt
     */
    private String formatSingleMethodDetails(ParsedMethod method) {
        return String.format(
                "Method: %s\nReturn Type: %s\nParameters: %s\nSignature: %s\nSource Code: %s\n",
                method.getMethodName(),
                method.getReturnType(),
                String.join(", ", method.getParameters()),
                method.getMethodSignature(),
                method.getMethodCode()
        );
    }
    /**
     * Format errors for rectification prompt
     */
    private String formatErrors(TestExecutionResult result) {
        StringBuilder errors = new StringBuilder();

        if (!result.isCompilationSuccessful()) {
            errors.append("COMPILATION ERRORS:\n");
            result.getCompilationErrors().forEach(error ->
                    errors.append("- ").append(error).append("\n")
            );
        }

        if (!result.isExecutionSuccessful() && result.isCompilationSuccessful()) {
            errors.append("\nTEST EXECUTION FAILURES:\n");
            result.getFailureMessages().forEach(failure ->
                    errors.append("- ").append(failure).append("\n")
            );
            errors.append(String.format(
                    "\nTests Run: %d, Passed: %d, Failed: %d\n",
                    result.getTestsRun(),
                    result.getTestsPassed(),
                    result.getTestsFailed()
            ));
        }

        return errors.toString();
    }

    /**
     * Clean up generated code (remove markdown formatting if present)
     */
    private String cleanGeneratedCode(String code) {
        // Remove markdown code blocks
//        code = code.replaceAll("```java\\s*", "");
//        code = code.replaceAll("```\\s*$", "");
//        code = code.trim();
//        return code;
        // Extract just the content between ```java ... ```
        Pattern p = Pattern.compile("```(?:java)?\\s*\\n(.*?)```", Pattern.DOTALL);
        Matcher m = p.matcher(code);
        if (m.find()) return m.group(1).trim();
        // Fallback: strip all ``` markers and trim
        return code.replaceAll("```(?:java)?", "").replaceAll("```", "").trim();
    }
}