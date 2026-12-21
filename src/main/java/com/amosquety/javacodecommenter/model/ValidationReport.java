package com.amosquety.javacodecommenter.model;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Aggregates all validation issues found in a source file.
 *
 * @param filePath     path to the validated source file
 * @param issues       all issues found in the file
 * @param totalMethods number of methods and constructors examined
 * @param totalTypes   number of classes, interfaces, enums, records and annotation types examined
 */
public record ValidationReport(
        String filePath,
        List<ValidationIssue> issues,
        int totalMethods,
        int totalTypes
) {

    /**
     * Creates a validation report for a file.
     *
     * @param filePath     path to the validated source file
     * @param issues       all issues found in the file
     * @param totalMethods number of methods and constructors examined
     * @param totalTypes   number of types examined
     */
    public ValidationReport {
        Objects.requireNonNull(filePath, "filePath");
        Objects.requireNonNull(issues, "issues");
        issues = List.copyOf(issues);
    }

    /**
     * Creates a validation report that examined methods only.
     *
     * @param filePath     path to the validated source file
     * @param issues       all issues found in the file
     * @param totalMethods number of methods examined
     */
    public ValidationReport(String filePath, List<ValidationIssue> issues, int totalMethods) {
        this(filePath, issues, totalMethods, 0);
    }

    /**
     * Returns all issues found in the file.
     *
     * @return the validation issues
     */
    public List<ValidationIssue> getIssues() { return Collections.unmodifiableList(issues); }

    /**
     * Counts the issues with {@link ValidationIssue.Severity#ERROR} severity.
     *
     * @return the number of error-level issues
     */
    public long getErrorCount() { return count(ValidationIssue.Severity.ERROR); }

    /**
     * Counts the issues with {@link ValidationIssue.Severity#WARNING} severity.
     *
     * @return the number of warning-level issues
     */
    public long getWarningCount() { return count(ValidationIssue.Severity.WARNING); }

    /**
     * Counts the issues with {@link ValidationIssue.Severity#INFO} severity.
     *
     * @return the number of info-level issues
     */
    public long getInfoCount() { return count(ValidationIssue.Severity.INFO); }

    /**
     * Counts the issues raised by one check category.
     *
     * @param check the check category, such as {@code placeholder}
     * @return the number of issues in that category
     */
    public long countByCheck(String check) {
        return issues.stream().filter(i -> i.check().equals(check)).count();
    }

    /**
     * Counts the issues with a given severity.
     *
     * @param severity the severity to count
     * @return the number of issues with that severity
     */
    private long count(ValidationIssue.Severity severity) {
        return issues.stream().filter(i -> i.severity() == severity).count();
    }

    /**
     * Prints a human-readable summary of this report to standard output.
     */
    public void printSummary() {
        System.out.println("\n=== Validation Report: " + filePath + " ===");
        if (issues.isEmpty()) {
            System.out.println("✓ No issues found.");
        } else {
            issues.forEach(System.out::println);
        }
        System.out.printf("%nTotal methods: %d | Types: %d | Errors: %d | Warnings: %d | Info: %d%n",
                totalMethods, totalTypes, getErrorCount(), getWarningCount(), getInfoCount());
    }
}
