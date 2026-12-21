package com.amosquety.javacodecommenter.model;

import java.util.Objects;

/**
 * Represents a single validation problem found in a declaration's Javadoc.
 *
 * @param methodName  the name of the declaration the issue relates to (a method,
 *                    constructor or type, despite the historical component name)
 * @param lineNumber  the 1-based line of the declaration
 * @param severity    the issue severity
 * @param message     a human-readable description of the problem
 * @param check       the check category that found it, such as {@code signature} or {@code quality}
 * @param elementKind the kind of declaration, such as {@code method} or {@code class}
 */
public record ValidationIssue(
        String methodName,
        int lineNumber,
        Severity severity,
        String message,
        String check,
        String elementKind
) {

    /**
     * Severity level of a validation issue. Only {@link #ERROR} fails {@code validate}
     * by default.
     */
    public enum Severity {
        /** A real problem; {@code validate} exits with code 1. */
        ERROR,
        /** An inconsistency that should be fixed but does not fail the build by default. */
        WARNING,
        /** A style or quality hint that never fails the build. */
        INFO
    }

    /**
     * Creates a validation issue.
     *
     * @param methodName  the declaration the issue relates to
     * @param lineNumber  the 1-based line of the declaration
     * @param severity    the issue severity
     * @param message     a human-readable description of the problem
     * @param check       the check category
     * @param elementKind the kind of declaration
     */
    public ValidationIssue {
        Objects.requireNonNull(methodName, "methodName");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(check, "check");
        Objects.requireNonNull(elementKind, "elementKind");
    }

    /**
     * Creates a method-level validation issue in the {@code general} check category,
     * as version 1.0.0 did.
     *
     * @param methodName the method the issue relates to
     * @param lineNumber the 1-based line of the method
     * @param severity   the issue severity
     * @param message    a human-readable description of the problem
     */
    public ValidationIssue(String methodName, int lineNumber, Severity severity, String message) {
        this(methodName, lineNumber, severity, message, "general", "method");
    }

    /**
     * Returns the declaration as it reads in a report: {@code name()} for methods and
     * constructors, {@code class Name} for types.
     *
     * @return the display name
     */
    public String displayName() {
        if (elementKind.equals("method") || elementKind.equals("constructor")) {
            return methodName + "()";
        }
        return elementKind + " " + methodName;
    }

    /**
     * Returns a single-line representation of the issue.
     *
     * @return formatted severity, line, declaration, and message
     */
    @Override
    public String toString() {
        return String.format("[%s] Line %d - %s: %s", severity, lineNumber, displayName(), message);
    }
}
