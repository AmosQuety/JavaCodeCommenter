package com.amosquety.javacodecommenter.generator;

import com.amosquety.javacodecommenter.model.Documentable;
import com.amosquety.javacodecommenter.model.MethodInfo;
import com.amosquety.javacodecommenter.model.SourceSpan;
import com.amosquety.javacodecommenter.model.TypeInfo;
import com.amosquety.javacodecommenter.parser.JavaSourceParser;
import com.github.javaparser.ast.CompilationUnit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Writes generated Javadoc into Java source without touching anything else.
 *
 * <p>Only comment lines are inserted or replaced; every other character of the file,
 * including formatting, blank lines, line endings and other comments, stays exactly as
 * it was. Existing Javadoc keeps the author's text: only the {@code @param},
 * {@code @return} and {@code @throws} tags it lacks are added, each in its usual place.
 * Before a result is returned the patched source is parsed again and compared with the
 * original, ignoring comments; if the code differs in any way the patch is refused.
 */
public class SourcePatcher {

    /** Context lines shown around each change in a diff. */
    private static final int CONTEXT = 3;

    /** Matches the leading decoration of a Javadoc line: indentation, opening and asterisk. */
    private static final Pattern DECORATION = Pattern.compile("^\\s*(/\\*\\*)?\\s*\\*?(?!/)\\s?");

    /** Matches the leading asterisk of a middle Javadoc line, to copy its style. */
    private static final Pattern STAR_PREFIX = Pattern.compile("^(\\s*\\*)(?!/)");

    private final JavadocGenerator generator;

    /**
     * Creates a patcher that uses the default generator.
     */
    public SourcePatcher() {
        this(new JavadocGenerator());
    }

    /**
     * Creates a patcher that uses the given generator.
     *
     * @param generator the generator that writes comment text
     */
    public SourcePatcher(JavadocGenerator generator) {
        this.generator = Objects.requireNonNull(generator, "generator");
    }

    /**
     * One change to the source: lines {@code startLine..endLine} are replaced by
     * {@code newLines}. An insertion has {@code endLine == startLine - 1}.
     *
     * @param startLine   the first replaced line, 1-based
     * @param endLine     the last replaced line, or {@code startLine - 1} for an insertion
     * @param newLines    the lines that take their place, without line endings
     * @param element     the declaration the change documents
     * @param completion  {@code true} when existing Javadoc was completed rather than written
     */
    public record Edit(int startLine, int endLine, List<String> newLines, Documentable element,
                       boolean completion) {

        /**
         * Creates an edit.
         *
         * @param startLine  the first replaced line, 1-based
         * @param endLine    the last replaced line, or {@code startLine - 1} for an insertion
         * @param newLines   the replacement lines
         * @param element    the declaration the change documents
         * @param completion whether existing Javadoc was completed
         */
        public Edit {
            newLines = List.copyOf(newLines);
        }
    }

    /**
     * The outcome of patching one source.
     *
     * @param original              the source as it was
     * @param patched               the source with Javadoc written in
     * @param edits                 the changes made, in line order
     * @param skipped               declarations left alone because they share a line with other code
     * @param factsFromCode         tags whose text came straight from the code
     * @param summariesFromComments summaries taken from a comment above the declaration
     * @param gaps                  parts left as {@code TODO(javacodecommenter)} for a person to fill
     */
    public record PatchResult(String original, String patched, List<Edit> edits, List<Documentable> skipped,
                              int factsFromCode, int summariesFromComments, int gaps) {

        /**
         * Creates a patch result.
         *
         * @param original              the source as it was
         * @param patched               the patched source
         * @param edits                 the changes made
         * @param skipped               declarations that could not be patched
         * @param factsFromCode         tags taken from the code
         * @param summariesFromComments summaries taken from comments
         * @param gaps                  parts left for a person to fill
         */
        public PatchResult {
            edits = List.copyOf(edits);
            skipped = List.copyOf(skipped);
        }

        /**
         * Indicates whether the patch changes the source.
         *
         * @return {@code true} if anything was written
         */
        public boolean changed() {
            return !edits.isEmpty();
        }

        /**
         * Counts new Javadoc comments written where there were none.
         *
         * @return the number of comments written
         */
        public int written() {
            return (int) edits.stream().filter(e -> !e.completion()).count();
        }

        /**
         * Counts existing Javadoc comments that had missing tags added.
         *
         * @return the number of comments completed
         */
        public int completed() {
            return (int) edits.stream().filter(Edit::completion).count();
        }

        /**
         * Renders the changes as a unified diff.
         *
         * @param label the file name shown in the diff header
         * @return the diff, or an empty string when nothing changed
         */
        public String unifiedDiff(String label) {
            return SourcePatcher.unifiedDiff(original, edits, label);
        }
    }

