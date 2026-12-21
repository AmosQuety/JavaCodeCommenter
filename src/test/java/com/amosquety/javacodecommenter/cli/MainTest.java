package com.amosquety.javacodecommenter.cli;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the command-line options end to end, on files in a temporary directory.
 */
class MainTest {

    private static final String UNDOCUMENTED = """
            package demo;

            public class Service {
                public int twice(int value) {
                    return value * 2;
                }
            }
            """;

    private static final String DOCUMENTED = """
            package demo;

            /** Doubles numbers on request. */
            public class Service {
                /**
                 * Doubles a number.
                 *
                 * @param value the number to double
                 * @return twice the number
                 */
                public int twice(int value) {
                    return value * 2;
                }
            }
            """;

    @TempDir
    Path dir;

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();
    private PrintStream originalOut;
    private PrintStream originalErr;

    /**
     * Captures standard output and error.
     */
    @BeforeEach
    void capture() {
        originalOut = System.out;
        originalErr = System.err;
        System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
    }

    /**
     * Restores standard output and error.
     */
    @AfterEach
    void restore() {
        System.setOut(originalOut);
        System.setErr(originalErr);
    }

    /**
     * Writes a Java file under the temporary directory.
     *
     * @param relative the path inside the directory
     * @param content  the source
     * @return the file
     * @throws Exception if the file cannot be written
     */
    private Path write(String relative, String content) throws Exception {
        Path file = dir.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        return file;
    }

    /**
     * Returns captured standard output.
     *
     * @return the output so far
     */
    private String stdout() {
        return out.toString(StandardCharsets.UTF_8);
    }

    /**
     * {@code --dry-run} prints a diff and writes nothing.
     */
    @Test
    void dryRunWritesNothing() throws Exception {
        Path file = write("src/Service.java", UNDOCUMENTED);

        assertEquals(0, Main.run("generate", dir.resolve("src").toString(), "--dry-run"));
        assertEquals(UNDOCUMENTED, Files.readString(file));
        assertTrue(stdout().contains("+    /**"));
        assertTrue(stdout().contains("Nothing was written (--dry-run)."));
    }

    /**
     * {@code --in-place --backup} writes the file and keeps a copy of the original.
     */
    @Test
    void inPlaceWithBackup() throws Exception {
        Path file = write("Service.java", UNDOCUMENTED);

        assertEquals(0, Main.run("generate", file.toString(), "--in-place", "--backup"));
        assertTrue(Files.readString(file).contains("/**"));
        assertEquals(UNDOCUMENTED, Files.readString(dir.resolve("Service.java.bak")));
    }

    /**
     * {@code --output} writes a documented copy of one file.
     */
    @Test
    void outputWritesACopy() throws Exception {
        Path file = write("Service.java", UNDOCUMENTED);
        Path copy = dir.resolve("out/Documented.java");

        assertEquals(0, Main.run("generate", file.toString(), "-o", copy.toString()));
        assertEquals(UNDOCUMENTED, Files.readString(file));
        assertTrue(Files.readString(copy).contains("     * Twice."));
    }

    /**
     * {@code --output-dir} mirrors a directory tree and leaves the originals alone.
     */
    @Test
    void outputDirMirrorsTree() throws Exception {
        Path file = write("src/demo/Service.java", UNDOCUMENTED);
        Path target = dir.resolve("documented");

        assertEquals(0, Main.run("generate", dir.resolve("src").toString(), "--output-dir", target.toString()));
        assertEquals(UNDOCUMENTED, Files.readString(file));
        assertTrue(Files.readString(target.resolve("demo/Service.java")).contains("/**"));
    }

    /**
     * Options that cannot work together are a usage error (exit 2).
     */
    @Test
    void conflictingOptionsAreRejected() throws Exception {
        Path file = write("Service.java", UNDOCUMENTED);

        assertEquals(2, Main.run("generate", file.toString(), "-i", "-o", dir.resolve("x.java").toString()));
        assertEquals(2, Main.run("generate", file.toString(), "--backup"));
        assertEquals(2, Main.run("generate", file.toString(), "--output-dir", dir.resolve("x").toString()));
        assertEquals(UNDOCUMENTED, Files.readString(file));
    }

