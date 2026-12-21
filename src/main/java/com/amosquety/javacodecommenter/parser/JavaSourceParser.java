package com.amosquety.javacodecommenter.parser;

import com.amosquety.javacodecommenter.model.MethodInfo;
import com.amosquety.javacodecommenter.model.SourceSpan;
import com.amosquety.javacodecommenter.model.ThrowFact;
import com.amosquety.javacodecommenter.model.TypeInfo;
import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.Problem;
import com.github.javaparser.Range;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.AnnotationDeclaration;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.CallableDeclaration;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.EnumDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.body.RecordDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.comments.BlockComment;
import com.github.javaparser.ast.comments.Comment;
import com.github.javaparser.ast.comments.JavadocComment;
import com.github.javaparser.ast.comments.LineComment;
import com.github.javaparser.ast.expr.BooleanLiteralExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.LambdaExpr;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.github.javaparser.ast.stmt.BlockStmt;
import com.github.javaparser.ast.stmt.IfStmt;
import com.github.javaparser.ast.stmt.LocalClassDeclarationStmt;
import com.github.javaparser.ast.stmt.LocalRecordDeclarationStmt;
import com.github.javaparser.ast.stmt.ReturnStmt;
import com.github.javaparser.ast.stmt.Statement;
import com.github.javaparser.ast.stmt.ThrowStmt;
import com.github.javaparser.ast.stmt.TryStmt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Parses a Java source file and extracts its documentable declarations (types, methods
 * and constructors), their existing Javadoc, and the facts the code itself states.
 *
 * <p>Facts read from a body are only those the code proves: the exceptions thrown with
 * {@code throw new ...}, the {@code if} condition that guards such a throw, and the
 * expression a single-statement boolean method returns.
 */
public class JavaSourceParser {

    /** Longest condition or expression quoted into generated Javadoc. */
    private static final int MAX_QUOTED_LENGTH = 100;

    /** Comments that are directives, licence text or code rather than a description. */
    private static final Pattern NOT_A_SUMMARY = Pattern.compile(
            "(?is)^(todo|fixme|xxx|hack|nosonar|noinspection|checkstyle|language=|region|endregion|"
                    + "copyright|spotless|@).*|.*[;{}]\\s*$");

    private final Path filePath;
    private final String source;
    private final List<String> sourceLines;
    private final CompilationUnit compilationUnit;

    /**
     * Reads and parses the given Java source file.
     *
     * @param filePath path to the {@code .java} file to parse
     * @throws IOException if the file cannot be read or does not parse as Java
     */
    public JavaSourceParser(Path filePath) throws IOException {
        this(Objects.requireNonNull(filePath, "filePath"),
                Files.readString(filePath, StandardCharsets.UTF_8));
    }

    /**
     * Parses Java source held in memory.
     *
     * @param filePath the path to report for this source, or {@code null} if it has none
     * @param source   the Java source code
     * @throws IOException if the source does not parse as Java
     */
    public JavaSourceParser(Path filePath, String source) throws IOException {
        this.filePath = filePath;
        this.source = Objects.requireNonNull(source, "source");
        this.sourceLines = source.lines().toList();
        ParseResult<CompilationUnit> result = new JavaParser(configuration(true)).parse(source);
        if (!result.isSuccessful() || result.getResult().isEmpty()) {
            throw new IOException("Could not parse " + (filePath == null ? "<string>" : filePath) + ": "
                    + result.getProblems().stream()
                    .map(Problem::getMessage)
                    .map(message -> message.lines().findFirst().orElse(message))
                    .collect(Collectors.joining("; ")));
        }
        this.compilationUnit = result.getResult().get();
    }

    /**
     * Creates the parser configuration shared by every parse: modern Java syntax and
     * a tab width of 1, so that columns count characters.
     *
     * @param attributeComments whether comments are attached to the nodes they precede
     * @return the configuration
     */
    public static ParserConfiguration configuration(boolean attributeComments) {
        return new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setAttributeComments(attributeComments)
                .setTabSize(1);
    }

    /**
     * Parses source into a compilation unit.
     *
     * @param source            the Java source code
     * @param attributeComments whether comments are kept and attached to the nodes they precede
     * @return the compilation unit, or empty if the source does not parse
     */
    public static Optional<CompilationUnit> parse(String source, boolean attributeComments) {
        ParserConfiguration configuration = configuration(attributeComments);
        if (!attributeComments) {
            configuration.setStoreTokens(false);
        }
        ParseResult<CompilationUnit> result = new JavaParser(configuration).parse(source);
        if (!result.isSuccessful()) {
            return Optional.empty();
        }
        return result.getResult();
    }

