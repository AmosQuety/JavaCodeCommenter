package com.amosquety.javacodecommenter.review;

import com.amosquety.javacodecommenter.generator.ParamDescriptionInferrer;
import com.amosquety.javacodecommenter.generator.SourcePatcher;
import com.amosquety.javacodecommenter.parser.JavaSourceParser;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.comments.Comment;
import com.github.javaparser.ast.comments.JavadocComment;
import com.github.javaparser.ast.comments.LineComment;
import com.github.javaparser.ast.nodeTypes.NodeWithSimpleName;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds what needs review in a source file and applies a person's decisions to it.
 *
 * <p>Two kinds of item are found, as in PyCodeCommenter's review: gaps, the
 * {@code TODO(javacodecommenter)} markers that generation leaves where the code cannot
 * say what something means, and comments directly above a Javadoc that the Javadoc's
 * summary now repeats (generation turns such a comment into the summary and leaves it in
 * place). Applying decisions changes only those lines, and the result is checked to have
 * the same code as the original before it is returned.
 */
public final class Reviewer {

    /** A gap marker, with the wording used for exceptions, and an optional full stop. */
    private static final Pattern GAP = Pattern.compile(
            Pattern.quote(ParamDescriptionInferrer.GUESS_MARKER) + "( when this is thrown)?\\.?");

    /** Leading decoration of a Javadoc line. */
    private static final Pattern DECORATION = Pattern.compile("^\\s*(/\\*\\*)?\\s*\\*?\\s?");

    /**
     * A decision about one item: fill a gap with text, or remove a repeated comment.
     *
     * @param item the item decided on
     * @param text the text for a gap, or {@code null} to remove a comment
     */
    public record Decision(ReviewItem item, String text) {
    }

    /**
     * Not instantiable.
     */
    private Reviewer() {
    }

    /**
     * Finds the gaps and repeated comments in a source, in line order.
     *
     * @param source the Java source
     * @return the review items
     * @throws IOException if the source does not parse
     */
    public static List<ReviewItem> find(String source) throws IOException {
        CompilationUnit unit = new JavaSourceParser(null, source).getCompilationUnit();
        List<String> lines = source.lines().toList();
        List<ReviewItem> items = new ArrayList<>();

        TreeMap<Integer, LineComment> lineComments = new TreeMap<>();
        for (Comment comment : unit.getAllComments()) {
            if (comment instanceof LineComment line && line.getRange().isPresent()) {
                int begin = line.getRange().get().begin.line;
                int column = line.getRange().get().begin.column;
                if (lines.get(begin - 1).substring(0, column - 1).isBlank()) {
                    lineComments.put(begin, line);
                }
            }
        }

        for (Comment comment : unit.getAllComments()) {
            if (!(comment instanceof JavadocComment javadoc) || javadoc.getRange().isEmpty()) {
                continue;
            }
            String declaration = declarationName(javadoc);
            int begin = javadoc.getRange().get().begin.line;
            int end = javadoc.getRange().get().end.line;
            for (int line = begin; line <= end; line++) {
                if (GAP.matcher(lines.get(line - 1)).find()) {
                    items.add(new ReviewItem(ReviewItem.Kind.GAP, line, line, declaration,
                            DECORATION.matcher(lines.get(line - 1)).replaceFirst("").strip()));
                }
            }
            repeatedComment(javadoc, begin, lineComments, declaration).ifPresent(items::add);
        }

        items.sort(Comparator.comparingInt(ReviewItem::line));
        return items;
    }

