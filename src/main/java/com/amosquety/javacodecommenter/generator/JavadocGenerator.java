package com.amosquety.javacodecommenter.generator;

import com.amosquety.javacodecommenter.model.Documentable;
import com.amosquety.javacodecommenter.model.MethodInfo;
import com.amosquety.javacodecommenter.model.ThrowFact;
import com.amosquety.javacodecommenter.model.TypeInfo;
import com.amosquety.javacodecommenter.validator.JavadocValidator;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.comments.JavadocComment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Generates Javadoc comment strings from parsed method information.
 *
 * <p>Method summaries are derived by parsing the camelCase verb-noun structure of
 * the method name; {@code @param}, {@code @return} and {@code @throws} descriptions
 * are delegated to {@link ParamDescriptionInferrer} so this class stays focused on
 * assembling the comment.
 */
public class JavadocGenerator {

    /**
     * Leading verbs mapped to their natural-language summary openings.
     */
    private static final Map<String, String> VERB_PHRASES = Map.ofEntries(
            Map.entry("get", "Returns"),
            Map.entry("set", "Sets"),
            Map.entry("calculate", "Calculates"),
            Map.entry("is", "Checks whether"),
            Map.entry("has", "Checks whether"),
            Map.entry("find", "Finds"),
            Map.entry("validate", "Validates"),
            Map.entry("build", "Creates"),
            Map.entry("create", "Creates"),
            Map.entry("delete", "Removes"),
            Map.entry("parse", "Parses"),
            Map.entry("convert", "Converts"),
            Map.entry("update", "Updates"),
            Map.entry("check", "Checks"),
            Map.entry("load", "Loads"),
            Map.entry("save", "Saves"),
            Map.entry("process", "Processes"));

    /**
     * Verbs whose summaries weave parameters in directly and so should not have a
     * trailing "for the given ..." clause appended.
     */
    private static final Set<String> NO_PARAM_CLAUSE = Set.of("get", "set", "is", "has");

    /**
     * Adjectives recognised when phrasing {@code is}/{@code has} conditions as
     * "the subject is adjective".
     */
    private static final Set<String> STATE_WORDS = Set.of(
            "valid", "empty", "enabled", "active", "present", "null", "available",
            "ready", "set", "expired", "complete", "done", "visible", "blank",
            "closed", "open");

    /**
     * Infers parameter, return and throws descriptions for generated comments.
     */
    private final ParamDescriptionInferrer inferrer = new ParamDescriptionInferrer();

    /**
     * Generates a Javadoc string for a given method or constructor.
     *
     * <p>Facts the code states are used first: a plain comment directly above the
     * declaration becomes the summary, a guarded {@code throw} becomes
     * {@code @throws X if {@code condition}}, and a boolean method that returns one
     * expression documents that expression. Everything else is inferred from names
     * and types.
     *
     * @param method the method to document
     * @return formatted Javadoc string
     */
    public String generate(MethodInfo method) {
        return wrap(bodyLines(method));
    }

    /**
     * Generates a Javadoc string for a type; records get a {@code @param} tag for each
     * component.
     *
     * @param type the type to document
     * @return formatted Javadoc string
     */
    public String generate(TypeInfo type) {
        return wrap(bodyLines(type));
    }

    /**
     * Generates a Javadoc string for any documentable declaration.
     *
     * @param element the declaration to document
     * @return formatted Javadoc string
     * @throws IllegalArgumentException if the declaration is neither a method nor a type
     */
    public String generate(Documentable element) {
        if (element instanceof MethodInfo method) {
            return generate(method);
        }
        if (element instanceof TypeInfo type) {
            return generate(type);
        }
        throw new IllegalArgumentException("Unsupported declaration: " + element.getClass().getName());
    }

    /**
     * Builds the lines inside a generated comment: the summary, a blank line, then tags.
     *
     * @param element the declaration to document
     * @return the comment's inner lines, without leading asterisks
     */
    public List<String> bodyLines(Documentable element) {
        List<String> lines = new ArrayList<>();
        lines.add(summaryFor(element));
        List<String> tags = tagLines(element);
        if (!tags.isEmpty()) {
            lines.add("");
            lines.addAll(tags);
        }
        return lines;
    }

