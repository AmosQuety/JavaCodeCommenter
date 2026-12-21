package com.amosquety.javacodecommenter.cli;

import com.amosquety.javacodecommenter.JavaCodeCommenter;
import com.amosquety.javacodecommenter.config.ConfigException;
import com.amosquety.javacodecommenter.config.ConfigLoader;
import com.amosquety.javacodecommenter.config.JccConfig;
import com.amosquety.javacodecommenter.coverage.CoverageAnalyzer;
import com.amosquety.javacodecommenter.generator.SourcePatcher.PatchResult;
import com.amosquety.javacodecommenter.model.CoverageReport;
import com.amosquety.javacodecommenter.model.ValidationReport;
import com.amosquety.javacodecommenter.review.ReviewSession;
import com.amosquety.javacodecommenter.validator.JavadocValidator;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.IVersionProvider;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.Callable;

/**
 * CLI entry point for JavaCodeCommenter.
 *
 * <p>Exit codes: {@code 0} on success, {@code 1} when {@code validate} finds errors or
 * {@code coverage} is below its threshold, {@code 2} for usage, configuration or I/O errors.
 */
@Command(
        name = "javacc",
        mixinStandardHelpOptions = true,
        versionProvider = Main.VersionProvider.class,
        description = "Javadoc generator, validator, and coverage reporter for Java projects.",
        subcommands = {
                Main.GenerateCommand.class,
                Main.ReviewCommand.class,
                Main.ValidateCommand.class,
                Main.CoverageCommand.class
        }
)
public class Main implements Callable<Integer> {

    /** Exit code for usage, configuration and I/O errors. */
    static final int EXIT_ERROR = 2;

    /**
     * Runs the JavaCodeCommenter CLI.
     *
     * @param args command-line arguments
     */
    public static void main(String[] args) {
        System.exit(run(args));
    }

    /**
     * Runs the CLI and returns its exit code instead of exiting, for tests and embedding.
     *
     * @param args command-line arguments
     * @return the exit code
     */
    public static int run(String... args) {
        return new CommandLine(new Main())
                .setExecutionExceptionHandler((ex, cmd, parseResult) -> {
                    cmd.getErr().println("Error: " + ex.getMessage());
                    return EXIT_ERROR;
                })
                .execute(args);
    }

    /**
     * Displays help when no subcommand is provided.
     *
     * @return process exit code
     */
    @Override
    public Integer call() {
        CommandLine.usage(this, System.out);
        return 0;
    }

    /**
     * Reads the version from the properties file Maven writes at build time.
     */
    static class VersionProvider implements IVersionProvider {

        /**
         * Returns the version line shown by {@code --version}.
         *
         * @return the version line
         * @throws IOException if the properties file cannot be read
         */
        @Override
        public String[] getVersion() throws IOException {
            return new String[]{"JavaCodeCommenter " + version()};
        }
    }

    /**
     * Returns the tool's version.
     *
     * @return the version from the build, or {@code unknown} when run from unpackaged classes
     * @throws IOException if the properties file cannot be read
     */
    static String version() throws IOException {
        Properties properties = new Properties();
        try (InputStream in = Main.class.getResourceAsStream("/javacodecommenter.properties")) {
            if (in != null) {
                properties.load(in);
            }
        }
        String version = properties.getProperty("version", "unknown");
        return version.contains("${") ? "unknown" : version;
    }

    /**
     * Loads {@code .javacodecommenter.yaml}, searching upward from the working directory.
     *
     * @param commandLine the command being run, for error reporting
     * @return the settings
     * @throws CommandLine.ParameterException if the file exists but cannot be read
     */
    private static JccConfig config(CommandLine commandLine) {
        try {
            return ConfigLoader.load();
        } catch (ConfigException e) {
            throw new CommandLine.ParameterException(commandLine, "Configuration error: " + e.getMessage());
        }
    }

    /**
     * Generates missing Javadoc comments.
     */
    @Command(name = "generate", mixinStandardHelpOptions = true,
            description = "Generate missing Javadoc and add missing tags to existing Javadoc.")
    static class GenerateCommand implements Callable<Integer> {

        @CommandLine.Spec
        private CommandLine.Model.CommandSpec spec;

