package com.amosquety.javacodecommenter.review;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The interactive {@code javacc review} session.
 *
 * <p>Goes through each file's review items, asks what to do with each, and saves a file
 * only after its result passes the same-code check. Without a terminal, or with
 * {@code --list}, it lists the items and changes nothing. Each file is saved before the
 * next one is asked about, so quitting keeps the decisions already made.
 */
public class ReviewSession {

    private final BufferedReader in;
    private final PrintStream out;
    private final boolean interactive;

    /**
     * Signals that the person asked to stop.
     */
    private static final class Quit extends Exception {

        /**
         * Creates the signal.
         */
        Quit() {
            super(null, null, false, false);
        }
    }

    /**
     * Creates a session.
     *
     * @param in          where answers are read from
     * @param out         where prompts and results are written
     * @param interactive whether a person is at a terminal to answer
     */
    public ReviewSession(BufferedReader in, PrintStream out, boolean interactive) {
        this.in = Objects.requireNonNull(in, "in");
        this.out = Objects.requireNonNull(out, "out");
        this.interactive = interactive;
    }

    /**
     * Reviews files, or lists what needs review.
     *
     * @param files    the Java files
     * @param listOnly list the items without asking anything
     * @throws IOException if a file cannot be read or written
     */
    public void run(List<Path> files, boolean listOnly) throws IOException {
        Map<Path, String> sources = new LinkedHashMap<>();
        Map<Path, List<ReviewItem>> found = new LinkedHashMap<>();
        for (Path file : files) {
            String source = Files.readString(file, StandardCharsets.UTF_8);
            List<ReviewItem> items = Reviewer.find(source);
            if (!items.isEmpty()) {
                sources.put(file, source);
                found.put(file, items);
            }
        }
        if (found.isEmpty()) {
            out.println("Nothing to review in " + (files.size() < 4
                    ? String.join(", ", files.stream().map(Path::toString).toList())
                    : files.size() + " files") + ".");
            return;
        }
        if (listOnly || !interactive) {
            list(found);
            return;
        }
        for (Map.Entry<Path, List<ReviewItem>> entry : found.entrySet()) {
            List<Reviewer.Decision> decisions = new ArrayList<>();
            boolean stopped = false;
            try {
                ask(entry.getKey(), entry.getValue(), decisions);
            } catch (Quit quit) {
                stopped = true;
            }
            save(entry.getKey(), sources.get(entry.getKey()), decisions);
            if (stopped) {
                return;
            }
        }
    }

    /**
     * Prints one line per item and a count.
     *
     * @param found the items by file
     */
    private void list(Map<Path, List<ReviewItem>> found) {
        int gaps = 0;
        int comments = 0;
        for (Map.Entry<Path, List<ReviewItem>> entry : found.entrySet()) {
            for (ReviewItem item : entry.getValue()) {
                if (item.kind() == ReviewItem.Kind.GAP) {
                    gaps++;
                } else {
                    comments++;
                }
                out.println(entry.getKey() + ":" + item.line() + "  " + label(item) + "  " + where(item) + item.text());
            }
        }
        out.println();
        out.println(plural(gaps, "gap") + ", " + plural(comments, "repeated comment") + " to review in "
                + plural(found.size(), "file") + ". Run `javacc review` in a terminal to go through them.");
    }

    /**
     * Asks about each item of one file.
     *
     * @param file      the file
     * @param items     its items
     * @param decisions receives the decisions that change something
     * @throws Quit        if the person quits
     * @throws IOException if input cannot be read
     */
    private void ask(Path file, List<ReviewItem> items, List<Reviewer.Decision> decisions) throws Quit, IOException {
        out.println();
        out.println(file + ": " + plural(items.size(), "item") + " to review");
        for (ReviewItem item : items) {
            out.println();
            out.println(file + ":" + item.line() + (item.declaration().isEmpty() ? "" : " in " + item.declaration()));
            out.println("  " + label(item) + ": " + item.text());
            if (item.kind() == ReviewItem.Kind.GAP) {
                while (true) {
                    String answer = prompt("[f]ill, [s]kip, [q]uit: ").toLowerCase();
                    if (answer.equals("q")) {
                        throw new Quit();
                    }
                    if (answer.equals("s")) {
                        break;
                    }
                    if (answer.equals("f")) {
                        decisions.add(new Reviewer.Decision(item, askText()));
                        break;
                    }
                }
            } else {
                while (true) {
                    String answer = prompt("Remove this comment now that the Javadoc says the same? [y/N/q]: ")
                            .toLowerCase();
                    if (answer.equals("q")) {
                        throw new Quit();
                    }
                    if (answer.equals("y")) {
                        decisions.add(new Reviewer.Decision(item, null));
                        break;
                    }
                    if (answer.isEmpty() || answer.equals("n")) {
                        break;
                    }
                }
            }
        }
    }

    /**
     * Asks for fill text until it can be used.
     *
     * @return the text
     * @throws Quit        if input ends
     * @throws IOException if input cannot be read
     */
    private String askText() throws Quit, IOException {
        while (true) {
            String text = prompt("New text: ");
            var problem = Reviewer.textProblem(text);
            if (problem.isEmpty()) {
                return text;
            }
            out.println("  " + problem.get() + " Try again.");
        }
    }

    /**
     * Shows a prompt and reads one answer.
     *
     * @param prompt the prompt
     * @return the answer, stripped
     * @throws Quit        if input has ended
     * @throws IOException if input cannot be read
     */
    private String prompt(String prompt) throws Quit, IOException {
        out.print(prompt);
        out.flush();
        String line = in.readLine();
        if (line == null) {
            out.println();
            throw new Quit();
        }
        return line.strip();
    }

    /**
     * Applies a file's decisions and writes it, if the result passes the same-code check.
     *
     * @param file      the file
     * @param source    its original text
     * @param decisions the decisions
     * @throws IOException if the file cannot be written
     */
    private void save(Path file, String source, List<Reviewer.Decision> decisions) throws IOException {
        if (decisions.isEmpty()) {
            return;
        }
        String result;
        try {
            result = Reviewer.apply(source, decisions);
        } catch (IllegalArgumentException | IllegalStateException e) {
            out.println("Not saved " + file + ": " + e.getMessage() + " Your file is unchanged.");
            return;
        }
        Files.writeString(file, result, StandardCharsets.UTF_8);
        long filled = decisions.stream().filter(d -> d.item().kind() == ReviewItem.Kind.GAP).count();
        long removed = decisions.size() - filled;
        List<String> tally = new ArrayList<>();
        if (filled > 0) {
            tally.add(filled + " filled");
        }
        if (removed > 0) {
            tally.add(removed + " removed");
        }
        out.println();
        out.println("Saved " + file + ": " + String.join(", ", tally) + ".");
    }

    /**
     * Labels an item's kind.
     *
     * @param item the item
     * @return {@code gap} or {@code repeated comment}
     */
    private static String label(ReviewItem item) {
        return item.kind() == ReviewItem.Kind.GAP ? "gap" : "repeated comment";
    }

    /**
     * Names the declaration an item belongs to.
     *
     * @param item the item
     * @return {@code in name: }, or an empty string
     */
    private static String where(ReviewItem item) {
        return item.declaration().isEmpty() ? "" : "in " + item.declaration() + ": ";
    }

    /**
     * Formats a count with its noun.
     *
     * @param n    the count
     * @param noun the singular noun
     * @return for example {@code 1 gap} or {@code 3 gaps}
     */
    private static String plural(long n, String noun) {
        return n + " " + noun + (n == 1 ? "" : "s");
    }
}
