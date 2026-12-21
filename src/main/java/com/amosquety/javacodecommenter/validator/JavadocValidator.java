package com.amosquety.javacodecommenter.validator;

import com.amosquety.javacodecommenter.model.Documentable;
import com.amosquety.javacodecommenter.model.MethodInfo;
import com.amosquety.javacodecommenter.model.ThrowFact;
import com.amosquety.javacodecommenter.model.TypeInfo;
import com.amosquety.javacodecommenter.model.ValidationIssue;
import com.amosquety.javacodecommenter.model.ValidationIssue.Severity;
import com.amosquety.javacodecommenter.model.ValidationReport;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.javadoc.Javadoc;
import com.github.javaparser.javadoc.JavadocBlockTag;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validates existing Javadoc comments against the declarations they document.
 *
 * <p>Checks are grouped into the same categories as PyCodeCommenter's validator:
 * <ul>
 *   <li>{@code missing}: a method, constructor or type has no Javadoc (error)</li>
 *   <li>{@code signature}: undocumented parameters (error), {@code @param} tags for
 *       parameters that do not exist (warning), parameters out of order (info)</li>
 *   <li>{@code returns}: no {@code @return} on a non-void method (error), {@code @return}
 *       on a void method (info)</li>
 *   <li>{@code exceptions}: declared or thrown exceptions without {@code @throws} (warning)</li>
 *   <li>{@code format}: no summary sentence (error), non-standard block tags (info)</li>
 *   <li>{@code quality}: very short summaries (info), identical parameter descriptions (warning)</li>
 *   <li>{@code placeholder}: {@code TODO}, {@code FIXME} and similar placeholder text (warning)</li>
 * </ul>
 *
 * <p>An {@code @Override} method without its own Javadoc inherits the documentation of
 * the method it overrides and is not reported. A comment holding {@code {@inheritDoc}}
 * is only checked for format and placeholders.
 */
public class JavadocValidator {

    /** Placeholder findings use this check category so they can be counted separately. */
    public static final String PLACEHOLDER_CHECK = "placeholder";

    /** Summaries shorter than this many characters get an info hint. */
    private static final int MIN_SUMMARY_LENGTH = 10;

    /** Block tags the standard doclet understands. */
    private static final Set<String> STANDARD_TAGS = Set.of(
            "param", "return", "throws", "exception", "see", "since", "deprecated", "author",
            "version", "serial", "serialData", "serialField", "apiNote", "implSpec", "implNote",
            "hidden", "spec", "uses", "provides");

    /**
     * Validates the methods in a file and returns a report.
     *
     * @param filePath path to the source file
     * @param methods  list of parsed methods
     * @return validation report containing all found issues
     */
    public ValidationReport validate(Path filePath, List<MethodInfo> methods) {
        return validate(filePath, methods, List.of());
    }

    /**
     * Validates the methods, constructors and types in a file and returns a report.
     *
     * @param filePath path to the source file
     * @param methods  parsed methods and constructors
     * @param types    parsed types
     * @return validation report containing all found issues, in line order
     */
    public ValidationReport validate(Path filePath, List<MethodInfo> methods, List<TypeInfo> types) {
        return validate(String.valueOf(filePath), methods, types);
    }

    /**
     * Validates the methods, constructors and types of a source identified by a label.
     *
     * @param label   the file path or other name to show in the report
     * @param methods parsed methods and constructors
     * @param types   parsed types
     * @return validation report containing all found issues, in line order
     */
    public ValidationReport validate(String label, List<MethodInfo> methods, List<TypeInfo> types) {
        List<ValidationIssue> allIssues = new ArrayList<>();
        for (TypeInfo type : types) {
            allIssues.addAll(validateType(type));
        }
        for (MethodInfo method : methods) {
            allIssues.addAll(validateMethod(method));
        }
        allIssues.sort(Comparator.comparingInt(ValidationIssue::lineNumber));
        return new ValidationReport(label, allIssues, methods.size(), types.size());
    }

    /**
     * Validates a single type's Javadoc.
     *
     * @param type the type to validate
     * @return list of issues found
     */
    private List<ValidationIssue> validateType(TypeInfo type) {
        List<ValidationIssue> issues = new ArrayList<>();
        if (!type.hasExistingJavadoc()) {
            issues.add(issue(type, Severity.ERROR, "missing", "Missing Javadoc comment"));
            return issues;
        }
        String javadoc = type.getExistingJavadoc().orElse("");
        Javadoc parsed = StaticJavaParser.parseJavadoc(javadoc);
        checkFormatAndPlaceholders(type, javadoc, parsed, issues);
        if (!inheritsDoc(javadoc)) {
            checkParams(type, javadoc, parsed, type.getComponentNames(), issues);
        }
        return issues;
    }

