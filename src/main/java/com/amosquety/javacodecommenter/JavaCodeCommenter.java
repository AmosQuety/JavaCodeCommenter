package com.amosquety.javacodecommenter;

import com.amosquety.javacodecommenter.coverage.CoverageAnalyzer;
import com.amosquety.javacodecommenter.generator.SourcePatcher;
import com.amosquety.javacodecommenter.generator.SourcePatcher.PatchResult;
import com.amosquety.javacodecommenter.model.CoverageReport;
import com.amosquety.javacodecommenter.model.MethodInfo;
import com.amosquety.javacodecommenter.model.TypeInfo;
import com.amosquety.javacodecommenter.model.ValidationIssue;
import com.amosquety.javacodecommenter.model.ValidationReport;
import com.amosquety.javacodecommenter.parser.JavaSourceParser;
import com.amosquety.javacodecommenter.validator.JavadocValidator;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Main entry point for the JavaCodeCommenter library.
 * Orchestrates parsing, generation, validation, and coverage analysis.
 *
 * <pre>{@code
 * JavaCodeCommenter commenter = new JavaCodeCommenter().fromString(source);
 * String documented = commenter.getPatchedCode();
 * ValidationReport report = commenter.validate();
 * }</pre>
 */
public class JavaCodeCommenter {

    /**
     * Directories skipped when a command is given a directory: build output, IDE and
     * version-control metadata, and dependency caches.
     */
    public static final List<String> DEFAULT_EXCLUDES = List.of(
            ".git", ".hg", ".svn", ".idea", ".vscode", ".gradle", ".mvn", "target", "build", "out",
            "bin", "node_modules", "generated-sources", "generated-test-sources");

    /**
     * Extra directories {@code coverage} skips, because coverage measures the
     * documentation of source code, not of test code (as in PyCodeCommenter).
     */
    public static final List<String> COVERAGE_EXCLUDES = List.of("test", "tests");

    private Path filePath;
    private String source;
    private List<MethodInfo> methods = List.of();
    private List<TypeInfo> types = List.of();

    /**
     * Loads a Java source file for processing.
     *
     * @param filePath path to the .java file
     * @return this instance for chaining
     * @throws IOException if the file cannot be read or parsed
     */
    public JavaCodeCommenter fromFile(Path filePath) throws IOException {
        return load(new JavaSourceParser(filePath));
    }

    /**
     * Loads a Java source file for processing.
     *
     * @param filePath path to the .java file
     * @return this instance for chaining
     * @throws IOException if the file cannot be read or parsed
     */
    public JavaCodeCommenter fromFile(String filePath) throws IOException {
        return fromFile(Path.of(filePath));
    }

    /**
     * Loads Java source held in memory, for use without files.
     *
     * @param source the Java source code
     * @return this instance for chaining
     * @throws IOException if the source does not parse as Java
     */
    public JavaCodeCommenter fromString(String source) throws IOException {
        return load(new JavaSourceParser(null, source));
    }

    /**
     * Takes the parsed declarations from a parser.
     *
     * @param parser the parser holding the source
     * @return this instance for chaining
     */
    private JavaCodeCommenter load(JavaSourceParser parser) {
        this.filePath = parser.getFilePath();
        this.source = parser.getSourceCode();
        this.methods = parser.extractMethods();
        this.types = parser.extractTypes();
        return this;
    }

    /**
     * Returns the methods and constructors of the loaded source.
     *
     * @return the parsed callables
     */
    public List<MethodInfo> getMethods() {
        return methods;
    }

    /**
     * Returns the types of the loaded source.
     *
     * @return the parsed types
     */
    public List<TypeInfo> getTypes() {
        return types;
    }

    /**
     * Returns a label for the loaded source in reports.
     *
     * @return the file path, or {@code <string>} for in-memory source
     */
    private String label() {
        return filePath == null ? "<string>" : filePath.toString();
    }