    /**
     * Finds a run of {@code //} lines directly above a Javadoc whose text is the
     * Javadoc's summary.
     *
     * @param javadoc      the Javadoc comment
     * @param begin        the Javadoc's first line
     * @param lineComments line comments that start their line, by line number
     * @param declaration  the declaration name
     * @return the repeated comment, if there is one
     */
    private static Optional<ReviewItem> repeatedComment(JavadocComment javadoc, int begin,
                                                        TreeMap<Integer, LineComment> lineComments,
                                                        String declaration) {
        int last = begin - 1;
        if (!lineComments.containsKey(last)) {
            return Optional.empty();
        }
        int first = last;
        while (lineComments.containsKey(first - 1)) {
            first--;
        }
        StringBuilder text = new StringBuilder();
        for (int line = first; line <= last; line++) {
            text.append(' ').append(lineComments.get(line).getContent().strip());
        }
        String summary = StaticJavaParser.parseJavadoc(javadoc.getContent()).getDescription().toText();
        if (summary.isBlank()) {
            return Optional.empty();
        }
        String firstSentence = normalize(summary).split("\\. ", 2)[0];
        if (!firstSentence.equals(normalize(text.toString()))) {
            return Optional.empty();
        }
        return Optional.of(new ReviewItem(ReviewItem.Kind.COMMENT, first, last, declaration,
                "//" + text));
    }

    /**
     * Normalizes text for comparison: lower case, single spaces, no final full stop.
     *
     * @param text the text
     * @return the normalized text
     */
    private static String normalize(String text) {
        String flat = text.strip().replaceAll("\\s+", " ").toLowerCase();
        return flat.endsWith(".") ? flat.substring(0, flat.length() - 1) : flat;
    }

    /**
     * Names the declaration a Javadoc comment documents.
     *
     * @param javadoc the comment
     * @return the declaration's simple name, or an empty string
     */
    private static String declarationName(JavadocComment javadoc) {
        Optional<Node> node = javadoc.getCommentedNode();
        if (node.isPresent() && node.get() instanceof NodeWithSimpleName<?> named) {
            return named.getNameAsString();
        }
        return "";
    }

    /**
     * Says why text cannot go into a Javadoc comment.
     *
     * @param text the text a person typed
     * @return the problem, or empty when the text can be used
     */
    public static Optional<String> textProblem(String text) {
        if (text == null || text.isBlank()) {
            return Optional.of("The text is empty.");
        }
        if (text.contains("*/")) {
            return Optional.of("The text can't contain */, which would end the comment.");
        }
        if (text.contains("\n") || text.contains("\r")) {
            return Optional.of("The text must be one line.");
        }
        if (GAP.matcher(text).find()) {
            return Optional.of("The text still holds the TODO marker.");
        }
        return Optional.empty();
    }

    /**
     * Applies decisions to a source: fills gaps and removes repeated comments.
     *
     * @param source    the original source
     * @param decisions the decisions; at most one per item
     * @return the changed source
     * @throws IllegalArgumentException if a fill text has a problem or an item no longer matches
     * @throws IllegalStateException    if the result's code would differ from the original
     */
    public static String apply(String source, List<Decision> decisions) {
        List<String> parts = new ArrayList<>(List.of(source.split("(?<=\n)", -1)));
        if (!parts.isEmpty() && parts.get(parts.size() - 1).isEmpty()) {
            parts.remove(parts.size() - 1);
        }
        Map<Integer, Decision> byLine = new TreeMap<>(Comparator.reverseOrder());
        for (Decision decision : decisions) {
            byLine.put(decision.item().line(), decision);
        }
        for (Decision decision : byLine.values()) {
            ReviewItem item = decision.item();
            if (item.kind() == ReviewItem.Kind.GAP) {
                Optional<String> problem = textProblem(decision.text());
                if (problem.isPresent()) {
                    throw new IllegalArgumentException(problem.get());
                }
                String line = parts.get(item.line() - 1);
                Matcher matcher = GAP.matcher(line);
                if (!matcher.find()) {
                    throw new IllegalArgumentException("Line " + item.line() + " no longer holds a gap");
                }
                parts.set(item.line() - 1, line.substring(0, matcher.start())
                        + decision.text().strip() + line.substring(matcher.end()));
            } else {
                for (int line = item.endLine(); line >= item.line(); line--) {
                    parts.remove(line - 1);
                }
            }
        }
        String result = String.join("", parts);
        SourcePatcher.verifySameCode(source, result);
        return result;
    }
}
