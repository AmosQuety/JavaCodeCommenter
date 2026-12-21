package com.amosquety.javacodecommenter.model;

import java.util.Objects;

/**
 * Holds documentation coverage statistics for a file or project.
 *
 * <p>Coverage is {@code (documented methods + documented types) / (methods + types) * 100},
 * where methods include constructors and types include classes, interfaces, enums,
 * records and annotation types.
 *
 * @param filePath          path to the file (or {@code PROJECT} for a summary)
 * @param totalMethods      total number of methods and constructors
 * @param documentedMethods number of methods and constructors with Javadoc
 * @param totalTypes        total number of types
 * @param documentedTypes   number of types with Javadoc
 */
public record CoverageReport(
        String filePath,
        int totalMethods,
        int documentedMethods,
        int totalTypes,
        int documentedTypes
) {

    /**
     * Creates a coverage report.
     *
     * @param filePath          path to the file (or {@code PROJECT} for a summary)
     * @param totalMethods      total number of methods and constructors
     * @param documentedMethods number of methods and constructors with Javadoc
     * @param totalTypes        total number of types
     * @param documentedTypes   number of types with Javadoc
     */
    public CoverageReport {
        Objects.requireNonNull(filePath, "filePath");
    }

    /**
     * Creates a coverage report that counts methods only.
     *
     * @param filePath          path to the file (or {@code PROJECT} for a summary)
     * @param totalMethods      total number of methods
     * @param documentedMethods number of methods with Javadoc
     */
    public CoverageReport(String filePath, int totalMethods, int documentedMethods) {
        this(filePath, totalMethods, documentedMethods, 0, 0);
    }

    /**
     * Returns the number of declarations counted, methods and types together.
     *
     * @return the total number of declarations
     */
    public int totalDeclarations() { return totalMethods + totalTypes; }

    /**
     * Returns the number of documented declarations, methods and types together.
     *
     * @return the number of documented declarations
     */
    public int documentedDeclarations() { return documentedMethods + documentedTypes; }

    /**
     * Calculates the documentation coverage percentage.
     *
     * @return the percentage of documented declarations; {@code 100.0} when there are none
     */
    public double getCoveragePercentage() {
        if (totalDeclarations() == 0) return 100.0;
        return (documentedDeclarations() * 100.0) / totalDeclarations();
    }

    /**
     * Prints a single coverage line to standard output.
     */
    public void print() {
        System.out.printf("%-50s %d/%d (%.1f%%)%n",
                filePath, documentedDeclarations(), totalDeclarations(), getCoveragePercentage());
    }
}
