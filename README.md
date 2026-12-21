# JavaCodeCommenter — Javadoc Generator & Validator

[![CI](https://github.com/AmosQuety/JavaCodeCommenter/actions/workflows/ci.yml/badge.svg)](https://github.com/AmosQuety/JavaCodeCommenter/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
[![Java 17+](https://img.shields.io/badge/Java-17%2B-blue.svg)](https://adoptium.net/)

**JavaCodeCommenter** writes and checks Javadoc. It reads your code to fill in what the code itself can prove — parameter names, the condition under which an exception is thrown, what a boolean method tests — keeps anything you already wrote, and adds only the tags that are missing. It also validates existing Javadoc against the code and measures documentation coverage.

It is the Java equivalent of [PyCodeCommenter](https://github.com/AmosQuety/PyCodeCommenter). It is fully deterministic and rule-based — no AI services, no network calls. Every result is reproducible.

> **Build:** `mvn clean package` · **Java 17+** · **MIT License**

---

## See It Work

Given this file (no Javadoc, one comment):

```java
public class Billing {

    // Calculate what the customer owes after VAT and any discount
    public double totalDue(String invoiceId, double discount) {
        Invoice invoice = invoices.get(invoiceId);
        if (invoice == null) {
            throw new IllegalArgumentException(invoiceId);
        }
        return invoice.amount() * 1.18 - discount;
    }

    public boolean isOverdue(Invoice invoice, LocalDate today) {
        return today.isAfter(invoice.dueDate());
    }
}
```

`javacc generate Billing.java --in-place` writes (real output):

```java
/**
 * Billing.
 */
public class Billing {

    // Calculate what the customer owes after VAT and any discount
    /**
     * Calculate what the customer owes after VAT and any discount.
     *
     * @param invoiceId the unique identifier for the invoice
     * @param discount the discount
     * @return the double result
     * @throws IllegalArgumentException if {@code invoice == null}
     */
    public double totalDue(String invoiceId, double discount) {
        ...
    }

    /**
     * Checks whether this is overdue.
     *
     * @param invoice the invoice
     * @param today the today
     * @return {@code true} if {@code today.isAfter(invoice.dueDate())}, otherwise {@code false}
     */
    public boolean isOverdue(Invoice invoice, LocalDate today) {
        ...
    }
}
```

The summary comes from your comment, which stays where it is. The throw condition and the boolean check are read straight from the code. Nothing else in the file changes — not a space. Every run ends with a summary:

```text
Summary: 3 Javadoc comments written, 0 completed, in 1 of 1 file.
  2 details taken straight from the code
  1 summary taken from the comment above (comment left in place)
Next: run `javacc validate Billing.java` to check the result.
```

---

## What JavaCodeCommenter Does

| Task | Command |
|---|---|
| Preview the Javadoc that would be written (changes nothing) | `javacc generate src/main/java --dry-run` |
| Write it into the files | `javacc generate src/main/java --in-place` |
| Write a documented copy, leaving the originals alone | `javacc generate src/main/java --output-dir documented/` |
| Validate Javadoc against the code | `javacc validate src/main/java` |
| Measure documentation coverage | `javacc coverage src/main/java` |
| Fail CI below a coverage threshold | `javacc coverage src/main/java --fail-below 80` |
| JSON or Markdown output for other tools | `javacc validate src/main/java --format json` |

It also catches *documentation drift* — code that changed while its Javadoc didn't:

```text
$ javacc validate Orders.java
[ERROR] Line 10 - place(): Missing @param tag for: quantity
[WARNING] Line 10 - place(): @param documents 'customerId', which is not a parameter
[ERROR] Line 10 - place(): Missing @return tag (method returns Order)
[WARNING] Line 10 - place(): Throws IllegalArgumentException in its body but has no @throws tag for it
```

`javacc generate Orders.java --dry-run` then shows the tags it would add to that comment, keeping every line that is already there:

```diff
      * @param customerId the customer placing the order
      * @param sku the product
+     * @param quantity the quantity
+     * @return the order result
+     * @throws IllegalArgumentException if {@code quantity <= 0}
      */
```

The stale `@param customerId` is reported, not deleted: removing your words is left to you.

---

## Installation

Build a runnable JAR from source (requires JDK 17+ and Maven):

```bash
git clone https://github.com/AmosQuety/JavaCodeCommenter.git
cd JavaCodeCommenter
mvn clean package
java -jar target/javacodecommenter-1.0.0.jar --help
```

For convenience, alias the invocation as `javacc`:

```bash
alias javacc='java -jar /path/to/target/javacodecommenter-1.0.0.jar'
```

---

## Why JavaCodeCommenter?

### The Problem

- Code changes quickly; Javadoc lags behind and goes stale.
- The `javadoc` tool's lint checks only run at build time, and only report.
- Most projects have no measure of how well they're documented.

### The Solution

- **Facts first.** Parameter names, throw conditions, declared and thrown exceptions and boolean checks are read from the code.
- **Your words are never overwritten.** Existing Javadoc keeps all its text; only missing tags (and a missing summary sentence) are added. A `//` comment above an undocumented method becomes its summary and stays in place.
- **Your code is never touched.** Only comment lines are written. Before any file is saved, the result is parsed again and compared with the original, comments ignored; if anything else would change, nothing is written.
- **Validation and coverage** catch drift and measure progress, with JSON and Markdown output and CI exit codes.

---

## Features

### Generation

- Javadoc for **classes, interfaces, enums, records, annotation types, constructors and methods**. Records get a `@param` per component.
- **Completes existing Javadoc**: adds missing `@param`, `@return` and `@throws` tags in their usual order, and a summary sentence where there is none.
- **Facts from the code**: `if (x == null) throw new IllegalArgumentException(...)` becomes `@throws IllegalArgumentException if {@code x == null}`; undeclared exceptions thrown in the body are documented too; `return a > b;` in a boolean method becomes `{@code true} if {@code a > b}, otherwise {@code false}`.
- **Summary from a comment**: a plain `//` or `/* */` comment directly above a declaration becomes the summary. Comments that look like code, `TODO`s or directives are ignored.
- Other descriptions are inferred from names and types (for example `userId` → "the unique identifier for the user").
- `@Override` methods without Javadoc inherit their documentation, as the `javadoc` tool does, so they are left alone. Local classes inside method bodies are skipped too.
- **Lossless writing**: formatting, blank lines, line endings (LF or CRLF) and other comments are kept exactly.

`generate` options:

| Option | What it does |
|---|---|
| `-i`, `--in-place` (or `--inplace`) | Write into the source files |
| `--dry-run` | Print a unified diff and write nothing |
| `-o`, `--output FILE` | Write a documented copy of one file |
| `--output-dir DIR` | Write a documented copy of a directory tree, mirroring its layout |
| `--backup` | With `--in-place`, keep a `.bak` copy of each changed file |
| `-e`, `--exclude PATTERN...` | Skip matching paths in a directory target |

Without `-i`, `-o`, `--output-dir` or `--dry-run`, the generated Javadoc is printed to the console.

### Validation Checks

Every declaration is checked. Only `ERROR` makes `validate` exit `1`.

| Check | Severity | Category |
|---|---|---|
| Missing Javadoc (class, interface, enum, record, method, constructor) | ERROR | `missing` |
| Parameter or record component not documented | ERROR | `signature` |
| `@param` for a parameter that doesn't exist | WARNING | `signature` |
| `@param` tags not in declaration order | INFO | `signature` |
| Non-void method without `@return` | ERROR | `returns` |
| `@return` on a void method | INFO | `returns` |
| Declared exception without `@throws` | WARNING | `exceptions` |
| Exception thrown in the body without `@throws` | WARNING | `exceptions` |
| Missing summary sentence | ERROR | `format` |
| Non-standard block tag | INFO | `format` |
| Placeholder text (`TODO`, `FIXME`, `XXX`, `HACK`, `TBD`, "Description of", "to be determined") | WARNING | `placeholder` |
| Summary shorter than 10 characters | INFO | `quality` |
| Two parameters with the same description | WARNING | `quality` |

Words quoted as code (`{@code TODO}`) are not placeholders. A comment holding `{@inheritDoc}` is only checked for format and placeholders.

`validate` options: `--format text|json|markdown` (or `--output-format`), `-e/--exclude`, and `--fail-on-todo` to also exit `1` while any placeholder text remains.

### Coverage Reporting

Coverage is `(documented methods + documented types) / (methods + types) × 100`, where methods include constructors. Directory scans skip test folders (`test`, `tests`) as PyCodeCommenter does, and every command skips build output (`target`, `build`, `out`, `.git`, `.idea` and similar).

| Option | What it does |
|---|---|
| `--strict` | Count Javadoc that still holds placeholder text as undocumented |
| `--fail-below N` | Exit `1` if coverage is below N percent |
| `--badge-output PATH` | Write a [shields.io endpoint badge](https://shields.io/badges/endpoint-badge) JSON file |
| `--format text\|json\|markdown` | Output format |

### Exit Codes

| Code | Meaning |
|---|---|
| `0` | Success |
| `1` | `validate` found errors (or placeholders with `--fail-on-todo`); `coverage` is below its threshold |
| `2` | Usage, configuration or I/O error |

---

## Library Usage

```java
import com.amosquety.javacodecommenter.JavaCodeCommenter;
import com.amosquety.javacodecommenter.model.CoverageReport;
import com.amosquety.javacodecommenter.model.ValidationReport;

import java.nio.file.Path;
import java.util.List;

public class Example {
    public static void main(String[] args) throws Exception {
        // Document source held in memory; nothing is written
        String documented = new JavaCodeCommenter()
                .fromString("class Greeter { String greet(String name) { return \"hi \" + name; } }")
                .getPatchedCode();

        // Preview, then write, the Javadoc for one file
        JavaCodeCommenter commenter = new JavaCodeCommenter().fromFile("src/main/java/com/example/Service.java");
        System.out.print(commenter.patch().unifiedDiff("Service.java"));
        commenter.generate(true);

        // Validate a whole tree and fail on errors
        List<Path> files = commenter.resolveJavaFiles(Path.of("src/main/java"), List.of("generated"));
        List<ValidationReport> reports = commenter.validateAll(files);
        commenter.printValidationReports(reports, "json");
        if (reports.stream().mapToLong(ValidationReport::getErrorCount).sum() > 0) {
            System.exit(1);
        }

        // Enforce a coverage threshold
        CoverageReport project = JavaCodeCommenter.projectCoverage(commenter.coverageAll(files, true));
        if (project.getCoveragePercentage() < 80.0) {
            System.exit(1);
        }
    }
}
```

---

## CI/CD Integration

### GitHub Actions

```yaml
# .github/workflows/javadoc.yml
name: Javadoc Check

on: [push, pull_request]

jobs:
  javadoc:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          java-version: '17'
          distribution: 'temurin'
      - name: Build JavaCodeCommenter
        run: |
          git clone --depth 1 https://github.com/AmosQuety/JavaCodeCommenter.git /tmp/jcc
          mvn -B -q -f /tmp/jcc/pom.xml package -DskipTests
      - run: java -jar /tmp/jcc/target/javacodecommenter-*[0-9].jar validate src/main/java
      - run: java -jar /tmp/jcc/target/javacodecommenter-*[0-9].jar coverage src/main/java --fail-below 80
```

### Pre-commit Hook

```yaml
# .pre-commit-config.yaml
repos:
  - repo: local
    hooks:
      - id: validate-javadoc
        name: Validate Javadoc
        entry: java -jar /path/to/javacodecommenter-1.0.0.jar validate
        language: system
        types: [java]
```

This project runs JavaCodeCommenter on its own source in CI: validation must pass and strict coverage must be 100%.

---

## Configuration

Create `.javacodecommenter.yaml` in your project root. It is found by searching upward from the directory you run the tool in; the first file found wins.

```yaml
exclude:
  - generated
  - "legacy/**"
coverage:
  threshold: 80
```

| Key | Effect |
|---|---|
| `exclude` | Default for every command's `--exclude`. A pattern matches a whole folder or file name (`generated`) or a glob over the relative path (`legacy/**`). |
| `coverage.threshold` | Default for `coverage --fail-below`. |

Options given on the command line win over the file.

---

## Frequently Asked Questions

**Does JavaCodeCommenter use AI?**
No. It uses [JavaParser](https://javaparser.org/), makes no network requests, and gives the same output for the same input.

**Does it overwrite my hand-written Javadoc?**
No. Existing text is kept; only missing tags and a missing summary sentence are added. Tags for parameters that no longer exist are reported by `validate`, not removed.

**Can it change my code?**
No. Only comment lines are inserted. Before writing, the result is parsed again and compared with the original with comments ignored, and the write is refused if they differ.

**How is it different from `javadoc -Xdoclint`?**
Doclint reports missing tags during a build. JavaCodeCommenter also writes the missing Javadoc, reads exception conditions from the code, measures coverage with a threshold, and has a library API.

---

## Known Limitations

- Fields and enum constants are not documented or counted yet.
- Type parameters (`@param <T>`) are not generated or checked.
- Descriptions the code can't state — what a parameter *means* — are inferred from names and types, so review them.
- A declaration that shares its line with other code (for example `class A { void run() {} }`) is skipped and reported in the run summary.

---

## Roadmap

- [x] Class-level Javadoc and constructors
- [x] Coverage threshold (`--fail-below`) and badge
- [x] Configuration file and exclusion patterns
- [x] Preserve human-written content when regenerating
- [ ] Field and enum-constant Javadoc
- [ ] Type-parameter (`@param <T>`) checks
- [ ] Interactive `review` command for filling gaps
- [ ] Publish to Maven Central; Maven and Gradle plugins
- [ ] IntelliJ and VS Code extensions
- [ ] HTML coverage report

---

## Creator

Built by **Nabasa Amos** (AmosQuety), author of the Python equivalent, [PyCodeCommenter](https://pypi.org/project/pycodecommenter/).

- **Portfolio**: [nabasa-amos.netlify.app](https://nabasa-amos.netlify.app)
- **GitHub**: [AmosQuety](https://github.com/AmosQuety)

---

## License

MIT License — see [LICENSE](LICENSE).

## Contributing

Contributions are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request. Changes are listed in [CHANGELOG.md](CHANGELOG.md).