    /**
     * Lists the tags a declaration's Javadoc is missing, in the order they belong:
     * {@code @param}, {@code @return}, then {@code @throws}.
     *
     * @param element the declaration
     * @return the missing tag lines, empty when nothing is missing or the comment
     *         inherits its documentation with {@code {@inheritDoc}}
     */
    public List<String> missingTagLines(Documentable element) {
        String javadoc = element.getExistingJavadoc().orElse("");
        if (javadoc.contains("{@inheritDoc}")) {
            return List.of();
        }
        List<String> missing = new ArrayList<>();
        for (String line : tagLines(element)) {
            String[] parts = line.split("\\s+", 3);
            String tag = parts[0];
            boolean present = switch (tag) {
                case "@param" -> JavadocValidator.hasTag(javadoc, "@param", parts[1]);
                case "@return" -> javadoc.contains("@return");
                case "@throws" -> JavadocValidator.documentsException(javadoc, parts[1]);
                default -> true;
            };
            if (!present) {
                missing.add(line);
            }
        }
        return missing;
    }

    /**
     * Checks whether existing Javadoc lacks a summary sentence and so needs one written.
     *
     * @param element the declaration
     * @return {@code true} if the Javadoc has tags or nothing but no description, and does
     *         not inherit its documentation
     */
    public boolean needsSummary(Documentable element) {
        String javadoc = element.getExistingJavadoc().orElse("");
        if (!element.hasExistingJavadoc() || javadoc.contains("{@inheritDoc}")) {
            return false;
        }
        return StaticJavaParser.parseJavadoc(javadoc).getDescription().toText().isBlank();
    }

    /**
     * Builds every tag line for a declaration.
     *
     * @param element the declaration
     * @return the tag lines, without leading asterisks
     */
    private List<String> tagLines(Documentable element) {
        List<String> tags = new ArrayList<>();
        if (element instanceof TypeInfo type) {
            for (int i = 0; i < type.getComponentNames().size(); i++) {
                String name = type.getComponentNames().get(i);
                tags.add("@param " + name + " " + inferrer.describeParam(name, type.getComponentTypes().get(i)));
            }
            return tags;
        }

        MethodInfo method = (MethodInfo) element;
        List<String> names = method.getParamNames();
        List<String> types = method.getParamTypes();
        for (int i = 0; i < names.size(); i++) {
            tags.add("@param " + names.get(i) + " " + inferrer.describeParam(names.get(i), types.get(i)));
        }

        if (method.getKind() == MethodInfo.Kind.METHOD && !method.getReturnType().equals("void")) {
            String description = method.getBooleanReturnExpression()
                    .map(expr -> "{@code true} if {@code " + expr + "}, otherwise {@code false}")
                    .orElseGet(() -> inferrer.describeReturn(method.getName(), method.getReturnType()));
            tags.add("@return " + description);
        }

        Map<String, ThrowFact> facts = new LinkedHashMap<>();
        for (ThrowFact fact : method.getBodyThrows()) {
            facts.put(fact.exceptionType(), fact);
        }
        Set<String> written = new HashSet<>();
        for (String ex : method.getThrownExceptions()) {
            String simple = JavadocValidator.simpleName(ex);
            written.add(simple);
            tags.add("@throws " + ex + " " + throwsDescription(ex, facts.get(simple), method));
        }
        for (ThrowFact fact : facts.values()) {
            if (written.add(fact.exceptionType())) {
                tags.add("@throws " + fact.exceptionType() + " " + throwsDescription(fact.exceptionType(), fact, method));
            }
        }
        return tags;
    }

    /**
     * Describes when an exception is thrown: the guarding condition when the code states
     * one, otherwise an inferred description.
     *
     * @param exception the exception type
     * @param fact      the matching throw read from the body, or {@code null}
     * @param method    the method
     * @return the description
     */
    private String throwsDescription(String exception, ThrowFact fact, MethodInfo method) {
        if (fact != null && fact.getCondition().isPresent()) {
            return "if " + fact.getCondition().get();
        }
        return inferrer.describeThrows(exception, method.getName());
    }