    /**
     * Extracts every method and constructor in the file, nested and local types included.
     *
     * @return the parsed callables in source order
     */
    public List<MethodInfo> extractMethods() {
        List<MethodInfo> methods = new ArrayList<>();
        for (CallableDeclaration<?> callable : compilationUnit.findAll(CallableDeclaration.class)) {
            methods.add(toMethodInfo(callable));
        }
        return methods;
    }

    /**
     * Extracts every class, interface, enum, record and annotation type in the file.
     * Local types declared inside a method body are left out, because the
     * {@code javadoc} tool never documents them; their methods are still extracted.
     *
     * @return the parsed types in source order
     */
    public List<TypeInfo> extractTypes() {
        List<TypeInfo> types = new ArrayList<>();
        for (TypeDeclaration<?> type : compilationUnit.findAll(TypeDeclaration.class)) {
            boolean local = type.getParentNode()
                    .map(parent -> parent instanceof LocalClassDeclarationStmt || parent instanceof LocalRecordDeclarationStmt)
                    .orElse(false);
            if (!local) {
                types.add(toTypeInfo(type));
            }
        }
        return types;
    }

    /**
     * Converts a method or constructor declaration into a {@link MethodInfo}.
     *
     * @param callable the declaration
     * @return the method information, with body facts and source positions
     */
    private MethodInfo toMethodInfo(CallableDeclaration<?> callable) {
        List<String> paramNames = new ArrayList<>();
        List<String> paramTypes = new ArrayList<>();
        for (Parameter param : callable.getParameters()) {
            paramNames.add(param.getNameAsString());
            paramTypes.add(param.getTypeAsString() + (param.isVarArgs() ? "..." : ""));
        }

        List<String> exceptions = new ArrayList<>();
        callable.getThrownExceptions().forEach(e -> exceptions.add(e.asString()));

        boolean isConstructor = callable instanceof ConstructorDeclaration;
        String returnType = callable instanceof MethodDeclaration method ? method.getTypeAsString() : "void";

        MethodInfo info = new MethodInfo(callable.getNameAsString(), paramNames, paramTypes, returnType,
                exceptions, beginLine(callable));
        info.setKind(isConstructor ? MethodInfo.Kind.CONSTRUCTOR : MethodInfo.Kind.METHOD);
        info.setOverride(callable.isAnnotationPresent("Override"));
        applyComments(callable, info::setExistingJavadoc, info::setJavadocSpan, info::setCommentSummary);
        info.setDeclarationSpan(span(callable).orElse(null));

        Optional<BlockStmt> body = callable instanceof MethodDeclaration method
                ? method.getBody()
                : Optional.of(((ConstructorDeclaration) callable).getBody());
        body.ifPresent(block -> {
            info.setBodyThrows(throwFacts(callable, block));
            if (returnType.equals("boolean") || returnType.equals("Boolean")) {
                info.setBooleanReturnExpression(booleanReturn(block).orElse(null));
            }
        });
        return info;
    }

    /**
     * Converts a type declaration into a {@link TypeInfo}.
     *
     * @param type the declaration
     * @return the type information, with source positions
     */
    private TypeInfo toTypeInfo(TypeDeclaration<?> type) {
        TypeInfo.Kind kind;
        List<String> names = new ArrayList<>();
        List<String> types = new ArrayList<>();
        if (type instanceof RecordDeclaration record) {
            kind = TypeInfo.Kind.RECORD;
            record.getParameters().forEach(p -> {
                names.add(p.getNameAsString());
                types.add(p.getTypeAsString());
            });
        } else if (type instanceof EnumDeclaration) {
            kind = TypeInfo.Kind.ENUM;
        } else if (type instanceof AnnotationDeclaration) {
            kind = TypeInfo.Kind.ANNOTATION;
        } else if (type.isClassOrInterfaceDeclaration() && type.asClassOrInterfaceDeclaration().isInterface()) {
            kind = TypeInfo.Kind.INTERFACE;
        } else {
            kind = TypeInfo.Kind.CLASS;
        }

        TypeInfo info = new TypeInfo(type.getNameAsString(), kind, names, types, beginLine(type));
        applyComments(type, info::setExistingJavadoc, info::setJavadocSpan, info::setCommentSummary);
        info.setDeclarationSpan(span(type).orElse(null));
        return info;
    }

