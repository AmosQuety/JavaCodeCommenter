package com.amosquety.javacodecommenter.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Finds and reads {@code .javacodecommenter.yaml}.
 *
 * <p>The loader looks in the starting directory and then each parent directory, and the
 * first file found wins, the same discovery PyCodeCommenter uses. The file is read with a
 * small built-in reader that understands the subset of YAML the settings need: nested
 * mappings by indentation, {@code - item} lists and {@code [a, b]} lists, quoted or plain
 * scalars, and {@code #} comments. This keeps the tool free of extra dependencies.
 */
public final class ConfigLoader {

    /** File names looked for, in order, in each directory. */
    private static final List<String> FILE_NAMES = List.of(".javacodecommenter.yaml", ".javacodecommenter.yml");

    /**
     * Not instantiable.
     */
    private ConfigLoader() {
    }

    /**
     * Loads settings, searching upward from the current working directory.
     *
     * @return the settings, or empty settings when no file exists
     * @throws ConfigException if a file exists but cannot be read
     */
    public static JccConfig load() throws ConfigException {
        return load(Path.of("").toAbsolutePath());
    }

    /**
     * Loads settings, searching upward from a directory.
     *
     * @param start the directory to start from
     * @return the settings, or empty settings when no file exists
     * @throws ConfigException if a file exists but cannot be read
     */
    public static JccConfig load(Path start) throws ConfigException {
        Optional<Path> file = find(start);
        if (file.isEmpty()) {
            return JccConfig.empty();
        }
        String text;
        try {
            text = Files.readString(file.get(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ConfigException("Could not read " + file.get() + ": " + e.getMessage());
        }
        Map<String, Object> data = parse(text, file.get());
        return new JccConfig(file.get(), stringList(data.get("exclude"), "exclude", file.get()),
                threshold(data, file.get()));
    }

    /**
     * Searches upward for a configuration file.
     *
     * @param start the directory to start from
     * @return the file, or empty if none exists up to the filesystem root
     */
    public static Optional<Path> find(Path start) {
        Path current = start.toAbsolutePath().normalize();
        while (current != null) {
            for (String name : FILE_NAMES) {
                Path candidate = current.resolve(name);
                if (Files.isRegularFile(candidate)) {
                    return Optional.of(candidate);
                }
            }
            current = current.getParent();
        }
        return Optional.empty();
    }

    /**
     * Reads {@code coverage.threshold}.
     *
     * @param data the parsed file
     * @param file the file, for error messages
     * @return the threshold, or {@code null} when not set
     * @throws ConfigException if the value is not a number from 0 to 100
     */
    private static Double threshold(Map<String, Object> data, Path file) throws ConfigException {
        Object coverage = data.get("coverage");
        if (!(coverage instanceof Map<?, ?> map) || map.get("threshold") == null) {
            return null;
        }
        String raw = String.valueOf(map.get("threshold")).replace("%", "").strip();
        try {
            double value = Double.parseDouble(raw);
            if (value < 0 || value > 100) {
                throw new NumberFormatException();
            }
            return value;
        } catch (NumberFormatException e) {
            throw new ConfigException(file + ": coverage.threshold must be a number from 0 to 100, got '" + raw + "'");
        }
    }

    /**
     * Converts a parsed value to a list of strings.
     *
     * @param value the parsed value
     * @param key   the key, for error messages
     * @param file  the file, for error messages
     * @return the strings, empty when the value is absent
     * @throws ConfigException if the value is a mapping
     */
    private static List<String> stringList(Object value, String key, Path file) throws ConfigException {
        if (value == null) {
            return List.of();
        }
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        if (value instanceof Map<?, ?>) {
            throw new ConfigException(file + ": '" + key + "' must be a list of patterns");
        }
        return List.of(String.valueOf(value));
    }

    /**
     * Parses the YAML subset described on this class.
     *
     * @param text the file contents
     * @param file the file, for error messages
     * @return the top-level mapping
     * @throws ConfigException if a line cannot be understood
     */
    static Map<String, Object> parse(String text, Path file) throws ConfigException {
        Map<String, Object> root = new LinkedHashMap<>();
        // Stack of (indent, container) pairs; containers are maps or lists.
        List<Integer> indents = new ArrayList<>();
        List<Object> containers = new ArrayList<>();
        indents.add(-1);
        containers.add(root);
        String pendingKey = null;
        Map<String, Object> pendingParent = null;
        int pendingIndent = -1;

        String[] lines = text.split("\r?\n", -1);
        for (int n = 0; n < lines.length; n++) {
            String line = stripComment(lines[n]);
            if (line.isBlank() || line.strip().equals("---")) {
                continue;
            }
            int indent = line.length() - line.stripLeading().length();
            String content = line.strip();

            if (pendingKey != null) {
                Object child = indent > pendingIndent
                        ? (content.startsWith("- ") || content.equals("-") ? new ArrayList<>() : new LinkedHashMap<>())
                        : null;
                pendingParent.put(pendingKey, child);
                if (child != null) {
                    indents.add(indent);
                    containers.add(child);
                }
                pendingKey = null;
            }
            while (indents.size() > 1 && indent < indents.get(indents.size() - 1)) {
                indents.remove(indents.size() - 1);
                containers.remove(containers.size() - 1);
            }
            Object container = containers.get(containers.size() - 1);

            if (content.startsWith("- ") || content.equals("-")) {
                if (!(container instanceof List<?>)) {
                    throw new ConfigException(file + ":" + (n + 1) + ": list item where a key was expected");
                }
                @SuppressWarnings("unchecked")
                List<Object> list = (List<Object>) container;
                list.add(scalar(content.substring(1).strip()));
                continue;
            }

            int colon = keyColon(content);
            if (colon < 0 || !(container instanceof Map<?, ?>)) {
                throw new ConfigException(file + ":" + (n + 1) + ": expected 'key: value'");
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> map = (Map<String, Object>) container;
            String key = unquote(content.substring(0, colon).strip());
            String rest = content.substring(colon + 1).strip();
            if (rest.isEmpty()) {
                pendingKey = key;
                pendingParent = map;
                pendingIndent = indent;
            } else if (rest.startsWith("[") && rest.endsWith("]")) {
                List<Object> list = new ArrayList<>();
                for (String item : rest.substring(1, rest.length() - 1).split(",")) {
                    if (!item.isBlank()) {
                        list.add(scalar(item.strip()));
                    }
                }
                map.put(key, list);
            } else {
                map.put(key, scalar(rest));
            }
        }
        if (pendingKey != null) {
            pendingParent.put(pendingKey, null);
        }
        return root;
    }

    /**
     * Finds the colon that ends a key, ignoring colons inside quotes.
     *
     * @param content the line content
     * @return the colon's index, or -1
     */
    private static int keyColon(String content) {
        char quote = 0;
        for (int i = 0; i < content.length(); i++) {
            char c = content.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == ':' && (i + 1 == content.length() || content.charAt(i + 1) == ' ')) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Removes a {@code #} comment that is not inside quotes.
     *
     * @param line the raw line
     * @return the line without its comment
     */
    private static String stripComment(String line) {
        char quote = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '#' && (i == 0 || Character.isWhitespace(line.charAt(i - 1)))) {
                return line.substring(0, i);
            }
        }
        return line;
    }

    /**
     * Converts a scalar: quotes removed, {@code null} and {@code ~} read as null.
     *
     * @param raw the scalar text
     * @return the value
     */
    private static Object scalar(String raw) {
        if (raw.isEmpty() || raw.equals("~") || raw.equals("null")) {
            return null;
        }
        return unquote(raw);
    }

    /**
     * Removes matching surrounding quotes.
     *
     * @param raw the text
     * @return the unquoted text
     */
    private static String unquote(String raw) {
        if (raw.length() >= 2 && (raw.startsWith("\"") && raw.endsWith("\"")
                || raw.startsWith("'") && raw.endsWith("'"))) {
            return raw.substring(1, raw.length() - 1);
        }
        return raw;
    }
}