    /**
     * Writes missing Javadoc into a source and completes Javadoc that lacks tags.
     *
     * @param source  the original source
     * @param methods the methods and constructors parsed from it
     * @param types   the types parsed from it
     * @return the patch result
     * @throws IllegalStateException if the patched source would differ in code from the
     *                               original, which would be a bug; nothing is written then
     */
    public PatchResult patch(String source, List<MethodInfo> methods, List<TypeInfo> types) {
        SourceLines lines = SourceLines.of(source);
        List<Documentable> elements = new ArrayList<>(types);
        elements.addAll(methods);

        List<Edit> edits = new ArrayList<>();
        List<Documentable> skipped = new ArrayList<>();
        int facts = 0;
        int summaries = 0;
        for (Documentable element : elements) {
            if (element.inheritsDocumentation()) {
                continue;
            }
            Optional<Edit> edit;
            if (!element.hasExistingJavadoc()) {
                edit = writeNew(lines, element);
                if (edit.isPresent()) {
                    summaries += element.getCommentSummary().isPresent() ? 1 : 0;
                    facts += countFacts(generator.bodyLines(element));
                }
            } else {
                List<String> missing = generator.missingTagLines(element);
                boolean needsSummary = generator.needsSummary(element);
                if (missing.isEmpty() && !needsSummary) {
                    continue;
                }
                edit = complete(lines, element, missing, needsSummary);
                if (edit.isPresent()) {
                    facts += countFacts(missing);
                    summaries += needsSummary && element.getCommentSummary().isPresent() ? 1 : 0;
                }
            }
            if (edit.isPresent()) {
                edits.add(minimize(edit.get(), lines));
            } else {
                skipped.add(element);
            }
        }

        edits.sort(Comparator.comparingInt(Edit::startLine));
        String patched = lines.apply(edits);
        verifySameCode(source, patched);
        int gaps = (int) edits.stream()
                .flatMap(edit -> edit.newLines().stream())
                .filter(line -> line.contains(ParamDescriptionInferrer.GUESS_MARKER))
                .count();
        return new PatchResult(source, patched, edits, skipped, facts, summaries, gaps);
    }

    /**
     * Narrows a replacement to the lines that actually change, so that a completed
     * comment shows in a diff as added lines rather than a rewritten block.
     *
     * @param edit  the edit
     * @param lines the original lines
     * @return an equivalent edit without unchanged leading and trailing lines
     */
    private Edit minimize(Edit edit, SourceLines lines) {
        List<String> added = new ArrayList<>(edit.newLines());
        int start = edit.startLine();
        int end = edit.endLine();
        while (start <= end && !added.isEmpty() && added.get(0).equals(lines.text(start))) {
            added.remove(0);
            start++;
        }
        while (start <= end && !added.isEmpty() && added.get(added.size() - 1).equals(lines.text(end))) {
            added.remove(added.size() - 1);
            end--;
        }
        return new Edit(start, end, added, edit.element(), edit.completion());
    }

    /**
     * Counts generated tag lines whose text was read from the code.
     *
     * @param lines generated comment lines
     * @return the number of tags quoting code
     */
    private int countFacts(List<String> lines) {
        return (int) lines.stream().filter(l -> l.startsWith("@") && l.contains("{@code")).count();
    }

