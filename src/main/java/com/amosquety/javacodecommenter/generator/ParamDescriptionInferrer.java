package com.amosquety.javacodecommenter.generator;

import java.util.Map;
import java.util.Set;

/**
 * Describes {@code @param}, {@code @return} and {@code @throws} tags from what a
 * signature states, and marks what it cannot state.
 *
 * <p>As in PyCodeCommenter, nothing is guessed. A parameter description comes from a
 * known naming convention (an exact name such as {@code id}, or a suffix such as
 * {@code userId}), or else restates its type for simple types such as {@code int},
 * {@code boolean} or {@code List<Role>}. A return value, and an exception the code does
 * not show the reason for, cannot be described from the signature. Those parts, and any
 * parameter that matches nothing, get {@link #GUESS_MARKER} for a person to fill in with
 * {@code javacc review}. Validation reports the marker as a placeholder until it is
 * filled.
 */
public class ParamDescriptionInferrer {

    /**
     * Marks a part of a comment that only a person can describe.
     */
    public static final String GUESS_MARKER = "TODO(javacodecommenter): describe";

    /**
     * Marks an exception whose reason the code does not show.
     */
    public static final String THROWS_MARKER = GUESS_MARKER + " when this is thrown";

    /**
     * Numeric types whose description can only restate the type.
     */
    private static final Set<String> NUMERIC = Set.of(
            "int", "long", "short", "byte", "double", "float", "char",
            "Integer", "Long", "Short", "Byte", "Double", "Float", "Character",
            "BigDecimal", "BigInteger", "Number");

    /**
     * Exact parameter-name matches mapped to their descriptions.
     */
    private static final Map<String, String> EXACT_NAMES = Map.ofEntries(
            Map.entry("id", "the unique identifier"),
            Map.entry("name", "the name"),
            Map.entry("email", "the email address"),
            Map.entry("url", "the URL"),
            Map.entry("path", "the file path"),
            Map.entry("file", "the file to process"),
            Map.entry("dir", "the directory path"),
            Map.entry("directory", "the directory path"),
            Map.entry("config", "the configuration settings"),
            Map.entry("timeout", "the timeout duration in milliseconds"),
            Map.entry("limit", "the maximum number of results"),
            Map.entry("offset", "the starting offset for pagination"),
            Map.entry("page", "the page number"),
            Map.entry("size", "the number of items"),
            Map.entry("count", "the number of items"),
            Map.entry("query", "the search query"),
            Map.entry("key", "the lookup key"),
            Map.entry("value", "the value to set"),
            Map.entry("message", "the message content"),
            Map.entry("error", "the error that occurred"),
            Map.entry("input", "the input to process"),
            Map.entry("output", "the output destination"),
            Map.entry("source", "the source to read from"),
            Map.entry("target", "the target to write to"),
            Map.entry("index", "the zero-based index"),
            Map.entry("flag", "whether this is enabled"),
            Map.entry("enabled", "whether this is enabled"),
            Map.entry("active", "whether this is enabled"));

    /**
     * Exceptions whose meaning is fixed by the type itself, mapped to that meaning as
     * the JDK documents it. Any other exception's reason has to come from the code or
     * from a person.
     */
    private static final Map<String, String> EXCEPTIONS = Map.of(
            "IOException", "if an I/O error occurs",
            "UncheckedIOException", "if an I/O error occurs",
            "FileNotFoundException", "if the file does not exist or cannot be opened",
            "InterruptedException", "if the thread is interrupted while waiting");

    /**
     * Describes a parameter from a naming convention or, for simple types, its type.
     *
     * @param name the parameter name
     * @param type the declared parameter type
     * @return the description, or {@link #GUESS_MARKER} when neither says anything
     */
    public String describeParam(String name, String type) {
        String exact = EXACT_NAMES.get(name.toLowerCase());
        if (exact != null) {
            return exact;
        }

        String suffixMatch = matchSuffix(name);
        if (suffixMatch != null) {
            return suffixMatch;
        }

        String raw = simpleRaw(type);
        if (raw.equalsIgnoreCase("boolean")) {
            return "whether " + humanize(name);
        }
        if (raw.equals("List")) {
            return "the list of " + listWord(type) + "s";
        }
        if (raw.equals("Map")) {
            return "a mapping of keys to values";
        }
        if (raw.equals("String") || raw.equals("CharSequence")) {
            return "the string value";
        }
        if (NUMERIC.contains(raw)) {
            return "the " + raw + " value";
        }
        return GUESS_MARKER;
    }

    /**
     * Describes a return value. A signature never says what a value means, so this is
     * always a marker; facts read from the body (such as the expression a boolean method
     * returns) are written by the generator instead.
     *
     * @param methodName the method name
     * @param returnType the declared return type ({@code void} returns an empty string)
     * @return {@link #GUESS_MARKER}, or an empty string for {@code void}
     */
    public String describeReturn(String methodName, String returnType) {
        return simpleRaw(returnType).equals("void") ? "" : GUESS_MARKER;
    }

