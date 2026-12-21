package com.amosquety.javacodecommenter.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Holds all parsed information about a Java method or constructor.
 */
public class MethodInfo implements Documentable {

    /**
     * Whether the callable is a method or a constructor.
     */
    public enum Kind {
        /** A method. */
        METHOD,
        /** A constructor. */
        CONSTRUCTOR
    }


    private String name;
    private List<String> paramNames;
    private List<String> paramTypes;
    private String returnType;
    private List<String> thrownExceptions;
    private boolean hasExistingJavadoc;
    private String existingJavadoc;
    private int lineNumber;
    private Kind kind = Kind.METHOD;
    private boolean override;
    private List<ThrowFact> bodyThrows = new ArrayList<>();
    private String booleanReturnExpression;
    private String commentSummary;
    private SourceSpan declarationSpan;
    private SourceSpan javadocSpan;

    /**
     * Creates method information from a parsed signature.
     *
     * @param name             the method name
     * @param paramNames       the parameter names, in declaration order
     * @param paramTypes       the parameter types, in declaration order
     * @param returnType       the declared return type ({@code void} if none)
     * @param thrownExceptions the declared thrown exception types
     * @param lineNumber       the 1-based line where the method begins
     */
    public MethodInfo(String name, List<String> paramNames, List<String> paramTypes,
                      String returnType, List<String> thrownExceptions, int lineNumber) {
        this.name = Objects.requireNonNull(name, "name");
        this.paramNames = Objects.requireNonNull(paramNames, "paramNames");
        this.paramTypes = Objects.requireNonNull(paramTypes, "paramTypes");
        this.returnType = Objects.requireNonNull(returnType, "returnType");
        this.thrownExceptions = Objects.requireNonNull(thrownExceptions, "thrownExceptions");
        this.lineNumber = lineNumber;
        this.hasExistingJavadoc = false;
        this.existingJavadoc = null;
    }

    /**
     * Returns the method name.
     *
     * @return the method name
     */
    @Override
    public String getName() { return name; }

    /**
     * Returns the parameter names in declaration order.
     *
     * @return the parameter names
     */
    public List<String> getParamNames() { return Collections.unmodifiableList(paramNames); }

    /**
     * Returns the parameter types in declaration order.
     *
     * @return the parameter types
     */
    public List<String> getParamTypes() { return Collections.unmodifiableList(paramTypes); }

    /**
     * Returns the declared return type.
     *
     * @return the return type, or {@code void} if the method returns nothing
     */
    public String getReturnType() { return returnType; }

    /**
     * Returns the declared thrown exception types.
     *
     * @return the thrown exception types
     */
    public List<String> getThrownExceptions() { return Collections.unmodifiableList(thrownExceptions); }

    /**
     * Returns the 1-based line where the method begins.
     *
     * @return the line number
     */
    @Override
    public int getLineNumber() { return lineNumber; }

    /**
     * Indicates whether the method already has a Javadoc comment.
     *
     * @return {@code true} if non-blank Javadoc is present
     */
    @Override
    public boolean hasExistingJavadoc() { return hasExistingJavadoc; }

    /**
     * Returns the existing Javadoc content, if any.
     *
     * @return an {@link Optional} containing the Javadoc content, or empty if none was set
     */
    @Override
    public Optional<String> getExistingJavadoc() { return Optional.ofNullable(existingJavadoc); }

    /**
     * Sets the existing Javadoc content and updates the presence flag.
     *
     * @param javadoc the Javadoc content, or {@code null} if none exists
     */
    public void setExistingJavadoc(String javadoc) {
        this.existingJavadoc = javadoc;
        this.hasExistingJavadoc = (javadoc != null && !javadoc.isBlank());
    }

    @Override
    public String kindLabel() {
        return kind == Kind.CONSTRUCTOR ? "constructor" : "method";
    }

    /**
     * Returns whether this is a method or a constructor.
     *
     * @return the kind
     */
    public Kind getKind() { return kind; }

    /**
     * Sets whether this is a method or a constructor.
     *
     * @param kind the kind
     */
    public void setKind(Kind kind) { this.kind = Objects.requireNonNull(kind, "kind"); }

    /**
     * Indicates whether the method is annotated with {@code @Override}.
     *
     * @return {@code true} for an overriding method
     */
    public boolean isOverride() { return override; }

    /**
     * Marks the method as annotated with {@code @Override}.
     *
     * @param override whether the method overrides another
     */
    public void setOverride(boolean override) { this.override = override; }

    /**
     * An {@code @Override} method without its own Javadoc inherits the overridden
     * method's documentation, as the {@code javadoc} tool does.
     *
     * @return {@code true} if the method overrides another and has no Javadoc of its own
     */
    @Override
    public boolean inheritsDocumentation() { return override && !hasExistingJavadoc; }

    /**
     * Returns the exceptions the body throws with {@code throw new ...}.
     *
     * @return the throw facts read from the body
     */
    public List<ThrowFact> getBodyThrows() { return Collections.unmodifiableList(bodyThrows); }

    /**
     * Sets the exceptions the body throws.
     *
     * @param bodyThrows the throw facts read from the body
     */
    public void setBodyThrows(List<ThrowFact> bodyThrows) {
        this.bodyThrows = new ArrayList<>(Objects.requireNonNull(bodyThrows, "bodyThrows"));
    }

    /**
     * Returns the expression a boolean method returns, when its body is a single
     * {@code return} statement.
     *
     * @return the returned expression's source text, or empty
     */
    public Optional<String> getBooleanReturnExpression() { return Optional.ofNullable(booleanReturnExpression); }

    /**
     * Sets the expression a boolean method returns.
     *
     * @param expression the returned expression's source text, or {@code null}
     */
    public void setBooleanReturnExpression(String expression) { this.booleanReturnExpression = expression; }

    @Override
    public Optional<String> getCommentSummary() { return Optional.ofNullable(commentSummary); }

    /**
     * Sets the summary taken from a plain comment directly above the method.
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