        @Parameters(index = "0", description = "Java source file or directory to process.")
        private Path path;

        @Option(names = {"-i", "--in-place", "--inplace"}, description = "Write generated Javadoc directly into source files.")
        private boolean inPlace;

        @Option(names = {"-o", "--output"}, paramLabel = "FILE",
                description = "Write the documented source to FILE (single-file targets only).")
        private Path output;

        @Option(names = "--output-dir", paramLabel = "DIR",
                description = "Write a documented copy of a directory target's tree to DIR, leaving the originals "
                        + "untouched (directory targets only).")
        private Path outputDir;

        @Option(names = "--dry-run", description = "Show a diff of what would change, without writing any files.")
        private boolean dryRun;

        @Option(names = "--backup", description = "Save a .bak copy of each file before --in-place changes it.")
        private boolean backup;

        @Option(names = {"-e", "--exclude"}, arity = "0..*", paramLabel = "PATTERN",
                description = "Paths to skip in a directory target (default: exclude from .javacodecommenter.yaml).")
        private List<String> exclude;

        /**
         * Executes Javadoc generation.
         *
         * @return process exit code
         * @throws CommandLine.ParameterException if the options cannot be used together
         * @throws Exception                      if processing fails
         */
        @Override
        public Integer call() throws Exception {
            CommandLine cmd = spec.commandLine();
            boolean directory = Files.isDirectory(path);
            if (inPlace && (output != null || outputDir != null)) {
                throw new CommandLine.ParameterException(cmd, "--in-place cannot be combined with --output or --output-dir");
            }
            if (output != null && outputDir != null) {
                throw new CommandLine.ParameterException(cmd, "Use either --output or --output-dir, not both");
            }
            if (output != null && directory) {
                throw new CommandLine.ParameterException(cmd, "--output only works with a single file; use --output-dir for a directory");
            }
            if (outputDir != null && !directory) {
                throw new CommandLine.ParameterException(cmd, "--output-dir only works with a directory; use --output for a file");
            }
            if (backup && !inPlace) {
                throw new CommandLine.ParameterException(cmd, "--backup only applies with --in-place");
            }
            if (dryRun && (inPlace || output != null || outputDir != null)) {
                throw new CommandLine.ParameterException(cmd, "--dry-run writes nothing, so it cannot be combined with "
                        + "--in-place, --output or --output-dir");
            }

            JccConfig config = config(cmd);
            List<String> patterns = new ArrayList<>(exclude != null ? exclude : config.exclude());
            JavaCodeCommenter commenter = new JavaCodeCommenter();
            List<Path> files = new ArrayList<>(commenter.resolveJavaFiles(path, patterns));
            if (outputDir != null) {
                Path out = outputDir.toAbsolutePath().normalize();
                files.removeIf(file -> file.toAbsolutePath().normalize().startsWith(out));
            }

            int written = 0;
            int completed = 0;
            int facts = 0;
            int summaries = 0;
            int skipped = 0;
            int gaps = 0;
            int filesChanged = 0;
            for (Path file : files) {
                commenter.fromFile(file);
                PatchResult result = commenter.patch();
                written += result.written();
                completed += result.completed();
                facts += result.factsFromCode();
                summaries += result.summariesFromComments();
                skipped += result.skipped().size();
                gaps += result.gaps();
                filesChanged += result.changed() ? 1 : 0;

                if (dryRun) {
                    System.out.print(result.unifiedDiff(file.toString().replace('\\', '/')));
                } else if (output != null) {
                    writeFile(output, result.patched());
                } else if (outputDir != null) {
                    writeFile(outputDir.resolve(path.relativize(file)), result.patched());
                } else {
                    if (inPlace && backup && result.changed()) {
                        Files.copy(file, file.resolveSibling(file.getFileName() + ".bak"),
                                StandardCopyOption.REPLACE_EXISTING);
                    }
                    commenter.generate(inPlace);
                }
            }

            printSummary(files.size(), filesChanged, written, completed, facts, summaries, skipped, gaps);
            return 0;
        }

        /**
         * Writes a file, creating its parent directories.
         *
         * @param target  the file to write
         * @param content the content
         * @throws IOException if the file cannot be written
         */
        private void writeFile(Path target, String content) throws IOException {
            Path parent = target.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(target, content, StandardCharsets.UTF_8);
        }

