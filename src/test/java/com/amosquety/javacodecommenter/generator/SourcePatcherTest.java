package com.amosquety.javacodecommenter.generator;

import com.amosquety.javacodecommenter.JavaCodeCommenter;
import com.amosquety.javacodecommenter.generator.SourcePatcher.PatchResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests that writing Javadoc changes comment lines only and keeps the author's text.
 */
class SourcePatcherTest {

    /**
     * Patches a source held in memory.
     *
     * @param source the Java source
     * @return the patch result
     * @throws Exception if the source does not parse
     */
    private PatchResult patch(String source) throws Exception {
        return new JavaCodeCommenter().fromString(source).patch();
    }

    /**
     * Removing the inserted lines must give back the original source character for
     * character, odd formatting included.
     */
    @Test
    void insertionKeepsEveryOtherCharacter() throws Exception {
        String source = """
                package demo;

                /** Odd formatting on purpose. */
                public class Odd {
                    int   spaced  =  1 ;   // trailing comment

                    public int  twice( int x ){ return x*2; }
                }
                """;
        PatchResult result = patch(source);

        assertTrue(result.changed());
        String withoutAdded = result.patched().lines()
                .filter(line -> !result.edits().stream().flatMap(e -> e.newLines().stream()).toList().contains(line))
                .reduce("", (a, b) -> a + b + "\n");
        assertEquals(source, withoutAdded);
        assertTrue(result.patched().contains("    /**\n     * Twice.\n"));
    }

    /**
     * Existing Javadoc keeps its text; only the missing tags are added, in order.
     */
    @Test
    void completionAddsOnlyMissingTags() throws Exception {
        String source = """
                class A {
                    /**
                     * Hand-written summary.
                     *
                     * <p>Hand-written detail.
                     *
                     * @return the hand-written result
                     */
                    int add(int left, int right) { return left + right; }
                }
                """;
        String patched = patch(source).patched();

        assertTrue(patched.contains("""
                    /**
                     * Hand-written summary.
                     *
                     * <p>Hand-written detail.
                     *
                     * @param left the int value
                     * @param right the int value
                     * @return the hand-written result
                     */
                """));
    }

    /**
     * Javadoc that has tags but no summary gets a summary sentence above the tags.
     */
    @Test
    void missingSummaryIsWritten() throws Exception {
        String source = """
                class A {
                    /**
                     * @return the current line number
                     */
                    int getLine() { return 0; }
                }
                """;
        String patched = patch(source).patched();

        assertTrue(patched.contains("""
                    /**
                     * Returns the line.
                     *
                     * @return the current line number
                     */
                """), patched);
    }

    /**
     * A single-line Javadoc comment is expanded so that tags can be added below it.
     */
    @Test
    void singleLineJavadocIsExpanded() throws Exception {
        String source = """
                class A {
                    /** Says hello. */
                    String greet(String name) { return "hi " + name; }
                }
                """;
        String patched = patch(source).patched();

        assertTrue(patched.contains(
                "    /**\n     * Says hello.\n     *\n     * @param name the name\n     * @return "), patched);
    }

    /**
     * Javadoc goes above annotations, and a comment above the method becomes the summary
     * while staying where it is.
     */
    @Test
    void javadocGoesAboveAnnotationsAndKeepsComment() throws Exception {
        String source = """
                class A {
                    // Work out the total due
                    @Deprecated
                    double total(double amount) { return amount; }
                }
                """;
        String patched = patch(source).patched();

        assertTrue(patched.contains("""
                    // Work out the total due
                    /**
                     * Work out the total due.
                """));
        assertTrue(patched.contains("     */\n    @Deprecated\n"));
    }

    /**
     * A declaration that shares its line with other code is skipped, not mangled.
     */
    @Test
    void declarationSharingALineIsSkipped() throws Exception {
        String source = "/** Holder. */\nclass A { void run() {} }\n";
        PatchResult result = patch(source);

        assertFalse(result.changed());
        assertEquals(1, result.skipped().size());
        assertEquals(source, result.patched());
    }

    /**
     * Windows line endings are kept, and new lines use them too.
     */
    @Test
    void crlfLineEndingsAreKept() throws Exception {
        String source = "/** Holder of things. */\r\nclass A {\r\n    void run() {}\r\n}\r\n";
        String patched = patch(source).patched();

        assertFalse(patched.replace("\r\n", "").contains("\n"));
        assertTrue(patched.contains("    /**\r\n     * Run.\r\n     */\r\n    void run() {}\r\n"));
    }

    /**
     * {@code @Override} methods without Javadoc inherit it and are left alone.
     */
    @Test
    void overrideMethodsAreLeftAlone() throws Exception {
        String source = """
                /** A thing with a name. */
                class A {
                    @Override
                    public String toString() { return "A"; }
                }
                """;
        assertFalse(patch(source).changed());
    }

    /**
     * A fully documented source is returned unchanged and produces an empty diff.
     */
    @Test
    void documentedSourceIsUnchanged() throws Exception {
        String source = """
                /** A thing with a name. */
                class A {
                    /**
                     * Runs the thing.
                     */
                    void run() {}
                }
                """;
        PatchResult result = patch(source);
        assertEquals(source, result.patched());
        assertEquals("", result.unifiedDiff("A.java"));
    }

    /**
     * The diff shows added lines with context and a correct hunk header.
     */
    @Test
    void unifiedDiffShowsAddedLines() throws Exception {
        String source = "/** Holder of things. */\nclass A {\n    void run() {}\n}\n";
        String diff = patch(source).unifiedDiff("A.java");

        assertTrue(diff.startsWith("--- a/A.java\n+++ b/A.java\n@@ -1,4 +1,7 @@\n"));
        assertTrue(diff.contains("+    /**\n+     * Run.\n+     */\n     void run() {}\n"));
    }

    /**
     * The safety check refuses a result whose code differs from the original.
     */
    @Test
    void verifySameCodeRefusesChangedCode() {
        assertThrows(IllegalStateException.class,
                () -> SourcePatcher.verifySameCode("class A { int x = 1; }", "class A { int x = 2; }"));
        SourcePatcher.verifySameCode("class A { int x = 1; }", "/** Doc. */\nclass A { int x = 1; }");
    }
}
