package com.amosquety.javacodecommenter.validator;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Finds placeholder text in Javadoc: words that mark documentation as unfinished.
 *
 * <p>Matching follows PyCodeCommenter: {@code TODO}, {@code FIXME}, {@code XXX},
 * {@code HACK} and {@code TBD} match as whole words, so "hackathon" does not count;
 * {@code Description of} only counts at the start of a line, and {@code to be determined}
 * in any letter case. Text quoted as code, in {@code {@code ...}}, {@code {@literal ...}},
 * {@code <code>} or {@code <pre>}, is not searched, so Javadoc can name these words.
 */
public final class Placeholders {

    /** Inline code and literal tags, whose text is not searched. */
    private static final Pattern QUOTED = Pattern.compile(
            "\\{@(code|literal)\\s[^}]*}|(?is)<code>.*?</code>|(?is)<pre>.*?</pre>");

    /** Placeholder names mapped to the patterns that find them. */
    private static final Map<String, Pattern> PATTERNS = new LinkedHashMap<>();

    static {
        PATTERNS.put("TODO", Pattern.compile("\\bTODO\\b"));
        PATTERNS.put("FIXME", Pattern.compile("\\bFIXME\\b"));
        PATTERNS.put("XXX", Pattern.compile("\\bXXX\\b"));
        PATTERNS.put("HACK", Pattern.compile("\\bHACK\\b"));
        PATTERNS.put("Description of", Pattern.compile("(?m)^[\\s*]*Description of\\b"));
        PATTERNS.put("TBD", Pattern.compile("\\bTBD\\b"));
        PATTERNS.put("To be determined", Pattern.compile("(?i)\\bto be determined\\b"));
    }

    /**
     * Not instantiable.
     */
    private Placeholders() {
    }

    /**
     * Lists the placeholders found in a piece of Javadoc.
     *
     * @param javadoc the Javadoc content
     * @return the names of the placeholders found, in a fixed order; empty if none
     */
    public static List<String> find(String javadoc) {
        if (javadoc == null) {
            return List.of();
        }
        String prose = QUOTED.matcher(javadoc).replaceAll(" ");
        return PATTERNS.entrySet().stream()
                .filter(entry -> entry.getValue().matcher(prose).find())
                .map(Map.Entry::getKey)
                .toList();
    }

    /**
     * Checks whether a piece of Javadoc holds any placeholder text.
     *
     * @param javadoc the Javadoc content
     * @return {@code true} if at least one placeholder is present
     */
    public static boolean contains(String javadoc) {
        return !find(javadoc).isEmpty();
    }
}