    /**
     * Resolves a Java file, or recursively discovers Java files in a directory while
     * skipping {@link #DEFAULT_EXCLUDES}.
     *
     * @param path file or directory path
     * @return sorted list of Java source files
     * @throws IOException if files cannot be scanned
     */
    public List<Path> resolveJavaFiles(Path path) throws IOException {
        return resolveJavaFiles(path, List.of());
    }

    /**
     * Resolves a Java file, or recursively discovers Java files in a directory.
     *
     * <p>A file inside a directory is skipped when any part of its path relative to that
     * directory equals {@link #DEFAULT_EXCLUDES} or one of the given patterns, or when a
     * pattern used as a glob (such as {@code **}{@code /generated/**}) matches the relative path.
     * Patterns do not apply to a single file given directly.
     *
     * @param path     file or directory path
     * @param excludes extra exclusion patterns
     * @return sorted list of Java source files
     * @throws IOException if the path does not exist, is not a Java file, or cannot be scanned
     */
    public List<Path> resolveJavaFiles(Path path, List<String> excludes) throws IOException {
        if (Files.isRegularFile(path)) {
            if (!path.toString().endsWith(".java")) {
                throw new IOException("Expected a .java file: " + path);
            }
            return List.of(path);
        }

        if (!Files.isDirectory(path)) {
            throw new IOException("Path does not exist: " + path);
        }

        List<String> patterns = new ArrayList<>(DEFAULT_EXCLUDES);
        patterns.addAll(excludes == null ? List.of() : excludes);
        try (Stream<Path> stream = Files.walk(path)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(file -> file.toString().endsWith(".java"))
                    .filter(file -> !isExcluded(path.relativize(file), patterns))
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();
        }
    }

