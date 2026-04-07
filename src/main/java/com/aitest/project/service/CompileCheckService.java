package com.aitest.project.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.tools.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class CompileCheckService {

    // Cached after the first call — one per project path
    private final Map<String, String> classpathCache = new HashMap<>();

    /**
     * Resolves the full compile classpath for the project once and caches it.
     * Runs: mvn dependency:build-classpath -Dmdep.outputFile=target/cp.txt
     * Then appends target/classes so the test can reference production code.
     */
    /**
     * After the initial mvn package, scan for any sibling module
     * target/classes directories and append them to the classpath.
     * Handles multi-module projects where sibling classes aren't in .m2 yet.
     */
    private String appendSiblingModuleClasses(String projectPath, String classpath) {
        try {
            Path root = Path.of(projectPath);
            // Walk up to find the root pom (parent pom.xml)
            Path searchRoot = root;
            while (searchRoot.getParent() != null &&
                    Files.exists(searchRoot.getParent().resolve("pom.xml"))) {
                searchRoot = searchRoot.getParent();
            }

            // Find all target/classes directories under the root
            List<String> siblingClasses = Files.walk(searchRoot, 3)
                    .filter(p -> p.endsWith(Path.of("target", "classes")))
                    .filter(Files::isDirectory)
                    .map(Path::toString)
                    .filter(p -> !classpath.contains(p)) // don't duplicate
                    .collect(Collectors.toList());

            if (siblingClasses.isEmpty()) return classpath;

            String extra = String.join(File.pathSeparator, siblingClasses);
            log.info("Appending {} sibling module class directories", siblingClasses.size());
            return classpath + File.pathSeparator + extra;

        } catch (IOException e) {
            log.warn("Could not scan for sibling modules, skipping", e);
            return classpath;
        }
    }

    public void validateClasspath(String classpath, String projectPath) {
        List<String> missing = new ArrayList<>();

        // Check production classes exist
        Path classes = Path.of(projectPath, "target", "classes");
        if (!Files.exists(classes)) {
            missing.add("target/classes not found — run mvn package first");
        }

        // Check at least one JUnit 5 JAR is present
        boolean hasJunit = Arrays.stream(classpath.split(File.pathSeparator))
                .anyMatch(entry -> entry.contains("junit-jupiter"));
        if (!hasJunit) {
            missing.add("junit-jupiter not found on classpath — check pom.xml dependencies");
        }

        // Check at least one Mockito JAR is present
        boolean hasMockito = Arrays.stream(classpath.split(File.pathSeparator))
                .anyMatch(entry -> entry.contains("mockito-core"));
        if (!hasMockito) {
            missing.add("mockito-core not found on classpath");
        }

        if (!missing.isEmpty()) {
            log.error("Classpath validation failed:\n - {}", String.join("\n - ", missing));
            throw new IllegalStateException("Invalid classpath: " + missing);
        }

        log.info("Classpath validation passed. {} entries total.",
                classpath.split(File.pathSeparator).length);
    }
    /**
     * Extracts the first fenced code block (``` ... ```). Returns null if none found.
     */
    private static String extractFencedCodeBlock(String markdown) {
        // Find opening and closing triple backticks
        int start = markdown.indexOf("```");
        if (start < 0) return null;
        int end = markdown.indexOf("```", start + 3);
        if (end < 0) return null;
        return markdown.substring(start + 3, end).trim();
    }

    public String resolveClasspath(String projectPath) {
        if (classpathCache.containsKey(projectPath)) {
            return classpathCache.get(projectPath);
        }

        try {
            Path cpFile = Path.of(projectPath, "target", "cp.txt");

            ProcessBuilder pb = new ProcessBuilder(
                    "mvn", "dependency:build-classpath",
                    "-Dmdep.outputFile=" + cpFile.toAbsolutePath(), "-q"
            );
            pb.directory(new File(projectPath));
            pb.redirectErrorStream(true);
            pb.start().waitFor();

            String depClasspath = Files.exists(cpFile)
                    ? Files.readString(cpFile).strip()
                    : System.getProperty("java.class.path");

            String productionClasses = projectPath + "/target/classes";
            String fullClasspath = productionClasses + File.pathSeparator + depClasspath;

            // Handle multi-module projects
            fullClasspath = appendSiblingModuleClasses(projectPath, fullClasspath);

            // Validate before caching
            validateClasspath(fullClasspath, projectPath);

            classpathCache.put(projectPath, fullClasspath);
            return fullClasspath;

        } catch (Exception e) {
            log.error("Failed to resolve classpath", e);
            return System.getProperty("java.class.path");
        }
    }

    public static List<String> extractJavaFilenamesFromMarkdown(String markdown) {
        String tree = extractFencedCodeBlock(markdown);
        if (tree == null) return List.of();
        return extractJavaFilenamesFromTree(tree);
    }
    /**
     * Extracts *.java filenames from a directory-tree string (no Markdown parsing).
     */
    public static List<String> extractJavaFilenamesFromTree(String tree) {
        List<String> result = new ArrayList<>();
        List<String> lines = Arrays.asList(tree.split("\\r?\\n"));

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.endsWith(".java")) {
                // Remove typical tree markers like "├── " / "└── "
                String name = trimmed.replaceFirst("^[\\|\\s]*[├└]─+\\s*", "").trim();
                // If a path appears, keep only the last segment
                int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
                if (slash >= 0) {
                    name = name.substring(slash + 1);
                }
                result.add(name);
            }
        }
        return result;
    }

    /**
     * Compiles a single .java file using the Java Compiler API (no subprocess).
     * Returns an empty list on success, or a list of error messages on failure.
     *
     * This is ~50-200ms vs 5-15s for mvn clean package.
     */
    public List<String> compileFile(Path javaFile, String classpath) {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();

        if (compiler == null) {
            // This happens when running on a JRE instead of a JDK
            throw new IllegalStateException(
                    "No Java compiler available. Make sure you run on a JDK, not a JRE.");
        }

        List<String> errors = new ArrayList<>();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();

        try (StandardJavaFileManager fileManager =
                     compiler.getStandardFileManager(diagnostics, null, null)) {

            Iterable<? extends JavaFileObject> compilationUnits =
                    fileManager.getJavaFileObjects(javaFile.toFile());

            // Output .class files next to the .java file (or a temp dir)
            Path outputDir = javaFile.getParent();

            List<String> options = List.of(
                    "-classpath", classpath,
                    "-d", outputDir.toString(),
                    "-source", "17",
                    "-target", "17",
                    "-proc:none"    // skip annotation processing — faster
            );

            JavaCompiler.CompilationTask task = compiler.getTask(
                    null, fileManager, diagnostics, options, null, compilationUnits
            );

            boolean success = task.call();

            if (!success) {
                for (Diagnostic<? extends JavaFileObject> d : diagnostics.getDiagnostics()) {
                    if (d.getKind() == Diagnostic.Kind.ERROR) {
                        errors.add(String.format("Line %d: %s",
                                d.getLineNumber(), d.getMessage(null)));
                    }
                }
            }

        } catch (IOException e) {
            errors.add("IOException during compilation: " + e.getMessage());
        }

        return errors; // empty = success
    }
}