    /**
     * Validates a single method's or constructor's Javadoc.
     *
     * @param method the method to validate
     * @return list of issues found
     */
    private List<ValidationIssue> validateMethod(MethodInfo method) {
        List<ValidationIssue> issues = new ArrayList<>();

        if (method.inheritsDocumentation()) {
            return issues;
        }
        if (!method.hasExistingJavadoc()) {
            issues.add(issue(method, Severity.ERROR, "missing", "Missing Javadoc comment"));
            return issues; // no point checking further
        }

        String javadoc = method.getExistingJavadoc().orElse("");
        Javadoc parsed = StaticJavaParser.parseJavadoc(javadoc);
        checkFormatAndPlaceholders(method, javadoc, parsed, issues);
        if (inheritsDoc(javadoc)) {
            return issues;
        }

        checkParams(method, javadoc, parsed, method.getParamNames(), issues);

        boolean constructor = method.getKind() == MethodInfo.Kind.CONSTRUCTOR;
        boolean isVoid = constructor || method.getReturnType().equals("void");
        if (!isVoid && !javadoc.contains("@return")) {
            issues.add(issue(method, Severity.ERROR, "returns",
                    "Missing @return tag (method returns " + method.getReturnType() + ")"));
        }
        if (isVoid && !constructor && hasBlockTag(parsed, "return")) {
            issues.add(issue(method, Severity.INFO, "returns",
                    "@return is documented but the method returns void"));
        }

        Set<String> declared = new HashSet<>();
        for (String ex : method.getThrownExceptions()) {
            declared.add(simpleName(ex));
            if (!documentsException(javadoc, ex)) {
                issues.add(issue(method, Severity.WARNING, "exceptions", "Missing @throws tag for: " + ex));
            }
        }
        for (ThrowFact fact : method.getBodyThrows()) {
            if (!declared.contains(fact.exceptionType()) && !documentsException(javadoc, fact.exceptionType())) {
                issues.add(issue(method, Severity.WARNING, "exceptions",
                        "Throws " + fact.exceptionType() + " in its body but has no @throws tag for it"));
            }
        }
        return issues;
    }

    /**
     * Runs the format, quality and placeholder checks shared by every kind of declaration.
     *
     * @param element the declaration
     * @param javadoc the raw Javadoc content
     * @param parsed  the parsed Javadoc
     * @param issues  receives any issues found
     */
    private void checkFormatAndPlaceholders(Documentable element, String javadoc, Javadoc parsed,
                                            List<ValidationIssue> issues) {
        if (!inheritsDoc(javadoc)) {
            String summary = summaryOf(parsed);
            if (summary.isEmpty()) {
                issues.add(issue(element, Severity.ERROR, "format", "Missing summary sentence"));
            } else if (summary.length() < MIN_SUMMARY_LENGTH) {
                issues.add(issue(element, Severity.INFO, "quality",
                        "Summary is very short (" + summary.length() + " characters)"));
            }
        }

        for (JavadocBlockTag tag : parsed.getBlockTags()) {
            if (!STANDARD_TAGS.contains(tag.getTagName())) {
                issues.add(issue(element, Severity.INFO, "format", "Non-standard tag @" + tag.getTagName()));
            }
        }

        for (String placeholder : Placeholders.find(javadoc)) {
            issues.add(issue(element, Severity.WARNING, PLACEHOLDER_CHECK,
                    "Placeholder text '" + placeholder + "' found in Javadoc"));
        }
    }

