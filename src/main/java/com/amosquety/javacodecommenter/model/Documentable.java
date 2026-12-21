package com.amosquety.javacodecommenter.model;

import java.util.Optional;

/**
 * A declaration that can carry a Javadoc comment: a type, a method or a constructor.
 *
 * <p>Generation, validation and coverage treat every documentable declaration the same
 * way through this interface.
 */
public interface Documentable {

    /**
     * Returns the simple name of the declaration.
     *
     * @return the declaration name
     */
    String getName();

    /**
     * Returns a short label for the kind of declaration, such as {@code method} or {@code class}.
     *
     * @return the kind label
     */
    String kindLabel();

    /**
     * Returns the 1-based line where the declaration begins.
     *
     * @return the line number
     */
    int getLineNumber();

    /**
     * Indicates whether the declaration already has non-blank Javadoc.
     *
     * @return {@code true} if Javadoc is present
     */
    boolean hasExistingJavadoc();

    /**
     * Returns the existing Javadoc content, if any.
     *
     * @return the Javadoc content without its delimiters, or empty if none
     */
    Optional<String> getExistingJavadoc();

    /**
     * Indicates whether this declaration inherits its documentation instead of needing its
     * own, as an {@code @Override} method without Javadoc does.
     *
     * @return {@code true} if documentation is inherited
     */
    boolean inheritsDocumentation();

    /**
     * Returns the summary taken from a plain comment directly above the declaration, if any.
     *
     * @return the comment text as a sentence, or empty if there is no usable comment
     */
    Optional<String> getCommentSummary();

    /**
     * Returns where the declaration starts in the source (annotations included).
     *
     * @return the declaration span, or empty when the declaration was not read from source
     */
    Optional<SourceSpan> getDeclarationSpan();

    /**
     * Returns where the existing Javadoc comment sits in the source.
     *
     * @return the Javadoc span, or empty when there is none or it was not read from source
     */
    Optional<SourceSpan> getJavadocSpan();
}