    /**
     * Builds the edit that writes a new comment for an undocumented declaration.
     *
     * @param lines   the source lines
     * @param element the declaration
     * @return the edit, or empty when the declaration does not start its own line
     */
    private Optional<Edit> writeNew(SourceLines lines, Documentable element) {
        List<String> body = generator.bodyLines(element);
        Optional<SourceSpan> blank = element.getJavadocSpan();
        if (blank.isPresent()) {
            // An empty /** */ comment: replace it.
            SourceSpan span = blank.get();
            Optional<String> indent = lines.prefixIfBlank(span.beginLine(), span.beginColumn());
            if (indent.isEmpty() || !lines.restIsBlank(span.endLine(), span.endColumn())) {
                return Optional.empty();
            }
            return Optional.of(new Edit(span.beginLine(), span.endLine(), comment(indent.get(), body), element, false));
        }
        Optional<SourceSpan> declaration = element.getDeclarationSpan();
        if (declaration.isEmpty()) {
            return Optional.empty();
        }
        SourceSpan span = declaration.get();
        Optional<String> indent = lines.prefixIfBlank(span.beginLine(), span.beginColumn());
        if (indent.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Edit(span.beginLine(), span.beginLine() - 1, comment(indent.get(), body), element, false));
    }

    /**
     * Formats inner lines as a complete comment at the given indentation.
     *
     * @param indent the indentation of the declaration
     * @param body   the inner lines
     * @return the comment lines
     */
    private List<String> comment(String indent, List<String> body) {
        List<String> out = new ArrayList<>();
        out.add(indent + "/**");
        for (String line : body) {
            out.add(line.isEmpty() ? indent + " *" : indent + " * " + line);
        }
        out.add(indent + " */");
        return out;
    }

    /**
     * Builds the edit that adds a missing summary and missing tags to existing Javadoc,
     * keeping all its text.
     *
     * @param lines        the source lines
     * @param element      the declaration
     * @param missing      the tag lines to add, in order
     * @param needsSummary whether the comment has no summary sentence yet
     * @return the edit, or empty when the comment shares a line with other code, or when
     *         a summary is needed but text follows the opening delimiter on its line
     */
    private Optional<Edit> complete(SourceLines lines, Documentable element, List<String> missing,
                                    boolean needsSummary) {
        Optional<SourceSpan> maybeSpan = element.getJavadocSpan();
        if (maybeSpan.isEmpty()) {
            return Optional.empty();
        }
        SourceSpan span = maybeSpan.get();
        Optional<String> maybeIndent = lines.prefixIfBlank(span.beginLine(), span.beginColumn());
        if (maybeIndent.isEmpty() || !lines.restIsBlank(span.endLine(), span.endColumn())) {
            return Optional.empty();
        }
        String indent = maybeIndent.get();

        List<String> comment = new ArrayList<>();
        for (int line = span.beginLine(); line <= span.endLine(); line++) {
            comment.add(lines.text(line));
        }
        String last = comment.get(comment.size() - 1);
        int lastEnd = span.endColumn();
        comment.set(comment.size() - 1, last.substring(0, Math.min(lastEnd, last.length())));

        List<String> result;
        if (comment.size() == 1) {
            String single = comment.get(0).strip();
            String inner = single.substring(3, single.length() - 2).strip();
            List<String> body = new ArrayList<>();
            if (!inner.isEmpty()) {
                body.add(inner);
            }
            result = comment(indent, body);
        } else {
            result = new ArrayList<>(comment);
            String closing = result.get(result.size() - 1);
            int close = closing.lastIndexOf("*/");
            String beforeClose = closing.substring(0, close);
            if (!DECORATION.matcher(beforeClose).replaceFirst("").isBlank()) {
                result.set(result.size() - 1, beforeClose.stripTrailing());
                result.add(indent + " */");
            }
        }

        String starPrefix = indent + " *";
        for (int i = 1; i < result.size() - 1; i++) {
            Matcher matcher = STAR_PREFIX.matcher(result.get(i));
            if (matcher.find()) {
                starPrefix = matcher.group(1);
                break;
            }
        }

        if (needsSummary) {
            if (!result.get(0).strip().equals("/**")) {
                if (missing.isEmpty()) {
                    return Optional.empty();
                }
            } else {
                result.add(1, starPrefix + " " + generator.summaryFor(element));
                String next = DECORATION.matcher(result.get(2)).replaceFirst("").strip();
                if (!next.isEmpty() && !next.equals("*/")) {
                    result.add(2, starPrefix);
                }
            }
        }

        boolean hadTags = result.stream().anyMatch(l -> tagName(l).isPresent());
        for (String tag : missing) {
            int rank = rank(tag.substring(1, tag.indexOf(' ') > 0 ? tag.indexOf(' ') : tag.length()));
            int at = result.size() - 1;
            for (int i = 1; i < result.size() - 1; i++) {
                Optional<String> name = tagName(result.get(i));
                if (name.isPresent() && rank(name.get()) > rank) {
                    at = i;
                    break;
                }
            }
            if (!hadTags) {
                String previous = DECORATION.matcher(result.get(at - 1)).replaceFirst("").strip();
                if (!previous.isEmpty() && !previous.equals("/**")) {
                    result.add(at, starPrefix);
                    at++;
                }
                hadTags = true;
            }
            result.add(at, starPrefix + " " + tag);
        }
        return Optional.of(new Edit(span.beginLine(), span.endLine(), result, element, true));
    }

