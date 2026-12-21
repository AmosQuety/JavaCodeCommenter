# Contributing to JavaCodeCommenter

Thanks for considering a contribution. Bug reports, ideas, documentation fixes and
code are all welcome.

## Reporting bugs

1. Check the [issues](https://github.com/AmosQuety/JavaCodeCommenter/issues) to see
   whether it's already been reported.
2. If not, open an issue with a short title, what you expected, what happened
   instead, and the smallest piece of Java code that shows it. Include the output of
   `java -jar javacodecommenter-<version>.jar --version` and `java -version`.

## Proposing a change

Open an issue first for anything bigger than a small fix, so we can agree on the
approach before you spend time on it.

## Setting up for development

You need JDK 17 or newer and Maven.

```bash
git clone https://github.com/AmosQuety/JavaCodeCommenter.git
cd JavaCodeCommenter
mvn clean package
```

## Running the checks

```bash
mvn clean package                                           # compile, run the tests, build the JAR
java -jar target/javacodecommenter-*-all.jar validate src/main/java
java -jar target/javacodecommenter-*-all.jar coverage src/main/java --strict --fail-below 100
```

The tool documents itself: every public class and method needs Javadoc, and CI runs
the last two commands on the project's own source.

## Ground rules

- The tool stays deterministic: no network calls and no AI services.
- No new dependencies without discussing them in an issue first.
- Writing to a user's file must never change their code. `SourcePatcher` checks
  this before every write; keep that check in place.
- Add a test for every fix or feature, and an entry under `[Unreleased]` in
  `CHANGELOG.md`.
