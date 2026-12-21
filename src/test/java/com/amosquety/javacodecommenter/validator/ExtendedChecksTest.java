package com.amosquety.javacodecommenter.validator;

import com.amosquety.javacodecommenter.JavaCodeCommenter;
import com.amosquety.javacodecommenter.model.ValidationIssue;
import com.amosquety.javacodecommenter.model.ValidationIssue.Severity;
import com.amosquety.javacodecommenter.model.ValidationReport;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the checks added to match PyCodeCommenter's validator.
 */
class ExtendedChecksTest {

    /**
     * Validates source held in memory, discarding the printed report.
     *
     * @param source the Java source
     * @return the issues found
     * @throws Exception if the source does not parse
     */
    private List<ValidationIssue> issues(String source) throws Exception {
        JavaCodeCommenter commenter = new JavaCodeCommenter().fromString(source);
        ValidationReport report = new JavadocValidator().validate("A.java", commenter.getMethods(), commenter.getTypes());
        return report.issues();
    }

    /**
     * Checks that an issue with the given check, severity and message fragment exists.
     *
     * @param issues   the issues
     * @param check    the check category
     * @param severity the severity
     * @param fragment part of the message
     */
    private void assertHas(List<ValidationIssue> issues, String check, Severity severity, String fragment) {
        assertTrue(issues.stream().anyMatch(i -> i.check().equals(check) && i.severity() == severity
                        && i.message().contains(fragment)),
                () -> "Expected " + severity + " " + check + " '" + fragment + "' in " + issues);
    }

    /**
     * Undocumented classes are errors, like undocumented methods.
     */
    @Test
    void missingClassJavadocIsAnError() throws Exception {
        List<ValidationIssue> issues = issues("class A {}");
        assertHas(issues, "missing", Severity.ERROR, "Missing Javadoc");
        assertEquals("class A", issues.get(0).displayName());
    }

    /**
     * Tags for parameters that no longer exist, and tags out of order, are reported.
     */
    @Test
    void staleAndOutOfOrderParams() throws Exception {
        List<ValidationIssue> issues = issues("""
                /** Holds the method. */
                class A {
                    /**
                     * Adds two numbers together.
                     *
                     * @param right the second number
                     * @param left the first number
                     * @param carry an old parameter
                     * @return the sum
                     */
                    int add(int left, int right) { return left + right; }
                }
                """);
        assertHas(issues, "signature", Severity.WARNING, "'carry', which is not a parameter");
        assertHas(issues, "signature", Severity.INFO, "not in declaration order");
    }

    /**
     * Exceptions thrown in the body need {@code @throws} too; {@code @return} on a void
     * method is a hint.
     */
    @Test
    void bodyThrowsAndVoidReturn() throws Exception {
        List<ValidationIssue> issues = issues("""
                /** Holds the method. */
                class A {
                    /**
                     * Checks the identifier.
                     *
                     * @param id the identifier
                     * @return nothing
                     */
                    void check(String id) {
                        if (id == null) throw new IllegalArgumentException();
                    }
                }
                """);
        assertHas(issues, "exceptions", Severity.WARNING, "IllegalArgumentException");
        assertHas(issues, "returns", Severity.INFO, "returns void");
    }

    /**
     * Placeholder text, short summaries, duplicate descriptions and unknown tags are found.
     */
    @Test
    void qualityAndFormatChecks() throws Exception {
        List<ValidationIssue> issues = issues("""
                /**
                 * Short.
                 *
                 * @custom something
                 */
                class A {
                    /**
                     * TODO describe this method.
                     *
                     * @param a the value
                     * @param b the value
                     */
                    void set(int a, int b) {}

                    /**
                     * @param x the value
                     */
                    void noSummary(int x) {}
                }
                """);
        assertHas(issues, "quality", Severity.INFO, "very short");
        assertHas(issues, "format", Severity.INFO, "@custom");
        assertHas(issues, JavadocValidator.PLACEHOLDER_CHECK, Severity.WARNING, "'TODO'");
        assertHas(issues, "quality", Severity.WARNING, "a, b have the same description");
        assertHas(issues, "format", Severity.ERROR, "Missing summary");
    }

    /**
     * {@code @Override} without Javadoc inherits it, and {@code {@inheritDoc}} skips tag checks.
     */
    @Test
    void inheritedDocumentationIsNotReported() throws Exception {
        List<ValidationIssue> issues = issues("""
                /** Holds the methods. */
                class A implements Comparable<A> {
                    @Override
                    public int compareTo(A other) { return 0; }

                    /** {@inheritDoc} */
                    @Override
                    public boolean equals(Object other) { return false; }
                }
                """);
        assertTrue(issues.isEmpty(), issues::toString);
    }

    /**
     * Words quoted as code are not placeholders, and whole words are required.
     */
    @Test
    void placeholdersIgnoreQuotedCodeAndPartialWords() {
        assertTrue(Placeholders.find("Marks {@code TODO} lines and a hackathon.").isEmpty());
        assertEquals(List.of("FIXME"), Placeholders.find("FIXME: write this"));
        assertEquals(List.of("Description of"), Placeholders.find(" * Description of the method"));
    }
}