        /**
         * Prints the run summary, in the same shape as PyCodeCommenter's.
         *
         * @param fileCount    files examined
         * @param filesChanged files with changes
         * @param written      new comments
         * @param completed    comments that had tags added
         * @param facts        tags taken from the code
         * @param summaries    summaries taken from comments
         * @param skipped      declarations left alone
         * @param gaps         parts left as {@code TODO} markers
         */
        private void printSummary(int fileCount, int filesChanged, int written, int completed, int facts,
                                  int summaries, int skipped, int gaps) {
            System.out.printf("%nSummary: %d Javadoc comment%s written, %d completed, in %d of %d file%s.%n",
                    written, written == 1 ? "" : "s", completed, filesChanged, fileCount, fileCount == 1 ? "" : "s");
            if (facts > 0) {
                System.out.printf("  %d detail%s taken straight from the code%n", facts, facts == 1 ? "" : "s");
            }
            if (summaries > 0) {
                System.out.printf("  %d summar%s taken from the comment above (comment left in place)%n",
                        summaries, summaries == 1 ? "y" : "ies");
            }
            if (gaps > 0) {
                System.out.printf("  %d gap%s left as \"TODO(javacodecommenter)\" for you to fill%n",
                        gaps, gaps == 1 ? "" : "s");
            }
            if (skipped > 0) {
                System.out.printf("  %d declaration%s skipped because %s its line with other code%n",
                        skipped, skipped == 1 ? "" : "s", skipped == 1 ? "it shares" : "they share");
            }
            if (dryRun) {
                System.out.println("Nothing was written (--dry-run).");
            } else if (!inPlace && output == null && outputDir == null && written + completed > 0) {
                System.out.println("Nothing was written. Use --in-place to update the files, or --dry-run to see a diff.");
            }
            if (gaps > 0) {
                System.out.println("Next: fill the gaps with `javacc review " + path + "`, then run `javacc validate "
                        + path + "`.");
            } else {
                System.out.println("Next: run `javacc validate " + path + "` to check the result.");
            }
        }
    }

    /**
     * Goes through the gaps generation left and the comments a Javadoc now repeats.
     */
    @Command(name = "review", mixinStandardHelpOptions = true,
            description = "Go through TODO(javacodecommenter) gaps and comments a Javadoc now repeats, and fill, "
                    + "remove or skip each one.")
    static class ReviewCommand implements Callable<Integer> {

        @CommandLine.Spec
        private CommandLine.Model.CommandSpec spec;

        @Parameters(index = "0", description = "Java source file or directory to review.")
        private Path path;

        @Option(names = "--list",
                description = "Only list what needs review; change nothing. This is also what happens without a "
                        + "terminal (CI).")
        private boolean list;

        @Option(names = {"-e", "--exclude"}, arity = "0..*", paramLabel = "PATTERN",
                description = "Paths to skip in a directory target (default: exclude from .javacodecommenter.yaml).")
        private List<String> exclude;