    /**
     * Checks {@code @param} tags against the declared parameter or record component names:
     * every name documented, no tags for names that do not exist, the same order, and no
     * two parameters sharing one description.
     *
     * @param element the declaration
     * @param javadoc the raw Javadoc content
     * @param parsed  the parsed Javadoc
     * @param names   the declared names, in order
     * @param issues  receives any issues found
     */
    private void checkParams(Documentable element, String javadoc, Javadoc parsed, List<String> names,
                             List<ValidationIssue> issues) {
        for (String param : names) {
            if (!hasTag(javadoc, "@param", param)) {
                issues.add(issue(element, Severity.ERROR, "signature", "Missing @param tag for: " + param));
            }
        }

        List<String> documented = new ArrayList<>();
        Map<String, List<String>> byDescription = new LinkedHashMap<>();
        for (JavadocBlockTag tag : parsed.getBlockTags()) {
            if (tag.getType() != JavadocBlockTag.Type.PARAM || tag.getName().isEmpty()) {
                continue;
            }
            String name = tag.getName().get();
            if (name.startsWith("<")) {
                continue; // type parameter
            }
            documented.add(name);
            if (!names.contains(name)) {
                issues.add(issue(element, Severity.WARNING, "signature",
                        "@param documents '" + name + "', which is not a parameter"));
            }
            String description = tag.getContent().toText().strip().toLowerCase();
            if (!description.isEmpty()) {
                byDescription.computeIfAbsent(description, d -> new ArrayList<>()).add(name);
            }
        }

        List<String> documentedKnown = documented.stream().filter(names::contains).distinct().toList();
        List<String> declaredOrder = names.stream().filter(documentedKnown::contains).toList();
        if (documentedKnown.size() > 1 && !documentedKnown.equals(declaredOrder)) {
            issues.add(issue(element, Severity.INFO, "signature",
                    "@param tags are not in declaration order (expected " + String.join(", ", declaredOrder) + ")"));
        }

        byDescription.values().stream()
                .filter(group -> group.size() > 1)
                .forEach(group -> issues.add(issue(element, Severity.WARNING, "quality",
                        "Parameters " + String.join(", ", group) + " have the same description")));
    }

    /**
     * Returns the summary: the first sentence of the main description.
     *
     * @param parsed the parsed Javadoc
     * @return the summary, or an empty string if the description is empty
     */
    private String summaryOf(Javadoc parsed) {
        String text = parsed.getDescription().toText().strip().replaceAll("\\s+", " ");
        int end = text.indexOf(". ");
        return end >= 0 ? text.substring(0, end + 1) : text;
    }

    /**
     * Checks whether Javadoc copies its documentation from an overridden method.
     *
     * @param javadoc the Javadoc content
     * @return {@code true} if it contains {@code {@inheritDoc}}
     */
    private boolean inheritsDoc(String javadoc) {
        return javadoc.contains("{@inheritDoc}");
    }

    /**
     * Checks whether a block tag of the given name is present.
     *
     * @param parsed  the parsed Javadoc
     * @param tagName the tag name without {@code @}
     * @return {@code true} if present
     */
    private boolean hasBlockTag(Javadoc parsed, String tagName) {
        return parsed.getBlockTags().stream().anyMatch(t -> t.getTagName().equals(tagName));
    }

    /**
     * Checks whether Javadoc documents an exception by its simple or qualified name, with
     * {@code @throws} or {@code @exception}.
     *
     * @param javadoc the Javadoc content
     * @param type    the exception type as declared or thrown
     * @return {@code true} if documented
     */
    public static boolean documentsException(String javadoc, String type) {
        Pattern pattern = Pattern.compile(
                "@(throws|exception)\\s+([\\w.]*\\.)?" + Pattern.quote(simpleName(type)) + "(\\s|$)");
        return pattern.matcher(javadoc).find();
    }

    /**
     * Strips a package qualifier and type arguments from a type name.
     *
     * @param type the type name
     * @return the simple name
     */
    public static String simpleName(String type) {
        String raw = type.replaceAll("<.*>", "");
        int dot = raw.lastIndexOf('.');
        return dot >= 0 ? raw.substring(dot + 1) : raw;
    }

    /**
     * Creates an issue for a declaration.
     *
     * @param element  the declaration
     * @param severity the severity
     * @param check    the check category
     * @param message  the message
     * @return the issue
     */
    private ValidationIssue issue(Documentable element, Severity severity, String check, String message) {
        return new ValidationIssue(element.getName(), element.getLineNumber(), severity, message, check,
                element.kindLabel());
    }

    /**
     * Checks whether a Javadoc block documents a tag for the exact given name.
     *
     * <p>Matching is anchored on a word boundary so that, for example,
     * {@code @param id} is not satisfied by {@code @param identifier}: the name
     * must be followed by whitespace or the end of input.
     *
     * @param javadoc the Javadoc content to search
     * @param tag     the Javadoc tag, e.g. {@code @param} or {@code @throws}
     * @param name    the exact parameter or exception name that must follow the tag
     * @return {@code true} if the tag documents exactly {@code name}
     */
    public static boolean hasTag(String javadoc, String tag, String name) {
        Pattern pattern = Pattern.compile(Pattern.quote(tag) + "\\s+" + Pattern.quote(name) + "(\\s|$)");
        return pattern.matcher(javadoc).find();
    }
}
