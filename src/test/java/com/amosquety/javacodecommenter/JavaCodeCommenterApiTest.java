package com.amosquety.javacodecommenter;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the library API added for parity with PyCodeCommenter's.
 */
class JavaCodeCommenterApiTest {

    /**
     * {@code fromString} and {@code getPatchedCode} work without files.
     */
    @Test
    void patchesSourceInMemory() throws Exception {
        String patched = new JavaCodeCommenter()
                .fromString("class A {\n    boolean isEmpty(int size) { return size == 0; }\n}\n")
                .getPatchedCode();

        assertTrue(patched.contains("@return {@code true} if {@code size == 0}, otherwise {@code false}"));
        assertTrue(patched.startsWith("/**\n * A.\n */\nclass A {"));
    }

    /**
     * Using the commenter before loading a source fails with a clear message.
     */
    @Test
    void requiresASource() {
        IllegalStateException error = assertThrows(IllegalStateException.class, () -> new JavaCodeCommenter().patch());
        assertTrue(error.getMessage().contains("fromFile"));
    }

    /**
     * Exclusion matches whole path parts and globs, not substrings.
     */
    @Test
    void exclusionPatterns() {
        assertTrue(JavaCodeCommenter.isExcluded(Path.of("target/A.java"), List.of("target")));
        assertTrue(JavaCodeCommenter.isExcluded(Path.of("a/generated/B.java"), List.of("**/generated/**")));
        assertTrue(JavaCodeCommenter.isExcluded(Path.of("legacy/x/C.java"), List.of("legacy/**")));
        assertFalse(JavaCodeCommenter.isExcluded(Path.of("targets/A.java"), List.of("target")));
    }

    /**
     * JSON escaping covers quotes, backslashes and control characters.
     */
    @Test
    void escapesJson() {
        assertEquals("a\\\"b\\\\c\\nd\\u0001", JavaCodeCommenter.escapeJson("a\"b\\c\nd\u0001"));
    }
}