    /**
     * {@code validate} exits 1 on errors, 0 when clean, and 1 with {@code --fail-on-todo}
     * when placeholders remain.
     */
    @Test
    void validateExitCodes() throws Exception {
        Path bad = write("bad/Service.java", UNDOCUMENTED);
        Path good = write("good/Service.java", DOCUMENTED);
        Path todo = write("todo/Service.java", DOCUMENTED.replace("Doubles a number.", "TODO describe this."));

        assertEquals(1, Main.run("validate", bad.toString()));
        assertEquals(0, Main.run("validate", good.toString()));
        assertEquals(0, Main.run("validate", todo.toString()));
        assertEquals(1, Main.run("validate", todo.toString(), "--fail-on-todo"));
    }

    /**
     * JSON output carries the check category and a summary.
     */
    @Test
    void validateJson() throws Exception {
        Path bad = write("Service.java", UNDOCUMENTED);

        Main.run("validate", bad.toString(), "--format", "json");
        String json = stdout().strip();
        assertTrue(json.startsWith("{\"reports\":["));
        assertTrue(json.contains("\"check\":\"missing\""));
        assertTrue(json.contains("\"summary\":{\"files\":1,\"errors\":2"));
    }

    /**
     * {@code coverage --fail-below} fails under the threshold, and the badge file is written.
     */
    @Test
    void coverageThresholdAndBadge() throws Exception {
        write("src/demo/Service.java", UNDOCUMENTED);
        Path badge = dir.resolve("badge.json");

        assertEquals(1, Main.run("coverage", dir.resolve("src").toString(), "--fail-below", "50",
                "--badge-output", badge.toString()));
        assertTrue(Files.readString(badge).contains("\"message\": \"0%\""));
        assertEquals(0, Main.run("coverage", dir.resolve("src").toString(), "--fail-below", "0"));
    }

    /**
     * Directories are scanned recursively, skipping build output, test directories for
     * coverage, and excluded patterns.
     */
    @Test
    void excludesApply() throws Exception {
        write("project/src/main/java/demo/Service.java", DOCUMENTED);
        write("project/src/test/java/demo/ServiceTest.java", UNDOCUMENTED);
        write("project/target/generated/Gen.java", UNDOCUMENTED);
        write("project/src/main/java/legacy/Old.java", UNDOCUMENTED);
        String project = dir.resolve("project").toString();

        assertEquals(0, Main.run("coverage", project, "--fail-below", "100", "-e", "legacy"));
        assertEquals(1, Main.run("validate", project, "-e", "legacy"));
        assertFalse(stdout().contains("Gen.java"));
    }

    /**
     * Generation reports its gaps, and {@code review --list} lists them without
     * changing the file.
     */
    @Test
    void generateReportsGapsAndReviewListsThem() throws Exception {
        Path file = write("Shipping.java", "class Shipping {\n    void ship(Order order) {}\n}\n");

        assertEquals(0, Main.run("generate", file.toString(), "-i"));
        assertTrue(stdout().contains("1 gap left as \"TODO(javacodecommenter)\" for you to fill"));
        assertTrue(stdout().contains("Next: fill the gaps with `javacc review"));
        String generated = Files.readString(file);

        assertEquals(0, Main.run("review", file.toString(), "--list"));
        assertTrue(stdout().contains("gap  in ship: @param order TODO(javacodecommenter): describe"), stdout());
        assertEquals(generated, Files.readString(file));
    }

    /**
     * {@code --version} prints the tool name.
     */
    @Test
    void versionIsPrinted() {
        assertEquals(0, Main.run("--version"));
        assertTrue(stdout().startsWith("JavaCodeCommenter "));
    }
}