        /**
         * Runs the review session.
         *
         * @return process exit code
         * @throws Exception if files cannot be read or written
         */
        @Override
        public Integer call() throws Exception {
            JccConfig config = config(spec.commandLine());
            List<Path> files = new JavaCodeCommenter().resolveJavaFiles(path, exclude != null ? exclude : config.exclude());
            ReviewSession session = new ReviewSession(
                    new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)),
                    System.out,
                    System.console() != null);
            session.run(files, list);
            return 0;
        }
    }

    /**
     * Validates existing Javadoc comments.
     */
    @Command(name = "validate", mixinStandardHelpOptions = true,
            description = "Validate existing Javadoc against the code. Exits 1 when errors are found.")
    static class ValidateCommand implements Callable<Integer> {

        @CommandLine.Spec
        private CommandLine.Model.CommandSpec spec;

        @Parameters(index = "0", description = "Java source file or directory to process.")
        private Path path;

        @Option(names = {"--format", "--output-format"}, paramLabel = "FORMAT",
                description = "Output format: text (default), json, markdown.", defaultValue = "text")
        private String format;

        @Option(names = {"-e", "--exclude"}, arity = "0..*", paramLabel = "PATTERN",
                description = "Paths to skip in a directory target (default: exclude from .javacodecommenter.yaml).")
        private List<String> exclude;

        @Option(names = "--fail-on-todo",
                description = "Also exit 1 if any Javadoc still holds TODO, FIXME or other placeholder text "
                        + "(by default these are warnings).")
        private boolean failOnTodo;

        /**
         * Executes Javadoc validation.
         *
         * @return process exit code, 1 when validation errors are found
         * @throws Exception if processing fails
         */
        @Override
        public Integer call() throws Exception {
            JccConfig config = config(spec.commandLine());
            JavaCodeCommenter commenter = new JavaCodeCommenter();
            List<Path> files = commenter.resolveJavaFiles(path, exclude != null ? exclude : config.exclude());

            List<ValidationReport> reports = commenter.validateAll(files);
            commenter.printValidationReports(reports, format);

            long errors = reports.stream().mapToLong(ValidationReport::getErrorCount).sum();
            long placeholders = reports.stream()
                    .mapToLong(r -> r.countByCheck(JavadocValidator.PLACEHOLDER_CHECK))
                    .sum();
            if (failOnTodo && placeholders > 0) {
                System.err.printf("%d placeholder%s found (--fail-on-todo).%n", placeholders, placeholders == 1 ? "" : "s");
                return 1;
            }
            return errors > 0 ? 1 : 0;
        }
    }

    /**
     * Reports Javadoc coverage.
     */
    @Command(name = "coverage", mixinStandardHelpOptions = true, description = "Show Javadoc coverage.")
    static class CoverageCommand implements Callable<Integer> {

        @CommandLine.Spec
        private CommandLine.Model.CommandSpec spec;

        @Parameters(index = "0", description = "Java source file or directory to process.")
        private Path path;

        @Option(names = {"--format", "--output-format"}, paramLabel = "FORMAT",
                description = "Output format: text (default), json, markdown.", defaultValue = "text")
        private String format;

        @Option(names = {"-e", "--exclude"}, arity = "0..*", paramLabel = "PATTERN",
                description = "Paths to skip in a directory target, on top of test directories "
                        + "(default: exclude from .javacodecommenter.yaml).")
        private List<String> exclude;

        @Option(names = "--strict",
                description = "Count a declaration as documented only if its Javadoc has no TODO or other "
                        + "placeholder text.")
        private boolean strict;

        @Option(names = "--fail-below", paramLabel = "THRESHOLD",
                description = "Exit 1 if coverage is below THRESHOLD percent "
                        + "(default: coverage.threshold from .javacodecommenter.yaml, if set).")
        private Double failBelow;

        @Option(names = "--badge-output", paramLabel = "PATH",
                description = "Write a shields.io endpoint-badge JSON file for the coverage percentage to PATH.")
        private Path badgeOutput;

        /**
         * Executes coverage analysis.
         *
         * @return process exit code, 1 when coverage is below the threshold
         * @throws Exception if processing fails
         */
        @Override
        public Integer call() throws Exception {
            JccConfig config = config(spec.commandLine());
            List<String> patterns = new ArrayList<>(JavaCodeCommenter.COVERAGE_EXCLUDES);
            patterns.addAll(exclude != null ? exclude : config.exclude());

            JavaCodeCommenter commenter = new JavaCodeCommenter();
            List<Path> files = commenter.resolveJavaFiles(path, patterns);

            List<CoverageReport> reports = commenter.coverageAll(files, strict);
            commenter.printCoverageReports(reports, format);
            double percentage = JavaCodeCommenter.projectCoverage(reports).getCoveragePercentage();

            if (badgeOutput != null) {
                Path parent = badgeOutput.toAbsolutePath().getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.writeString(badgeOutput, CoverageAnalyzer.badgeJson(percentage), StandardCharsets.UTF_8);
            }

            Double threshold = failBelow != null ? failBelow : config.getCoverageThreshold().orElse(null);
            if (threshold != null && percentage < threshold) {
                System.err.printf(Locale.ROOT, "Coverage %.1f%% is below the %.1f%% threshold.%n", percentage, threshold);
                return 1;
            }
            return 0;
        }
    }
}