    /**
     * Returns the block tag a Javadoc line starts with.
     *
     * @param line the source line
     * @return the tag name without {@code @}, or empty if the line does not start a tag
     */
    private static Optional<String> tagName(String line) {
        String text = DECORATION.matcher(line).replaceFirst("").strip();
        if (!text.startsWith("@") || text.length() < 2) {
            return Optional.empty();
        }
        int end = 1;
        while (end < text.length() && Character.isLetter(text.charAt(end))) {
            end++;
        }
        return Optional.of(text.substring(1, end));
    }

    /**
     * Orders block tags the way the Javadoc style guide does.
     *
     * @param tag the tag name without {@code @}
     * @return 1 for {@code param}, 2 for {@code return}, 3 for {@code throws} and
     *         {@code exception}, 4 for anything else
     */
    private static int rank(String tag) {
        return switch (tag) {
            case "param" -> 1;
            case "return" -> 2;
            case "throws", "exception" -> 3;
            default -> 4;
        };
    }

    /**
     * Refuses a patch that changes code: both sources are parsed without comments and
     * their trees compared.
     *
     * @param original the original source
     * @param patched  the patched source
     * @throws IllegalStateException if the code differs or the patched source does not parse
     */
    public static void verifySameCode(String original, String patched) {
        if (original.equals(patched)) {
            return;
        }
        Optional<CompilationUnit> before = JavaSourceParser.parse(original, false);
        Optional<CompilationUnit> after = JavaSourceParser.parse(patched, false);
        if (before.isEmpty() || after.isEmpty() || !before.get().equals(after.get())) {
            throw new IllegalStateException(
                    "Refusing to write: the code after adding Javadoc would not match the original code");
        }
    }

    /**
     * Renders edits as a unified diff against the original source.
     *
     * @param original the original source
     * @param edits    the edits, in line order
     * @param label    the file name for the header
     * @return the diff, or an empty string when there are no edits
     */
    static String unifiedDiff(String original, List<Edit> edits, String label) {
        if (edits.isEmpty()) {
            return "";
        }
        SourceLines lines = SourceLines.of(original);
        int total = lines.size();
        StringBuilder out = new StringBuilder();
        out.append("--- a/").append(label).append('\n');
        out.append("+++ b/").append(label).append('\n');

        int delta = 0;
        int i = 0;
        while (i < edits.size()) {
            int j = i;
            int groupEnd = Math.max(edits.get(i).endLine(), edits.get(i).startLine() - 1);
            while (j + 1 < edits.size() && edits.get(j + 1).startLine() - CONTEXT <= groupEnd + CONTEXT + 1) {
                j++;
                groupEnd = Math.max(groupEnd, Math.max(edits.get(j).endLine(), edits.get(j).startLine() - 1));
            }
            int from = Math.max(1, edits.get(i).startLine() - CONTEXT);
            int to = Math.min(total, groupEnd + CONTEXT);

            StringBuilder hunk = new StringBuilder();
            int oldCount = 0;
            int newCount = 0;
            int line = from;
            int k = i;
            while (line <= to || (k <= j && edits.get(k).startLine() == line)) {
                if (k <= j && edits.get(k).startLine() == line) {
                    Edit edit = edits.get(k);
                    for (int l = edit.startLine(); l <= edit.endLine(); l++) {
                        hunk.append('-').append(lines.text(l)).append('\n');
                        oldCount++;
                    }
                    for (String added : edit.newLines()) {
                        hunk.append('+').append(added).append('\n');
                        newCount++;
                    }
                    if (edit.endLine() >= edit.startLine()) {
                        line = edit.endLine() + 1;
                    }
                    k++;
                    continue;
                }
                if (line > total) {
                    break;
                }
                hunk.append(' ').append(lines.text(line)).append('\n');
                oldCount++;
                newCount++;
                line++;
            }
            out.append(String.format("@@ -%d,%d +%d,%d @@%n", from, oldCount, from + delta, newCount));
            out.append(hunk);
            delta += newCount - oldCount;
            i = j + 1;
        }
        return out.toString();
    }

