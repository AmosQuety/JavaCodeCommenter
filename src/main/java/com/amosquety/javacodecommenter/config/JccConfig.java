package com.amosquety.javacodecommenter.config;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Settings read from a {@code .javacodecommenter.yaml} file.
 *
 * <p>As in PyCodeCommenter, two keys change behaviour: the top-level {@code exclude}
 * list, which is the default for every command's {@code --exclude}, and
 * {@code coverage.threshold}, which is the default for {@code coverage --fail-below}.
 *
 * @param source            the file the settings came from, or {@code null} when none was found
 * @param exclude           exclusion patterns for directory targets
 * @param coverageThreshold the coverage percentage below which {@code coverage} fails, or {@code null}
 */
public record JccConfig(Path source, List<String> exclude, Double coverageThreshold) {

    /**
     * Creates the settings.
     *
     * @param source            the configuration file, or {@code null}
     * @param exclude           exclusion patterns
     * @param coverageThreshold the coverage threshold, or {@code null}
     */
    public JccConfig {
        exclude = exclude == null ? List.of() : List.copyOf(exclude);
    }

    /**
     * Returns the settings used when no configuration file exists.
     *
     * @return empty settings
     */
    public static JccConfig empty() {
        return new JccConfig(null, List.of(), null);
    }

    /**
     * Returns the coverage threshold, if one is configured.
     *
     * @return the threshold percentage, or empty
     */
    public Optional<Double> getCoverageThreshold() {
        return Optional.ofNullable(coverageThreshold);
    }
}
