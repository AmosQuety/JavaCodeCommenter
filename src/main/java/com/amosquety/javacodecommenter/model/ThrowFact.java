package com.amosquety.javacodecommenter.model;

import java.util.Objects;
import java.util.Optional;

/**
 * An exception that a method or constructor body throws, read from a {@code throw new ...}
 * statement in the code itself.
 *
 * @param exceptionType the simple name of the thrown exception type
 * @param condition     the {@code if} condition guarding the throw, already written for
 *                      Javadoc (for example {@code {@code id == null}}), or {@code null}
 *                      when the throw is not guarded by a condition the tool can state
 */
public record ThrowFact(String exceptionType, String condition) {

    /**
     * Creates a throw fact.
     *
     * @param exceptionType the simple name of the thrown exception type
     * @param condition     the guarding condition, or {@code null} if it cannot be stated
     */
    public ThrowFact {
        Objects.requireNonNull(exceptionType, "exceptionType");
    }

    /**
     * Returns the guarding condition, if the code states one.
     *
     * @return the condition written for Javadoc, or empty when unknown
     */
    public Optional<String> getCondition() {
        return Optional.ofNullable(condition);
    }
}