    /**
     * Chooses the summary sentence for a declaration.
     *
     * @param element the declaration
     * @return the summary sentence
     */
    public String summaryFor(Documentable element) {
        Optional<String> fromComment = element.getCommentSummary();
        if (fromComment.isPresent()) {
            return fromComment.get();
        }
        if (element instanceof TypeInfo type) {
            return capitalize(ParamDescriptionInferrer.humanize(type.getName())) + ".";
        }
        MethodInfo method = (MethodInfo) element;
        if (method.getKind() == MethodInfo.Kind.CONSTRUCTOR) {
            return "Creates a new {@code " + method.getName() + "}.";
        }
        return buildSummary(method);
    }

    /**
     * Wraps inner lines into a complete comment.
     *
     * @param lines the inner lines
     * @return the comment, starting with the opening delimiter and ending with the closing one
     */
    private String wrap(List<String> lines) {
        StringBuilder sb = new StringBuilder("/**\n");
        for (String line : lines) {
            sb.append(line.isEmpty() ? " *" : " * " + line).append("\n");
        }
        sb.append(" */");
        return sb.toString();
    }

    /**
     * Inserts generated Javadoc comments into undocumented methods in a compilation unit.
     *
     * <p>The result is the parser's pretty-printed form of the whole file, so the
     * original formatting is not kept. Use {@link SourcePatcher}, which edits only the
     * comment lines and leaves every other character as it was.
     *
     * @param compilationUnit parsed compilation unit
     * @param methods parsed method metadata
     * @return updated source code
     * @deprecated use {@link SourcePatcher#patch} instead
     */
    @Deprecated(since = "1.1.0")
    public String insertMissingJavadocs(CompilationUnit compilationUnit, List<MethodInfo> methods) {
        Map<String, MethodInfo> methodsByKey = new HashMap<>();
        for (MethodInfo method : methods) {
            methodsByKey.put(methodKey(method.getName(), method.getParamNames().size(), method.getLineNumber()), method);
        }

        for (MethodDeclaration declaration : compilationUnit.findAll(MethodDeclaration.class)) {
            int lineNumber = declaration.getBegin().map(pos -> pos.line).orElse(0);
            String key = methodKey(declaration.getNameAsString(), declaration.getParameters().size(), lineNumber);
            MethodInfo method = methodsByKey.get(key);

            if (method == null || method.hasExistingJavadoc()) {
                continue;
            }

            String generated = generate(method)
                    .replace("/**", "")
                    .replace("*/", "")
                    .lines()
                    .map(line -> line.replaceFirst("^ \\* ?", ""))
                    .reduce((left, right) -> left + System.lineSeparator() + right)
                    .orElse("");

            declaration.setJavadocComment(new JavadocComment(generated.strip()));
        }

        return compilationUnit.toString();
    }

    /**
     * Builds the matching key used to pair a parsed {@link MethodInfo} with its
     * {@link MethodDeclaration} by name, parameter count and declaration line.
     *
     * @param name       the method name
     * @param paramCount the number of declared parameters
     * @param lineNumber the 1-based line where the method begins
     * @return a stable key combining the three identifying attributes
     */
    private String methodKey(String name, int paramCount, int lineNumber) {
        return name + "#" + paramCount + "#" + lineNumber;
    }

    /**
     * Builds a readable summary sentence by parsing the method name's verb-noun
     * structure and, where natural, referencing its parameters.
     *
     * @param method the method to summarise
     * @return a human-readable summary sentence ending with a period
     */
    private String buildSummary(MethodInfo method) {
        String[] words = splitWords(method.getName());
        if (words.length == 0) {
            return capitalize(ParamDescriptionInferrer.humanize(method.getName())) + ".";
        }

        String verb = words[0].toLowerCase();
        String phrase = VERB_PHRASES.get(verb);
        String[] rest = Arrays.copyOfRange(words, 1, words.length);

        if (phrase == null) {
            return capitalize(ParamDescriptionInferrer.humanize(method.getName())) + ".";
        }

        if (verb.equals("is") || verb.equals("has")) {
            return phrase + " " + condition(verb, rest) + ".";
        }

        String byClause = byCriteriaClause(phrase, rest);
        if (byClause != null) {
            return byClause;
        }

        StringBuilder summary = new StringBuilder(phrase);
        String noun = humanizeRange(rest, 0, rest.length);
        if (!noun.isEmpty()) {
            summary.append(" the ").append(noun);
        }
        if (!NO_PARAM_CLAUSE.contains(verb) && !method.getParamNames().isEmpty()) {
            summary.append(" for the given ").append(joinParams(method.getParamNames()));
        }
        summary.append(".");
        return summary.toString();
    }