    /**
     * Checks a relative path against exclusion patterns.
     *
     * @param relative the path relative to the scanned directory
     * @param patterns the patterns
     * @return {@code true} if the path should be skipped
     */
    public static boolean isExcluded(Path relative, List<String> patterns) {
        String unix = relative.toString().replace('\\', '/');
        for (String pattern : patterns) {
            String normalized = pattern.replace('\\', '/');
            for (Path part : relative) {
                if (part.toString().equals(normalized)) {
                    return true;
                }
            }
            if (normalized.contains("*") || normalized.contains("?") || normalized.contains("/")) {
                String glob = normalized.startsWith("**/") || normalized.startsWith("/") ? normalized : "**/" + normalized;
                PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + glob.replaceFirst("^/", ""));
                PathMatcher direct = FileSystems.getDefault().getPathMatcher("glob:" + normalized.replaceFirst("^/", ""));
                Path candidate = Path.of(unix);
                if (matcher.matches(candidate) || direct.matches(candidate)
                        || unix.startsWith(normalized.replaceAll("/\\*+$", "") + "/")) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Works out the documented version of the loaded source: new Javadoc where none
     * existed and missing tags added to existing Javadoc, with every other character
     * left as it was.
     *
     * @return the patch result, including the patched source and a diff
     */
    public PatchResult patch() {
        requireLoaded();
        return new SourcePatcher().patch(source, methods, types);
    }

    /**
     * Returns the loaded source with Javadoc added, without writing anything.
     *
     * @return the documented source
     */
    public String getPatchedCode() {
        return patch().patched();
    }

    /**
     * Generates Javadoc for all undocumented declarations, prints it, and optionally
     * writes the documented source back to the file.
     *
     * @param inPlace whether to update the source file directly
     * @return number of Javadoc comments written or completed
     * @throws IOException if source cannot be written
     */
    public int generate(boolean inPlace) throws IOException {
        PatchResult result = patch();

        System.out.println("\n=== Generating Javadoc: " + label() + " ===\n");

        for (SourcePatcher.Edit edit : result.edits()) {
            String name = edit.element().getName();
            String suffix = edit.element() instanceof MethodInfo ? "()" : "";
            System.out.println("// Line " + edit.element().getLineNumber() + " - "
                    + (edit.element() instanceof TypeInfo ? edit.element().kindLabel() + " " : "") + name + suffix
                    + (edit.completion() ? " (missing tags added)" : ""));
            edit.newLines().forEach(System.out::println);
            System.out.println();
        }
        result.skipped().forEach(element -> System.out.println("Skipped line " + element.getLineNumber()
                + " - " + element.getName() + ": it shares its line with other code."));

        if (!result.changed()) {
            System.out.println("✓ Everything already has Javadoc.");
            return 0;
        }

        if (inPlace && filePath != null) {
            Files.writeString(filePath, result.patched(), StandardCharsets.UTF_8);
            System.out.println("Updated source file in-place.");
        }

        System.out.println("Generated Javadoc for " + result.edits().size() + " declaration(s).");
        return result.edits().size();
    }

    /**
     * Generates Javadoc for all declarations that are missing documentation and prints it.
     *
     * @throws IllegalStateException if the Javadoc cannot be generated
     */
    public void generate() {
        try {
            generate(false);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to generate Javadoc for " + label(), e);
        }
    }

    /**
     * Validates existing Javadoc against the declarations of the loaded source and
     * prints the report.
     *
     * @return validation report with all found issues
     */
    public ValidationReport validate() {
        requireLoaded();
        ValidationReport report = new JavadocValidator().validate(label(), methods, types);
        report.printSummary();
        return report;
    }

    /**
     * Validates all provided Java files.
     *
     * @param files Java files to validate
     * @return validation reports
     * @throws IOException if files cannot be read
     */
    public List<ValidationReport> validateAll(List<Path> files) throws IOException {
        JavadocValidator validator = new JavadocValidator();
        List<ValidationReport> reports = new ArrayList<>();
        for (Path file : files) {
            JavaCodeCommenter commenter = new JavaCodeCommenter().fromFile(file);
            reports.add(validator.validate(file, commenter.methods, commenter.types));
        }
        return reports;
    }

    /**
     * Prints validation reports in the requested format.
     *
     * @param reports validation reports
     * @param format output format: {@code text}, {@code json} or {@code markdown}
     * @throws IllegalArgumentException if the format is not one of those
     */
    public void printValidationReports(List<ValidationReport> reports, String format) {
        switch (format.toLowerCase(Locale.ROOT)) {
            case "json" -> printValidationJson(reports);
            case "markdown" -> printValidationMarkdown(reports);
            case "text" -> {
                reports.forEach(ValidationReport::printSummary);
                long totalMethods = reports.stream().mapToLong(ValidationReport::totalMethods).sum();
                long totalTypes = reports.stream().mapToLong(ValidationReport::totalTypes).sum();
                long totalErrors = reports.stream().mapToLong(ValidationReport::getErrorCount).sum();
                long totalWarnings = reports.stream().mapToLong(ValidationReport::getWarningCount).sum();
                System.out.printf("%nProject summary: files=%d | methods=%d | types=%d | errors=%d | warnings=%d%n",
                        reports.size(),
                        totalMethods,
                        totalTypes,
                        totalErrors,
                        totalWarnings);
            }
            default -> throw new IllegalArgumentException("Unsupported format: " + format);
        }
    }

    /**
     * Analyzes documentation coverage for the loaded source and prints it.
     *
     * @return coverage report with percentage and counts
     */
    public CoverageReport coverage() {
        requireLoaded();
        CoverageReport report = new CoverageAnalyzer().analyze(label(), methods, types, false);
        report.print();
        return report;
    }

    /**
     * Analyzes documentation coverage for all provided Java files.
     *
     * @param files Java files to analyze
     * @return coverage reports
     * @throws IOException if files cannot be read
     */
    public List<CoverageReport> coverageAll(List<Path> files) throws IOException {
        return coverageAll(files, false);
    }

    /**
     * Analyzes documentation coverage for all provided Java files.
     *
     * @param files  Java files to analyze
     * @param strict whether Javadoc holding placeholder text counts as undocumented
     * @return coverage reports
     * @throws IOException if files cannot be read
     */
    public List<CoverageReport> coverageAll(List<Path> files, boolean strict) throws IOException {
        CoverageAnalyzer analyzer = new CoverageAnalyzer();
        List<CoverageReport> reports = new ArrayList<>();
        for (Path file : files) {
            JavaCodeCommenter commenter = new JavaCodeCommenter().fromFile(file);
            reports.add(analyzer.analyze(file, commenter.methods, commenter.types, strict));
        }
        return reports;
    }

    /**
     * Combines per-file coverage into one project-wide report.
     *
     * @param reports per-file coverage reports
     * @return the project report, labelled {@code PROJECT}
     */
    public static CoverageReport projectCoverage(List<CoverageReport> reports) {
        return new CoverageReport("PROJECT",
                reports.stream().mapToInt(CoverageReport::totalMethods).sum(),
                reports.stream().mapToInt(CoverageReport::documentedMethods).sum(),
                reports.stream().mapToInt(CoverageReport::totalTypes).sum(),
                reports.stream().mapToInt(CoverageReport::documentedTypes).sum());
    }

    /**
     * Prints coverage reports in the requested format.
     *
     * @param reports coverage reports
     * @param format output format: {@code text}, {@code json} or {@code markdown}
     * @throws IllegalArgumentException if the format is not one of those
     */
    public void printCoverageReports(List<CoverageReport> reports, String format) {
        CoverageReport project = projectCoverage(reports);
        switch (format.toLowerCase(Locale.ROOT)) {
            case "json" -> printCoverageJson(reports, project);
            case "markdown" -> printCoverageMarkdown(reports, project);
            case "text" -> {
                reports.forEach(CoverageReport::print);
                System.out.printf(Locale.ROOT, "%nProject summary: %d/%d documented (%.1f%%) - methods %d/%d, types %d/%d%n",
                        project.documentedDeclarations(),
                        project.totalDeclarations(),
                        project.getCoveragePercentage(),
                        project.documentedMethods(),
                        project.totalMethods(),
                        project.documentedTypes(),
                        project.totalTypes());
            }
            default -> throw new IllegalArgumentException("Unsupported format: " + format);
        }
    }

    /**
     * Prints validation reports as JSON.
     *
     * @param reports validation reports
     */
    private void printValidationJson(List<ValidationReport> reports) {
        StringBuilder json = new StringBuilder();
        json.append("{\"reports\":[");

        for (int i = 0; i < reports.size(); i++) {
            ValidationReport report = reports.get(i);
            if (i > 0) {
                json.append(",");
            }

            json.append("{")
                    .append("\"filePath\":\"").append(escapeJson(report.filePath())).append("\",")
                    .append("\"totalMethods\":").append(report.totalMethods()).append(",")
                    .append("\"totalTypes\":").append(report.totalTypes()).append(",")
                    .append("\"errorCount\":").append(report.getErrorCount()).append(",")
                    .append("\"warningCount\":").append(report.getWarningCount()).append(",")
                    .append("\"infoCount\":").append(report.getInfoCount()).append(",")
                    .append("\"issues\":[");

            List<ValidationIssue> issues = report.issues();
            for (int j = 0; j < issues.size(); j++) {
                ValidationIssue issue = issues.get(j);
                if (j > 0) {
                    json.append(",");
                }

                json.append("{")
                        .append("\"methodName\":\"").append(escapeJson(issue.methodName())).append("\",")
                        .append("\"kind\":\"").append(escapeJson(issue.elementKind())).append("\",")
                        .append("\"lineNumber\":").append(issue.lineNumber()).append(",")
                        .append("\"severity\":\"").append(issue.severity()).append("\",")
                        .append("\"check\":\"").append(escapeJson(issue.check())).append("\",")
                        .append("\"message\":\"").append(escapeJson(issue.message())).append("\"")
                        .append("}");
            }

            json.append("]}");
        }

        long errors = reports.stream().mapToLong(ValidationReport::getErrorCount).sum();
        long warnings = reports.stream().mapToLong(ValidationReport::getWarningCount).sum();
        long info = reports.stream().mapToLong(ValidationReport::getInfoCount).sum();
        json.append("],\"summary\":{")
                .append("\"files\":").append(reports.size()).append(",")
                .append("\"errors\":").append(errors).append(",")
                .append("\"warnings\":").append(warnings).append(",")
                .append("\"info\":").append(info)
                .append("}}");
        System.out.println(json);
    }

    /**
     * Prints coverage reports as JSON.
     *
     * @param reports coverage reports
     * @param project the project-wide totals
     */
    private void printCoverageJson(List<CoverageReport> reports, CoverageReport project) {
        StringBuilder json = new StringBuilder();
        json.append("{\"reports\":[");

        for (int i = 0; i < reports.size(); i++) {
            if (i > 0) {
                json.append(",");
            }
            appendCoverageJson(json, reports.get(i));
        }

        json.append("],\"summary\":");
        appendCoverageJson(json, project);
        json.append("}");
        System.out.println(json);
    }

    /**
     * Appends one coverage report as a JSON object.
     *
     * @param json   the buffer
     * @param report the report
     */
    private void appendCoverageJson(StringBuilder json, CoverageReport report) {
        json.append("{")
                .append("\"filePath\":\"").append(escapeJson(report.filePath())).append("\",")
                .append("\"totalMethods\":").append(report.totalMethods()).append(",")
                .append("\"documentedMethods\":").append(report.documentedMethods()).append(",")
                .append("\"totalTypes\":").append(report.totalTypes()).append(",")
                .append("\"documentedTypes\":").append(report.documentedTypes()).append(",")
                .append("\"coveragePercentage\":")
                .append(String.format(Locale.ROOT, "%.1f", report.getCoveragePercentage()))
                .append("}");
    }

    /**
     * Prints validation reports as Markdown.
     *
     * @param reports validation reports
     */
    private void printValidationMarkdown(List<ValidationReport> reports) {
        System.out.println("# JavaCodeCommenter Validation Report");
        System.out.println();
        System.out.println("| File | Declaration | Line | Severity | Check | Message |");
        System.out.println("|---|---|---:|---|---|---|");

        for (ValidationReport report : reports) {
            if (report.issues().isEmpty()) {
                System.out.printf("| `%s` | - | - | OK | - | No issues found |%n", report.filePath());
            } else {
                for (ValidationIssue issue : report.issues()) {
                    System.out.printf("| `%s` | `%s` | %d | %s | %s | %s |%n",
                            report.filePath(),
                            issue.displayName(),
                            issue.lineNumber(),
                            issue.severity(),
                            issue.check(),
                            issue.message().replace("|", "\\|"));
                }
            }
        }
    }

    /**
     * Prints coverage reports as Markdown.
     *
     * @param reports coverage reports
     * @param project the project-wide totals
     */
    private void printCoverageMarkdown(List<CoverageReport> reports, CoverageReport project) {
        System.out.println("# JavaCodeCommenter Coverage Report");
        System.out.println();
        System.out.println("| File | Documented | Total | Coverage |");
        System.out.println("|---|---:|---:|---:|");

        for (CoverageReport report : reports) {
            System.out.printf(Locale.ROOT, "| `%s` | %d | %d | %.1f%% |%n",
                    report.filePath(),
                    report.documentedDeclarations(),
                    report.totalDeclarations(),
                    report.getCoveragePercentage());
        }
        System.out.printf(Locale.ROOT, "| **Project** | %d | %d | %.1f%% |%n",
                project.documentedDeclarations(),
                project.totalDeclarations(),
                project.getCoveragePercentage());
    }

    /**
     * Fails fast when no source has been loaded.
     *
     * @throws IllegalStateException if neither {@link #fromFile} nor {@link #fromString} was called
     */
    private void requireLoaded() {
        if (source == null) {
            throw new IllegalStateException("Load a source first with fromFile(...) or fromString(...)");
        }
    }

    /**
     * Escapes a value for JSON output, including quotes, backslashes and control characters.
     *
     * @param value raw value
     * @return JSON-safe value
     */
    static String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }
}
