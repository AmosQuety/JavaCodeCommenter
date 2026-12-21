package com.amosquety.javacodecommenter.review;

import com.amosquety.javacodecommenter.JavaCodeCommenter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests finding review items, applying decisions, and the review session.
 */
class ReviewTest {

    /** Source as generation leaves it: two gaps and a comment the summary repeats. */
    private static final String GENERATED;

    static {
        try {
            GENERATED = new JavaCodeCommenter().fromString("""
                    /** Ships orders to customers. */
                    class Shipping {
                        // Send the order to the carrier
                        void ship(Order order) throws java.util.concurrent.TimeoutException {
                        }
                    }
                    """).getPatchedCode();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Gaps and the repeated comment are found, in line order.
     */
    @Test
    void findsGapsAndRepeatedComments() throws Exception {
        List<ReviewItem> items = Reviewer.find(GENERATED);

        assertEquals(List.of(ReviewItem.Kind.COMMENT, ReviewItem.Kind.GAP, ReviewItem.Kind.GAP),
                items.stream().map(ReviewItem::kind).toList());
        assertEquals("ship", items.get(1).declaration());
        assertTrue(items.get(1).text().startsWith("@param order TODO(javacodecommenter)"));
    }

    /**
     * Filling and removing change only those lines, and the code stays the same.
     */
    @Test
    void appliesDecisions() throws Exception {
        List<ReviewItem> items = Reviewer.find(GENERATED);

        String result = Reviewer.apply(GENERATED, List.of(
                new Reviewer.Decision(items.get(0), null),
                new Reviewer.Decision(items.get(1), "the order to send"),
                new Reviewer.Decision(items.get(2), "if the carrier does not answer in time")));

        assertFalse(result.contains("// Send the order"));
        assertTrue(result.contains("@param order the order to send\n"));
        assertTrue(result.contains("@throws java.util.concurrent.TimeoutException if the carrier does not answer in time\n"));
        assertTrue(Reviewer.find(result).isEmpty());
    }

    /**
     * Text that would break the comment is refused.
     */
    @Test
    void refusesBadText() throws Exception {
        assertTrue(Reviewer.textProblem("ends it */").isPresent());
        assertTrue(Reviewer.textProblem("  ").isPresent());
        assertTrue(Reviewer.textProblem("the order").isEmpty());
        ReviewItem gap = Reviewer.find(GENERATED).get(1);
        assertThrows(IllegalArgumentException.class,
                () -> Reviewer.apply(GENERATED, List.of(new Reviewer.Decision(gap, "x */"))));
    }

    /**
     * Runs a session with scripted answers.
     *
     * @param file        the file to review
     * @param answers     the answers, one per line
     * @param interactive whether to behave as if at a terminal
     * @param listOnly    whether to only list
     * @return what the session printed
     * @throws Exception if the file cannot be read or written
     */
    private String session(Path file, String answers, boolean interactive, boolean listOnly) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new ReviewSession(new BufferedReader(new StringReader(answers)),
                new PrintStream(out, true, StandardCharsets.UTF_8), interactive)
                .run(List.of(file), listOnly);
        return out.toString(StandardCharsets.UTF_8);
    }

    /**
     * An interactive session fills, skips, re-asks after bad text, and saves.
     */
    @Test
    void interactiveSessionSaves(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("Shipping.java");
        Files.writeString(file, GENERATED);

        String output = session(file, "y\nf\nbad */\nthe order to send\ns\n", true, false);

        String saved = Files.readString(file);
        assertTrue(saved.contains("@param order the order to send"));
        assertTrue(saved.contains("TODO(javacodecommenter): describe when this is thrown"));
        assertFalse(saved.contains("// Send the order"));
        assertTrue(output.contains("Try again."));
        assertTrue(output.contains("1 filled, 1 removed."));
    }

    /**
     * Quitting keeps the decisions made so far; without a terminal nothing changes.
     */
    @Test
    void quitAndListOnly(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("Shipping.java");
        Files.writeString(file, GENERATED);

        String listed = session(file, "", false, false);
        assertEquals(GENERATED, Files.readString(file));
        assertTrue(listed.contains("2 gaps, 1 repeated comment to review in 1 file."));

        session(file, "n\nf\nthe order to send\nq\n", true, false);
        String saved = Files.readString(file);
        assertTrue(saved.contains("@param order the order to send"));
        assertTrue(saved.contains("// Send the order"));
    }
}