    /**
     * Phrases an {@code is}/{@code has} condition, preferring "the subject is
     * adjective" when the name ends in a recognised state word.
     *
     * <p>Other names read as "this is ..." or "this has ...", so {@code isOverdue}
     * becomes "Checks whether this is overdue."
     *
     * @param verb the leading verb, {@code is} or {@code has}
     * @param rest the method-name words following the verb
     * @return the condition clause, without the leading "Checks whether"
     */
    private String condition(String verb, String[] rest) {
        if (rest.length == 0) {
            return "this is set";
        }
        String last = rest[rest.length - 1].toLowerCase();
        if (STATE_WORDS.contains(last)) {
            if (rest.length == 1) {
                return "this is " + last;
            }
            return "the " + humanizeRange(rest, 0, rest.length - 1) + " is " + last;
        }
        return "this " + verb + " " + humanizeRange(rest, 0, rest.length);
    }

    /**
     * Builds a "... with the specified ..." clause for {@code findXByY} style
     * names, or {@code null} if the words contain no {@code By} separator.
     *
     * @param phrase the resolved verb phrase, e.g. "Returns"
     * @param rest   the method-name words following the verb
     * @return the full summary sentence, or {@code null} if not a {@code By} name
     */
    private String byCriteriaClause(String phrase, String[] rest) {
        int byIndex = -1;
        for (int i = 0; i < rest.length; i++) {
            if (rest[i].equalsIgnoreCase("By")) {
                byIndex = i;
                break;
            }
        }
        if (byIndex <= 0 || byIndex >= rest.length - 1) {
            return null;
        }

        String subject = humanizeRange(rest, 0, byIndex);
        String criteria;
        if (rest.length - (byIndex + 1) == 1 && rest[byIndex + 1].equalsIgnoreCase("Id")) {
            criteria = "the specified ID";
        } else {
            criteria = "the specified " + humanizeRange(rest, byIndex + 1, rest.length);
        }
        return phrase + " the " + subject + " with " + criteria + ".";
    }

    /**
     * Joins parameter names into a readable list such as "price and rate" or
     * "a, b and c".
     *
     * @param params the parameter names
     * @return the joined, humanized list
     */
    private String joinParams(List<String> params) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < params.size(); i++) {
            String name = ParamDescriptionInferrer.humanize(params.get(i));
            if (i == 0) {
                result.append(name);
            } else if (i == params.size() - 1) {
                result.append(" and ").append(name);
            } else {
                result.append(", ").append(name);
            }
        }
        return result.toString();
    }

    /**
     * Splits a camelCase name into its words, discarding empty segments.
     *
     * @param name the camelCase name
     * @return the individual words, preserving their original capitalization
     */
    private String[] splitWords(String name) {
        return Arrays.stream(name.split("(?=[A-Z])"))
                .filter(word -> !word.isEmpty())
                .toArray(String[]::new);
    }

    /**
     * Humanizes a range of camelCase words into space-separated lowercase text.
     *
     * @param words the word array
     * @param from  the inclusive start index
     * @param to    the exclusive end index
     * @return the humanized text for the range
     */
    private String humanizeRange(String[] words, int from, int to) {
        StringBuilder result = new StringBuilder();
        for (int i = from; i < to; i++) {
            if (result.length() > 0) {
                result.append(' ');
            }
            result.append(words[i].toLowerCase());
        }
        return result.toString();
    }

    /**
     * Capitalizes a word.
     *
     * @param word input word
     * @return capitalized word
     */
    private String capitalize(String word) {
        if (word == null || word.isEmpty()) {
            return word;
        }
        return Character.toUpperCase(word.charAt(0)) + word.substring(1);
    }
}
