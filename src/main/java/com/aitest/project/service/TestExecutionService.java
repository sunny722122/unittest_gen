package com.aitest.project.service;

import lombok.extern.slf4j.Slf4j;
import com.aitest.project.agent.AgentFactory;
import com.aitest.project.agent.TestGeneratorAgent;
import com.aitest.project.controller.TestGenerationController;
import com.aitest.project.model.*;
import org.junit.platform.launcher.Launcher;
import org.junit.platform.launcher.LauncherDiscoveryRequest;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.launcher.listeners.TestExecutionSummary;
import org.springframework.stereotype.Service;

import javax.tools.*;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

@Service
@Slf4j
public class TestExecutionService {

    private static final String COMPILE_OUTPUT_DIR = "target/test-classes-generated";

    /**
     * Get file path
     */
    public Path GetFilePath(String className, String fileName) {
        try {
            // Create output directory
            Path outputPath = Paths.get(COMPILE_OUTPUT_DIR);
            Files.createDirectories(outputPath);

            // Write source file
            String packagePath = className.substring(0, className.lastIndexOf('.')).replace('.', '/');
            String simpleClassName = className.substring(className.lastIndexOf('.') + 1);
            Path sourceDir = outputPath.resolve(packagePath);
            sourceDir = sourceDir.resolve(simpleClassName);
            Files.createDirectories(sourceDir);

            Path sourceFile = sourceDir.resolve(simpleClassName + ".java");
//            Path sourceFile = sourceDir.resolve(fileName);
            return sourceFile;
        } catch (IOException e) {
            log.error(String.format("Error get file path for class: %s, filename: %s, error: %s", className, fileName, e));
            return null;
        }
    }

    /**
     * @param root
     * @return
     * @throws java.io.IOException
     */
    public static List<File> collectAllFiles(Path root) throws java.io.IOException {
        // Walk the tree; by default symlinks are NOT followed
        try (Stream<Path> s = Files.walk(root)) {
            return s.filter(p -> Files.isRegularFile(p))
                    .filter(p -> p.toString().endsWith(".java"))
                    .map(Path::toFile)
                    .collect(Collectors.toList());
        }
    }

    /**
     * Compile a test class
     */
    private CompilationResult compileTest(String testClassFilePath, String className, String fileName,
                                          String sourceCode, String classpath, String projectPath) {
        CompilationResult result = new CompilationResult();

        try {
            String outputPathStr = projectPath.split("java")[0] + "test";
            // Create output directory
            Path outputPath = Paths.get(outputPathStr);
            Files.createDirectories(outputPath);

            Path sourceDir = Paths.get(testClassFilePath.replace(".java", "").replace("\\java", "\\test"));
            Files.createDirectories(sourceDir);
            Path sourceFile = sourceDir.resolve(className + ".java");
            Files.writeString(sourceFile, sourceCode);

            JavaRunner testRunnerBuild = new JavaRunner(projectPath);
            try {
                testRunnerBuild.startShell();
                boolean okPrep = testRunnerBuild.prep();
                log.info(okPrep ? "Prep successful!" : "Prep failed!");

                boolean buildSuccess = okPrep && testRunnerBuild.build();

                log.info(buildSuccess ? "Build successful!" : "Build failed!");
                // execute test
                boolean testSuccess = buildSuccess && testRunnerBuild.testClass(className);
                log.info(testSuccess ? "Test successful!" : "Test failed!");
                result.setSuccess(testSuccess);
            } catch (Exception e) {
                result.addError(String.format("Failed to build the project! error: %s", e));
                log.info(String.format("Failed to build the project! error: %s", e));
            }
        } catch (IOException e) {
            log.error(String.format("Error compiling test class: %s, error: %s", className, e));
            result.setSuccess(false);
            result.addError("Compilation error: " + e.getMessage());
        }

        return result;
    }

    /**
     * Compile and execute a test class
     */
    public TestExecutionResult executeTest(String testClassFilePath, String testClassName, String baseTestFileName,
                                           String testCode, String classpath, String projectPath, JavaRunner testRunnerBuild, boolean okPrep) {
        TestExecutionResult result = new TestExecutionResult();
        result.setTestClassName(testClassName);
        result.setTestMethodName(baseTestFileName);
        try {
            Path sourceDir = Paths.get(testClassFilePath.replace(".java", "").replace("\\main", "\\test"));

            Files.createDirectories(sourceDir);
            Path sourceFile = sourceDir.resolve(testClassName + ".java");
            Files.writeString(sourceFile, testCode);

            try {
                boolean buildSuccess = okPrep && testRunnerBuild.build();
                result.setCompilationSuccessful(buildSuccess);
                log.info(buildSuccess ? "Build successful!" : "Build failed!");
                // execute test
                boolean testSuccess = buildSuccess && testRunnerBuild.testClass(testClassName);
                log.info(testSuccess ? "Test successful!" : "Test failed!");
                result.setExecutionSuccessful(testSuccess);
            } catch (Exception e) {
                result.addFailureMessages(String.format("Failed to build the project! error: %s", e));
                log.info("Failed to build the project! error: {}", e);
            }
        } catch (IOException e) {
            log.error("Error compiling test class: {}, error: {}", testClassName, e);
            result.setExecutionSuccessful(false);
            result.addFailureMessages("Compilation or execution failed");
            return result;
        }
        return result;
    }

    /**
     * Run compiled tests using JUnit Platform
     */
    private TestExecutionSummary runTest(String className) throws Exception {
        // Create custom class loader
        URL[] urls = {Paths.get(COMPILE_OUTPUT_DIR).toUri().toURL()};
        URLClassLoader classLoader = new URLClassLoader(urls, this.getClass().getClassLoader());

        // Load test class
        Class<?> testClass = classLoader.loadClass(className);

        // Create launcher
        LauncherDiscoveryRequest request = LauncherDiscoveryRequestBuilder.request()
                .selectors(selectClass(testClass))
                .build();

        Launcher launcher = LauncherFactory.create();
        SummaryGeneratingListener listener = new SummaryGeneratingListener();

        launcher.registerTestExecutionListeners(listener);
        launcher.execute(request);

        return listener.getSummary();
    }

    /**
     * Clean up generated files
     */
    public void cleanup() {
        try {
            Path outputPath = Paths.get(COMPILE_OUTPUT_DIR);
            if (Files.exists(outputPath)) {
                Files.walk(outputPath)
                        .sorted((Path a, Path b) -> b.compareTo(a))
                        .forEach(path -> {
                            try {
                                Files.delete(path);
                            } catch (IOException e) {
                                log.warn(String.format("Failed to delete: %s, error: %s", path, e));
                            }
                        });
            }
        } catch (IOException e) {
            log.error("Error during cleanup", e);
        }
    }

}
