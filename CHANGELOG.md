# Changelog

All notable changes to JavaCodeCommenter will be documented in this file.
Format follows [Keep a Changelog](https://keepachangelog.com/en/1.0.0/).

## [Unreleased]

## [1.1.0] - 2026-12-21

Brings JavaCodeCommenter level with PyCodeCommenter's deterministic features.

### Added
- **Classes, interfaces, enums, records, annotation types and constructors** are now
  generated, validated and counted in coverage, not just methods. Records get a
  `@param` tag for each component. Local classes inside method bodies are left out,
  because the `javadoc` tool never documents them.
- **Existing Javadoc is completed, never replaced.** `generate` adds only the
  `@param`, `@return` and `@throws` tags a comment lacks, each in its usual place, and
  writes a summary sentence when a comment has none. The author's text is kept.
- **Facts read from the code.** A `throw new X(...)` guarded by an `if` becomes
  `@throws X if {@code condition}`; exceptions thrown in the body are documented even
  when not declared; a boolean method that returns one expression documents it as
  `{@code true} if {@code expression}, otherwise {@code false}`; and a plain `//` or
  `/* */` comment directly above a declaration becomes its summary (the comment stays
  where it is).
- **`generate` options:** `--dry-run` (unified diff, writes nothing), `-o/--output`
  (documented copy of one file), `--output-dir` (documented copy of a directory tree),
  `--backup` (`.bak` copy before `--in-place`), `-e/--exclude`, and `--inplace` as an
  alias of `--in-place`. Every run ends with a summary of what was written, what came
  from the code, and what was skipped.
- **New validation checks**, each with a check category in the output: `@param` tags
  for parameters that no longer exist (warning), tags out of declaration order (info),
  `@return` on a void method (info), exceptions thrown in the body without `@throws`
  (warning), missing summary sentence (error), non-standard block tags (info),
  placeholder text such as `TODO` and `FIXME` (warning), very short summaries (info)
  and identical parameter descriptions (warning). A new `INFO` severity never fails
  the build.
- **`validate --fail-on-todo`** exits 1 while any Javadoc still holds placeholder text.
- **`coverage --strict`** counts Javadoc holding placeholder text as undocumented;
  **`--fail-below N`** exits 1 below N percent; **`--badge-output PATH`** writes a
  shields.io endpoint badge.
- **`.javacodecommenter.yaml`** configuration, found by searching upward from the
  working directory: `exclude` (default for `--exclude`) and `coverage.threshold`
  (default for `--fail-below`).
- **`--output-format`** as an alias of `--format`, matching PyCodeCommenter.
- **Library API:** `fromString(...)`, `fromFile(String)`, `patch()`,
  `getPatchedCode()`, `getTypes()`, `getMethods()` and
  `JavaCodeCommenter.projectCoverage(...)`.
- `LICENSE`, `CONTRIBUTING.md`, this changelog, a CI step that runs the tool on its
  own source (validation and 100% strict coverage), and a release workflow that
  attaches the JAR to a GitHub release when a `v*` tag is pushed.

- **`javacc review`** goes through each `TODO(javacodecommenter)` gap (fill or
  skip) and each comment a new summary now repeats (remove only on yes), saving a
  file only if its code is unchanged. `--list` lists the items and changes nothing,
  which is also what happens without a terminal.

- **Maven Central release setup** under the group ID `io.github.amosquety`
  (the Java packages are unchanged): POM metadata (licence, developer, SCM), sources
  and Javadoc JARs on every build, GPG signing and Central Portal upload in a
  `release` profile, and a release workflow that runs on `v*` tags.

### Changed
- **The runnable CLI JAR is now `javacodecommenter-<version>-all.jar`.** The plain
  `javacodecommenter-<version>.jar` is the library JAR, so a project that depends on
  JavaCodeCommenter doesn't get JavaParser and picocli bundled inside it.
- **Gaps are marked, not guessed**, as in PyCodeCommenter. What the code can't state
  is written as `TODO(javacodecommenter): describe`: every return value that isn't
  read from the code, every exception whose reason the code doesn't show (apart from
  `IOException`, `UncheckedIOException`, `FileNotFoundException` and
  `InterruptedException`, whose meaning the type fixes), and every parameter that no
  naming convention or simple type describes. Simple types are restated (`int` → "the
  int value", `String` → "the string value"). The run summary counts the gaps and
  points to `javacc review`.
- **`--in-place` keeps your formatting.** Writing used to reprint the whole file
  through the parser's pretty-printer; now only comment lines are inserted, and the
  patched file is parsed again and compared with the original (comments ignored)
  before anything is written.
- **Directory scans skip build output and tool folders** (`target`, `build`, `out`,
  `.git`, `.idea` and similar). `coverage` also skips `test` and `tests` folders, as
  PyCodeCommenter does.
- **`@Override` methods without Javadoc inherit it.** They are no longer reported as
  missing Javadoc or counted in coverage, which matches what the `javadoc` tool does.
  A comment holding `{@inheritDoc}` is only checked for format and placeholders.
- `--version` reads the version from the build instead of a hard-coded string.
- Errors such as an unreadable file now print one line and exit 2, instead of a stack
  trace.
- Source is parsed at the Java 21 language level, so records, sealed types and
  pattern matching parse.
- JSON output escapes newlines and control characters, and both JSON reports gain a
  `summary` object. Validation issues gain `check` and `kind` fields; coverage reports
  gain type counts. Existing fields are unchanged.

### Fixed
- Summaries for `is`/`has` methods without a state word now read as a sentence:
  `isOverdue` gives "Checks whether this is overdue." instead of "Checks whether the
  overdue."

### Upgrade notes
- Newly generated Javadoc holds `TODO(javacodecommenter)` markers where version
  1.0.0 wrote guesses such as "the double result" or "if any argument is null or
  invalid". `validate` reports them as placeholder warnings; add `--fail-on-todo` to
  fail CI until they are filled.
- `validate` now also reports undocumented classes and missing summary sentences as
  errors, so a project that passed before may fail until those are documented.
  `javacc generate <path> --dry-run` shows what it would add.

## [1.0.0]

First release: `generate`, `validate` and `coverage` for methods, with `--in-place`,
directory scanning, and text, JSON and Markdown output.