    /**
     * Reads the comment attached to a declaration: Javadoc content and position, or a
     * plain comment that can serve as the summary.
     *
     * @param declaration the declaration
     * @param javadocSink receives the Javadoc content
     * @param spanSink    receives the Javadoc position
     * @param summarySink receives a summary taken from a plain comment
     */
    private void applyComments(BodyDeclaration<?> declaration, Consumer<String> javadocSink,
                               Consumer<SourceSpan> spanSink, Consumer<String> summarySink) {
        Optional<Comment> comment = declaration.getComment();
        if (comment.isEmpty()) {
            return;
        }
        if (comment.get() instanceof JavadocComment javadoc) {
            javadocSink.accept(javadoc.getContent());
            span(javadoc).ifPresent(spanSink);
        } else {
            commentSummary(comment.get(), declaration).ifPresent(summarySink);
        }
    }

    /**
     * Turns a plain comment directly above a declaration into a summary sentence. Runs
     * of consecutive {@code //} lines are joined. Comments that look like code,
     * directives or licence text are not used.
     *
     * @param comment     the comment attached to the declaration
     * @param declaration the declaration
     * @return the summary sentence, or empty when the comment is not usable
     */
    private Optional<String> commentSummary(Comment comment, Node declaration) {
        Optional<Range> commentRange = comment.getRange();
        Optional<Range> declarationRange = declaration.getRange();
        if (commentRange.isEmpty() || declarationRange.isEmpty()
                || commentRange.get().end.line != declarationRange.get().begin.line - 1) {
            return Optional.empty();
        }

        String text;
        if (comment instanceof LineComment) {
            TreeMap<Integer, LineComment> byLine = new TreeMap<>();
            for (Comment other : compilationUnit.getAllComments()) {
                if (other instanceof LineComment line && line.getRange().isPresent()) {
                    byLine.put(line.getRange().get().begin.line, line);
                }
            }
            List<String> parts = new ArrayList<>();
            int line = commentRange.get().begin.line;
            int column = commentRange.get().begin.column;
            while (byLine.containsKey(line) && byLine.get(line).getRange().get().begin.column == column
                    && isAloneOnLine(line, column)) {
                parts.add(0, byLine.get(line).getContent().strip());
                line--;
            }
            if (parts.isEmpty()) {
                return Optional.empty();
            }
            text = String.join(" ", parts);
        } else if (comment instanceof BlockComment) {
            text = comment.getContent().lines()
                    .map(l -> l.strip().replaceFirst("^\\*\\s?", ""))
                    .filter(l -> !l.isBlank())
                    .collect(Collectors.joining(" "));
        } else {
            return Optional.empty();
        }

        text = text.replaceFirst("^[/*\\s]+", "").strip();
        if (text.length() < 3 || NOT_A_SUMMARY.matcher(text).matches() || text.contains("*/")
                || text.chars().noneMatch(Character::isLetter)) {
            return Optional.empty();
        }
        text = Character.toUpperCase(text.charAt(0)) + text.substring(1);
        if (!text.endsWith(".") && !text.endsWith("!") && !text.endsWith("?")) {
            text = text + ".";
        }
        return Optional.of(text);
    }

    /**
     * Checks that only whitespace precedes a column on a source line, so that a trailing
     * {@code //} comment after code is not mistaken for a description.
     *
     * @param line   the 1-based line
     * @param column the 1-based column where the comment starts
     * @return {@code true} if the comment starts the line
     */
    private boolean isAloneOnLine(int line, int column) {
        if (line < 1 || line > sourceLines.size()) {
            return false;
        }
        String text = sourceLines.get(line - 1);
        return column - 1 <= text.length() && text.substring(0, column - 1).isBlank();
    }

