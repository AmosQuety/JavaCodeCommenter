package com.amosquety.javacodecommenter.coverage;

import com.amosquety.javacodecommenter.model.CoverageReport;
import com.amosquety.javacodecommenter.model.Documentable;
import com.amosquety.javacodecommenter.model.MethodInfo;
import com.amosquety.javacodecommenter.model.TypeInfo;
import com.amosquety.javacodecommenter.validator.Placeholders;

import java.nio.file.Path;
import java.util.List;

/**
 * Analyzes documentation coverage for parsed methods, constructors and types.
 *
 * <p>An {@code @Override} method without its own Javadoc inherits its documentation
 * and is left out of the count. In strict mode a declaration only counts as documented
 * when its Javadoc holds no placeholder text such as {@code TODO}.
 */
public class CoverageAnalyzer {

    /**
     * Calculates documentation coverage for the methods of a single file.
     *
     * @param filePath path to the source file
     * @param methods  list of parsed methods from the file
     * @return coverage report for the file
     */
    public CoverageReport analyze(Path filePath, List<MethodInfo> methods) {
        return analyze(filePath, methods, List.of(), false);
    }

    /**
     * Calculates documentation coverage for the methods, constructors and types of a file.
     *
     * @param filePath path to the source file
     * @param methods  parsed methods and constructors
     * @param types    parsed types
     * @param strict   whether Javadoc holding placeholder text counts as undocumented
     * @return coverage report for the file
     */
    public CoverageReport analyze(Path filePath, List<MethodInfo> methods, List<TypeInfo> types, boolean strict) {
        return analyze(String.valueOf(filePath), methods, types, strict);
    }

    /**
     * Calculates documentation coverage for a source identified by a label.
     *
     * @param label   the file path or other name to show in the report
     * @param methods parsed methods and constructors
     * @param types   parsed types
     * @param strict  whether Javadoc holding placeholder text counts as undocumented
     * @return coverage report for the source
     */
    public CoverageReport analyze(String label, List<MethodInfo> methods, List<TypeInfo> types, boolean strict) {
        List<MethodInfo> counted = methods.stream().filter(m -> !m.inheritsDocumentation()).toList();
        int documentedMethods = (int) counted.stream().filter(m -> isDocumented(m, strict)).count();
        int documentedTypes = (int) types.stream().filter(t -> isDocumented(t, strict)).count();
        return new CoverageReport(label, counted.size(), documentedMethods,
                types.size(), documentedTypes);
    }

    /**
     * Decides whether a declaration counts as documented.
     *
     * @param element the declaration
     * @param strict  whether placeholder text disqualifies the Javadoc
     * @return {@code true} if it counts as documented
     */
    private boolean isDocumented(Documentable element, boolean strict) {
        if (!element.hasExistingJavadoc()) {
            return false;
        }
        return !strict || !Placeholders.contains(element.getExistingJavadoc().orElse(""));
    }

    /**
     * Builds a shields.io endpoint-badge JSON document for a coverage percentage, using
     * the same colour bands as PyCodeCommenter.
     *
     * @param percentage the coverage percentage, 0 to 100
     * @return the badge JSON
     */
    public static String badgeJson(double percentage) {
        String color;
        if (percentage >= 90) {
            color = "brightgreen";
        } else if (percentage >= 75) {
            color = "green";
        } else if (percentage >= 50) {
            color = "yellow";
        } else {
            color = "red";
        }
        return String.format(java.util.Locale.ROOT,
                "{%n  \"schemaVersion\": 1,%n  \"label\": \"docs coverage\",%n  \"message\": \"%.0f%%\",%n  \"color\": \"%s\"%n}%n",
                percentage, color);
    }
}