    /**
     * Source text held as lines with their original line endings, so that edits change
     * nothing outside the lines they replace.
     */
    private static final class SourceLines {

        private final List<String> texts;
        private final List<String> endings;
        private final String eol;

        /**
         * Creates the line list.
         *
         * @param texts   the line contents
         * @param endings the line endings, one per line (empty for a last line without one)
         * @param eol     the line ending to use for new lines
         */
        private SourceLines(List<String> texts, List<String> endings, String eol) {
            this.texts = texts;
            this.endings = endings;
            this.eol = eol;
        }

        /**
         * Splits source into lines, keeping each line's ending.
         *
         * @param source the source text
         * @return the lines
         */
        static SourceLines of(String source) {
            List<String> texts = new ArrayList<>();
            List<String> endings = new ArrayList<>();
            int start = 0;
            int crlf = 0;
            int lf = 0;
            for (int i = 0; i < source.length(); i++) {
                char c = source.charAt(i);
                if (c == '\n') {
                    boolean cr = i > start && source.charAt(i - 1) == '\r';
                    texts.add(source.substring(start, cr ? i - 1 : i));
                    endings.add(cr ? "\r\n" : "\n");
                    if (cr) {
                        crlf++;
                    } else {
                        lf++;
                    }
                    start = i + 1;
                }
            }
            if (start < source.length()) {
                texts.add(source.substring(start));
                endings.add("");
            }
            return new SourceLines(texts, endings, crlf > lf ? "\r\n" : "\n");
        }

        /**
         * Returns the number of lines.
         *
         * @return the line count
         */
        int size() {
            return texts.size();
        }

        /**
         * Returns a line's text.
         *
         * @param line the 1-based line
         * @return the text without its ending
         */
        String text(int line) {
            return texts.get(line - 1);
        }

        /**
         * Returns the text before a column if it is only whitespace.
         *
         * @param line   the 1-based line
         * @param column the 1-based column
         * @return the indentation, or empty when code precedes the column
         */
        Optional<String> prefixIfBlank(int line, int column) {
            if (line < 1 || line > texts.size()) {
                return Optional.empty();
            }
            String text = texts.get(line - 1);
            if (column - 1 > text.length()) {
                return Optional.empty();
            }
            String prefix = text.substring(0, column - 1);
            return prefix.isBlank() ? Optional.of(prefix) : Optional.empty();
        }

        /**
         * Checks that nothing but whitespace follows a column.
         *
         * @param line   the 1-based line
         * @param column the 1-based column of the last character that belongs to the span
         * @return {@code true} if the rest of the line is blank
         */
        boolean restIsBlank(int line, int column) {
            String text = texts.get(line - 1);
            return column >= text.length() || text.substring(column).isBlank();
        }

        /**
         * Applies edits and joins the lines back into source text.
         *
         * @param edits the edits, in line order and not overlapping
         * @return the edited source
         */
        String apply(List<Edit> edits) {
            List<String> outTexts = new ArrayList<>(texts);
            List<String> outEndings = new ArrayList<>(endings);
            for (int i = edits.size() - 1; i >= 0; i--) {
                Edit edit = edits.get(i);
                int from = edit.startLine() - 1;
                int removed = edit.endLine() - edit.startLine() + 1;
                String lastEnding = removed > 0 ? outEndings.get(from + removed - 1) : eol;
                for (int r = 0; r < removed; r++) {
                    outTexts.remove(from);
                    outEndings.remove(from);
                }
                List<String> added = edit.newLines();
                for (int a = 0; a < added.size(); a++) {
                    outTexts.add(from + a, added.get(a));
                    outEndings.add(from + a, a == added.size() - 1 ? lastEnding : eol);
                }
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < outTexts.size(); i++) {
                sb.append(outTexts.get(i)).append(outEndings.get(i));
            }
            return sb.toString();
        }
    }
}
