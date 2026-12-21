package com.amosquety.javacodecommenter.review;

import java.util.Objects;

/**
 * One thing a person should look at in {@code javacc review}.
 *
 * @param kind        what kind of item it is
 * @param line        the 1-based line it starts on
 * @param endLine     the 1-based line it ends on (the same as {@code line} for a gap)
 * @param declaration the name of the declaration it belongs to, or an empty string
 * @param text        the line's text as shown to the person
 */
public record ReviewItem(Kind kind, int line, int endLine, String declaration, String text) {

    /**
     * The kinds of review item.
     */
    public enum Kind {
        /** A {@code TODO(javacodecommenter)} marker that only a person can fill. */
        GAP,
        /** A comment that the Javadoc below it now repeats word for word. */
        COMMENT
    }

    /**
     * Creates a review item.
     *
     * @param kind        the kind of item
     * @param line        the first line
     * @param endLine     the last line
     * @param declaration the declaration name
     * @param text        the text shown
     */
    public ReviewItem {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(declaration, "declaration");
        Objects.requireNonNull(text, "text");
    }
}
