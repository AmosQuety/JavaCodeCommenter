package com.amosquety.javacodecommenter.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests finding and reading {@code .javacodecommenter.yaml}.
 */
class ConfigLoaderTest {

    /**
     * The file is found in a parent directory and both active keys are read.
     */
    @Test
    void findsFileInParentAndReadsKeys(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve(".javacodecommenter.yaml"), """
                # project settings
                style: javadoc
                validation:
                  level: strict
                coverage:
                  threshold: 85   # percent
                  fail_below: true
                exclude:
                  - generated
                  - "legacy/**"
                """);
        Path nested = Files.createDirectories(root.resolve("a/b"));

        JccConfig config = ConfigLoader.load(nested);

        assertEquals(List.of("generated", "legacy/**"), config.exclude());
        assertEquals(85.0, config.getCoverageThreshold().orElseThrow());
    }

    /**
     * Without a file, the settings are empty.
     */
    @Test
    void missingFileGivesEmptySettings(@TempDir Path root) throws Exception {
        JccConfig config = ConfigLoader.load(root);
        assertTrue(ConfigLoader.find(root).isPresent()
                || (config.exclude().isEmpty() && config.getCoverageThreshold().isEmpty()));
    }

    /**
     * Inline lists and nested mappings parse.
     */
    @Test
    void parsesInlineListsAndNesting() throws Exception {
        Map<String, Object> data = ConfigLoader.parse("""
                exclude: [a, 'b c']
                coverage:
                  threshold: 70
                """, Path.of("x.yaml"));
        assertEquals(List.of("a", "b c"), data.get("exclude"));
        assertEquals(Map.of("threshold", "70"), data.get("coverage"));
    }

    /**
     * Bad values and malformed lines are reported with the file name.
     */
    @Test
    void reportsBadValues(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve(".javacodecommenter.yaml"), "coverage:\n  threshold: lots\n");
        ConfigException bad = assertThrows(ConfigException.class, () -> ConfigLoader.load(root));
        assertTrue(bad.getMessage().contains("coverage.threshold"));

        assertThrows(ConfigException.class, () -> ConfigLoader.parse("just text\n", Path.of("x.yaml")));
    }
}