    /**
     * Describes when an exception is thrown, for an exception whose reason the code
     * does not show.
     *
     * @param exceptionType the declared exception type (simple or qualified name)
     * @param methodName    the method name
     * @return the JDK's meaning for a few exceptions such as {@code IOException},
     *         otherwise {@link #THROWS_MARKER}
     */
    public String describeThrows(String exceptionType, String methodName) {
        return EXCEPTIONS.getOrDefault(simpleRaw(exceptionType), THROWS_MARKER);
    }

    /**
     * Converts a camelCase identifier into space-separated lowercase words.
     *
     * @param name the camelCase identifier
     * @return the humanized form, or an empty string if {@code name} is blank
     */
    public static String humanize(String name) {
        if (name == null || name.isBlank()) {
            return "";
        }
        String[] words = name.split("(?=[A-Z])");
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            if (result.length() > 0) {
                result.append(' ');
            }
            result.append(word.toLowerCase());
        }
        return result.toString();
    }

    /**
     * Attempts to match a parameter name against the suffix-pattern dictionary.
     *
     * @param name the parameter name
     * @return the inferred description, or {@code null} if no suffix matches
     */
    private String matchSuffix(String name) {
        if (endsWithSegment(name, "Id")) {
            return "the unique identifier for the " + humanize(prefix(name, 2));
        }
        if (endsWithSegment(name, "Name")) {
            return "the name of the " + humanize(prefix(name, 4));
        }
        if (endsWithSegment(name, "List")) {
            return "the collection of " + humanize(prefix(name, 4)) + "s";
        }
        if (endsWithSegment(name, "Map")) {
            return "the collection of " + humanize(prefix(name, 3)) + "s";
        }
        if (endsWithSegment(name, "Set")) {
            return "the collection of " + humanize(prefix(name, 3)) + "s";
        }
        if (endsWithSegment(name, "Path")) {
            return "the file path to the " + humanize(prefix(name, 4));
        }
        if (endsWithSegment(name, "Url")) {
            return "the URL of the " + humanize(prefix(name, 3));
        }
        if (endsWithSegment(name, "Count")) {
            return "the number of " + humanize(prefix(name, 5)) + "s";
        }
        if (endsWithSegment(name, "Type")) {
            return "the type of " + humanize(prefix(name, 4));
        }
        return null;
    }

    /**
     * Indicates whether a name ends with the given capitalized segment and has a
     * non-empty prefix before it.
     *
     * @param name    the parameter name
     * @param segment the capitalized suffix segment to test
     * @return {@code true} if {@code name} ends with {@code segment} and is longer
     */
    private boolean endsWithSegment(String name, String segment) {
        return name.length() > segment.length() && name.endsWith(segment);
    }

    /**
     * Returns the portion of a name preceding a suffix of the given length.
     *
     * @param name         the parameter name
     * @param suffixLength the length of the trailing suffix to remove
     * @return the prefix portion of the name
     */
    private String prefix(String name, int suffixLength) {
        return name.substring(0, name.length() - suffixLength);
    }

    /**
     * Derives the singular word describing the element type of a {@code List}.
     *
     * @param type the declared list type, e.g. {@code List<User>}
     * @return the humanized element word, defaulting to {@code "item"}
     */
    private String listWord(String type) {
        String inner = genericInner(type);
        return inner == null ? "item" : humanize(inner);
    }

    /**
     * Reduces a possibly-qualified, possibly-generic type to its simple raw name.
     *
     * @param type the declared type
     * @return the simple type name without package or type arguments
     */
    private static String simpleRaw(String type) {
        if (type == null) {
            return "";
        }
        String trimmed = type.trim();
        int angle = trimmed.indexOf('<');
        if (angle >= 0) {
            trimmed = trimmed.substring(0, angle);
        }
        int dot = trimmed.lastIndexOf('.');
        if (dot >= 0) {
            trimmed = trimmed.substring(dot + 1);
        }
        return trimmed;
    }

    /**
     * Extracts the simple name of the first type argument of a generic type.
     *
     * @param type the declared type, e.g. {@code List<User>}
     * @return the simple inner type name, or {@code null} if not generic
     */
    private static String genericInner(String type) {
        int open = type.indexOf('<');
        int close = type.lastIndexOf('>');
        if (open < 0 || close <= open) {
            return null;
        }
        String inner = type.substring(open + 1, close).trim();
        int comma = inner.indexOf(',');
        if (comma >= 0) {
            inner = inner.substring(0, comma).trim();
        }
        return simpleRaw(inner);
    }
}
