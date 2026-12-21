package com.amosquety.javacodecommenter.model;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Holds parsed information about a type declaration: a class, interface, enum, record
 * or annotation type.
 */
public class TypeInfo implements Documentable {

    /**
     * The kinds of type declaration the tool documents.
     */
    public enum Kind {
        /** A class. */
        CLASS,
        /** An interface. */
        INTERFACE,
        /** An enum. */
        ENUM,
        /** A record. */
        RECORD,
        /** An annotation type. */
        ANNOTATION
    }

    private final String name;
    private final Kind kind;
    private final int lineNumber;
    private final List<String> componentNames;
    private final List<String> componentTypes;
    private String existingJavadoc;
    private String commentSummary;
    private SourceSpan declarationSpan;
    private SourceSpan javadocSpan;

    /**
     * Creates type information.
     *
     * @param name           the simple type name
     * @param kind           the kind of type
     * @param componentNames the record component names (empty for other kinds)
     * @param componentTypes the record component types, in the same order
     * @param lineNumber     the 1-based line where the type begins
     */
    public TypeInfo(String name, Kind kind, List<String> componentNames, List<String> componentTypes,
                    int lineNumber) {
        this.name = Objects.requireNonNull(name, "name");
        this.kind = Objects.requireNonNull(kind, "kind");
        this.componentNames = List.copyOf(componentNames);
        this.componentTypes = List.copyOf(componentTypes);
        this.lineNumber = lineNumber;
    }

    @Override
    public String getName() { return name; }

    /**
     * Returns the kind of type.
     *
     * @return the kind
     */
    public Kind getKind() { return kind; }

    @Override
    public String kindLabel() {
        return switch (kind) {
            case CLASS -> "class";
            case INTERFACE -> "interface";
            case ENUM -> "enum";
            case RECORD -> "record";
            case ANNOTATION -> "annotation";
        };
    }

    /**
     * Returns the record component names, documented with {@code @param} tags.
     *
     * @return the component names, empty unless this is a record
     */
    public List<String> getComponentNames() { return Collections.unmodifiableList(componentNames); }

    /**
     * Returns the record component types, in the same order as the names.
     *
     * @return the component types
     */
    public List<String> getComponentTypes() { return Collections.unmodifiableList(componentTypes); }

    @Override
    public int getLineNumber() { return lineNumber; }

    @Override
    public boolean hasExistingJavadoc() { return existingJavadoc != null && !existingJavadoc.isBlank(); }

    @Override
    public Optional<String> getExistingJavadoc() { return Optional.ofNullable(existingJavadoc); }

    /**
     * Sets the existing Javadoc content.
     *
     * @param javadoc the Javadoc content, or {@code null} if none exists
     */
    public void setExistingJavadoc(String javadoc) { this.existingJavadoc = javadoc; }

    @Override
    public boolean inheritsDocumentation() { return false; }

    @Override
    public Optional<String> getCommentSummary() { return Optional.ofNullable(commentSummary); }

    /**
     * Sets the summary taken from a plain comment directly above the type.
     *
     * @param commentSummary the summary sentence, or {@code null}
     */
    public void setCommentSummary(String commentSummary) { this.commentSummary = commentSummary; }

    @Override
    public Optional<SourceSpan> getDeclarationSpan() { return Optional.ofNullable(declarationSpan); }

    /**
     * Sets where the declaration starts in the source.
     *
     * @param declarationSpan the declaration span
     */
    public void setDeclarationSpan(SourceSpan declarationSpan) { this.declarationSpan = declarationSpan; }

    @Override
    public Optional<SourceSpan> getJavadocSpan() { return Optional.ofNullable(javadocSpan); }

    /**
     * Sets where the existing Javadoc comment sits in the source.
     *
     * @param javadocSpan the Javadoc span
     */
    public void setJavadocSpan(SourceSpan javadocSpan) { this.javadocSpan = javadocSpan; }
}