    /**
     * Collects the exceptions a body throws with {@code throw new ...}, with the
     * {@code if} condition that guards each throw when the code states one. Throws in
     * lambdas, nested or anonymous classes, and in {@code try} blocks that catch, are
     * skipped because they may not leave this method.
     *
     * @param callable the method or constructor
     * @param body     its body
     * @return the throw facts, one per exception type, in source order
     */
    private List<ThrowFact> throwFacts(CallableDeclaration<?> callable, BlockStmt body) {
        Map<String, List<String>> conditions = new LinkedHashMap<>();
        Set<String> unguarded = new LinkedHashSet<>();

        for (ThrowStmt throwStmt : body.findAll(ThrowStmt.class)) {
            if (!(throwStmt.getExpression() instanceof ObjectCreationExpr creation)
                    || creation.getAnonymousClassBody().isPresent()
                    || !belongsTo(throwStmt, callable)) {
                continue;
            }
            String type = creation.getType().getNameAsString();
            List<String> known = conditions.computeIfAbsent(type, t -> new ArrayList<>());
            Optional<String> condition = guardingCondition(throwStmt);
            if (condition.isEmpty()) {
                unguarded.add(type);
            } else if (!known.contains(condition.get())) {
                known.add(condition.get());
            }
        }

        List<ThrowFact> facts = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : conditions.entrySet()) {
            List<String> known = entry.getValue();
            String condition = null;
            if (!unguarded.contains(entry.getKey()) && !known.isEmpty() && known.size() <= 2) {
                condition = known.stream().map(c -> "{@code " + c + "}").collect(Collectors.joining(" or "));
            }
            facts.add(new ThrowFact(entry.getKey(), condition));
        }
        return facts;
    }

    /**
     * Checks that a throw statement runs as part of the given callable rather than in a
     * lambda, a nested or anonymous class, or a {@code try} block that catches.
     *
     * @param node     the throw statement
     * @param callable the method or constructor
     * @return {@code true} if the throw can leave the callable
     */
    private boolean belongsTo(Node node, CallableDeclaration<?> callable) {
        Node current = node;
        while (current.getParentNode().isPresent()) {
            Node parent = current.getParentNode().get();
            if (parent == callable) {
                return true;
            }
            if (parent instanceof LambdaExpr || parent instanceof TypeDeclaration
                    || parent instanceof ObjectCreationExpr || parent instanceof CallableDeclaration) {
                return false;
            }
            if (parent instanceof TryStmt tryStmt && tryStmt.getTryBlock() == current
                    && !tryStmt.getCatchClauses().isEmpty()) {
                return false;
            }
            current = parent;
        }
        return false;
    }

    /**
     * Finds the condition of an {@code if} whose then-branch is exactly this throw, or a
     * block holding only this throw.
     *
     * @param throwStmt the throw statement
     * @return the condition source text, or empty when the throw is not guarded that way
     */
    private Optional<String> guardingCondition(ThrowStmt throwStmt) {
        Node child = throwStmt;
        Optional<Node> parent = throwStmt.getParentNode();
        if (parent.isPresent() && parent.get() instanceof BlockStmt block && block.getStatements().size() == 1) {
            child = block;
            parent = block.getParentNode();
        }
        if (parent.isPresent() && parent.get() instanceof IfStmt ifStmt && ifStmt.getThenStmt() == child) {
            return quotable(ifStmt.getCondition());
        }
        return Optional.empty();
    }

    /**
     * Returns the expression a boolean body returns when the body is one {@code return}.
     *
     * @param body the method body
     * @return the returned expression's source text, or empty
     */
    private Optional<String> booleanReturn(BlockStmt body) {
        if (body.getStatements().size() != 1) {
            return Optional.empty();
        }
        Statement only = body.getStatement(0);
        if (only instanceof ReturnStmt returnStmt && returnStmt.getExpression().isPresent()
                && !(returnStmt.getExpression().get() instanceof BooleanLiteralExpr)) {
            return quotable(returnStmt.getExpression().get());
        }
        return Optional.empty();
    }

    /**
     * Returns an expression's text if it can sit inside {@code {@code ...}} in a Javadoc
     * comment: one line, short, with no braces, at-signs or comment terminator.
     *
     * @param expression the expression
     * @return the text, or empty if it cannot be quoted safely
     */
    private Optional<String> quotable(Expression expression) {
        String text = expression.toString();
        if (text.contains("\n") || text.contains("{") || text.contains("}") || text.contains("*/")
                || text.contains("@") || text.length() > MAX_QUOTED_LENGTH) {
            return Optional.empty();
        }
        return Optional.of(text);
    }

    /**
     * Returns the line a node begins on.
     *
     * @param node the node
     * @return the 1-based line, or 0 when unknown
     */
    private static int beginLine(Node node) {
        return node.getBegin().map(p -> p.line).orElse(0);
    }

    /**
     * Returns a node's position as a {@link SourceSpan}.
     *
     * @param node the node
     * @return the span, or empty when the node has no position
     */
    private static Optional<SourceSpan> span(Node node) {
        return node.getRange().map(r -> new SourceSpan(r.begin.line, r.begin.column, r.end.line, r.end.column));
    }

    /**
     * Returns the source code exactly as it was read.
     *
     * @return the original source text
     */
    public String getSourceCode() {
        return source;
    }

    /**
     * Returns the path of the parsed source file.
     *
     * @return the file path, or {@code null} for in-memory source
     */
    public Path getFilePath() {
        return filePath;
    }

    /**
     * Returns the parsed compilation unit for further inspection.
     *
     * @return the compilation unit
     */
    public CompilationUnit getCompilationUnit() {
        return compilationUnit;
    }
}
