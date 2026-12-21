package com.amosquety.javacodecommenter.coverage;

import com.amosquety.javacodecommenter.JavaCodeCommenter;
import com.amosquety.javacodecommenter.model.CoverageReport;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests coverage of types and constructors, strict mode and the badge.
 */
class CoverageExtendedTest {

    private static final String SOURCE = """
            /** A documented class. */
            class A {
                A() {}

                /** TODO write this. */
                void draft() {}

                @Override
                public String toString() { return "A"; }
            }
            """;

    /**
     * Types and constructors count; inherited {@code @Override} methods do not.
     */
    @Test
    void countsTypesAndConstructors() throws Exception {
        JavaCodeCommenter commenter = new JavaCodeCommenter().fromString(SOURCE);
        CoverageReport report = new CoverageAnalyzer().analyze("A.java", commenter.getMethods(), commenter.getTypes(), false);

        assertEquals(2, report.totalMethods());
        assertEquals(1, report.documentedMethods());
        assertEquals(1, report.totalTypes());
        assertEquals(1, report.documentedTypes());
        assertEquals(200.0 / 3, report.getCoveragePercentage(), 0.001);
    }

    /**
     * Strict mode does not count Javadoc that holds placeholder text.
     */
    @Test
    void strictModeIgnoresPlaceholders() throws Exception {
        JavaCodeCommenter commenter = new JavaCodeCommenter().fromString(SOURCE);
        CoverageReport report = new CoverageAnalyzer().analyze("A.java", commenter.getMethods(), commenter.getTypes(), true);

        assertEquals(0, report.documentedMethods());
        assertEquals(1, report.documentedTypes());
    }

    /**
     * The badge uses PyCodeCommenter's colour bands.
     */
    @Test
    void badgeColours() {
        assertTrue(CoverageAnalyzer.badgeJson(95).contains("\"brightgreen\""));
        assertTrue(CoverageAnalyzer.badgeJson(80).contains("\"green\""));
        assertTrue(CoverageAnalyzer.badgeJson(60).contains("\"yellow\""));
        assertTrue(CoverageAnalyzer.badgeJson(10).contains("\"red\""));
        assertTrue(CoverageAnalyzer.badgeJson(66.7).contains("\"message\": \"67%\""));
    }
}
