package com.aitest.project.service;

import com.aitest.project.agent.AgentFactory;
import com.aitest.project.agent.TestGeneratorAgent;
import com.aitest.project.controller.TestGenerationController;
import com.aitest.project.model.*;
import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParseStart;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ParserConfiguration.LanguageLevel;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.symbolsolver.JavaSymbolSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import static com.github.javaparser.ParseStart.COMPILATION_UNIT;
import static com.github.javaparser.Providers.provider;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

@Service
@Slf4j
public class JavaParserService {
    Logger log
            = LoggerFactory.getLogger(JavaParserService.class);
    private final JavaParser javaParser;
    final ParserConfiguration paserConfiguration=new ParserConfiguration();

    public JavaParserService() {
        // Configure JavaParser with symbol solver
        paserConfiguration.setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_17);
        CombinedTypeSolver typeSolver = new CombinedTypeSolver();
        typeSolver.add(new ReflectionTypeSolver());
        
        JavaSymbolSolver symbolSolver = new JavaSymbolSolver(typeSolver);
        this.javaParser = new JavaParser(paserConfiguration);
        this.javaParser.getParserConfiguration().setSymbolResolver(symbolSolver);
    }

    /**
     * Parse all Java files in a project directory
     */
    public List<ParsedJavaClass> parseProject(String projectPath) {
        List<ParsedJavaClass> parsedClasses = new ArrayList<>();
        
        try (Stream<Path> paths = Files.walk(Path.of(projectPath))) {
            paths.filter(Files::isRegularFile)
                 .filter(path -> path.toString().endsWith(".java"))
                 .forEach(path -> {
                     try {
                         ParsedJavaClass parsedClass = parseJavaFile(path.toFile());
                         if (parsedClass != null) {
                             parsedClasses.add(parsedClass);
                         }
                     } catch (Exception e) {
                         log.error(String.format("Error parsing file: {}", path, e));
                     }
                 });
        } catch (IOException e) {
            log.error(String.format("Error walking project directory: {}", projectPath, e));
        }
        
        return parsedClasses;
    }


    /**
     * Returns true if any path segment starts with '.' (e.g., ".git", ".idea").
     * Works cross-platform (does not depend on string splitting with separators).
     */
    private static boolean hasDotComponent(Path path) {
        // Use absolute/normalized to ensure consistent segments
        Path p = path.toAbsolutePath().normalize();
        for (int i = 0; i < p.getNameCount(); i++) {
            String name = p.getName(i).toString();
            if (name.startsWith(".")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Parse a single Java file
     */
    public ParsedJavaClass parseJavaFile(File file) throws IOException {
        ParseResult<CompilationUnit> result = javaParser.parse(file);
        
        if (!result.isSuccessful()) {
            log.warn("Failed to parse file: {}", file.getPath());
            return null;
        }
        
        CompilationUnit cu = result.getResult().orElse(null);
        if (cu == null) {
            return null;
        }
        
        ParsedJavaClass parsedClass = new ParsedJavaClass();
        parsedClass.setFilePath(file.getPath());
        parsedClass.setSourceCode(new String(Files.readAllBytes(file.toPath())));
        
        // Extract package
        cu.getPackageDeclaration().ifPresent(pd -> 
            parsedClass.setPackageName(pd.getNameAsString())
        );
        
        // Extract class information
        cu.findAll(ClassOrInterfaceDeclaration.class).forEach(classDecl -> {
            if (!classDecl.isInterface()) {
                parsedClass.setClassName(classDecl.getNameAsString());
                parsedClass.setFullyQualifiedName(
                    parsedClass.getPackageName() + "." + classDecl.getNameAsString()
                );
                
                // Extract methods
                List<ParsedMethod> methods = new ArrayList<>();
                classDecl.getMethods().forEach(method -> {
                    ParsedMethod parsedMethod = extractMethodInfo(method);
                    methods.add(parsedMethod);
                });
                parsedClass.setMethods(methods);
            }
        });
        
        return parsedClass;
    }

    private ParsedMethod extractMethodInfo(MethodDeclaration method) {
        ParsedMethod parsedMethod = new ParsedMethod();
        parsedMethod.setMethodName(method.getNameAsString());
        parsedMethod.setReturnType(method.getType().asString());
        parsedMethod.setMethodSignature(method.getSignature().asString());
        parsedMethod.setMethodBody(method.getBody().map(Object::toString).orElse(""));
        parsedMethod.setMethodCode(method.toString());
        
        // Extract parameters
        List<String> parameters = new ArrayList<>();
        method.getParameters().forEach(param -> 
            parameters.add(param.getType().asString() + " " + param.getNameAsString())
        );
        parsedMethod.setParameters(parameters);
        
        // Extract annotations
        List<String> annotations = new ArrayList<>();
        method.getAnnotations().forEach(ann -> 
            annotations.add(ann.getNameAsString())
        );
        parsedMethod.setAnnotations(annotations);
        
        parsedMethod.setPublic(method.isPublic());
        parsedMethod.setPrivate(method.isPrivate());
        parsedMethod.setStatic(method.isStatic());
        
        return parsedMethod;
    }

    /**
     * Parse Java code string*
     */
    public String parseJavaCode(String code) {
        JavaParser parser = new JavaParser();
        ParseResult<CompilationUnit> result = parser.parse(COMPILATION_UNIT, provider(code));

        if (!result.isSuccessful()) {
            log.warn("Failed to parse code");
            return null;
        }

        return result.getResult()
                .flatMap(
                        cu -> cu.findFirst(
                                ClassOrInterfaceDeclaration.class,
                                c -> !c.isInterface()
                        ).map(c -> c.getNameAsString()))
                .orElse(null);
    }

}
