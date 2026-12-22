# Future Work

Findings not yet acted on. Each item says what was seen, so it can be picked up without re-deriving it. Nothing here is a commitment; the order is a suggestion.

## Start here: signature changes (first item)

Checked on 2026-12-22 with 1.1.0 on a small sample (`generate -i`, then `validate`). After a method signature changes, `generate` adds the tags the new signature needs (a new or renamed `@param`, a new `@return`, a new `@throws`) and keeps existing text. It does not clean up what the change left behind. This is the gap the outside reviewer's comment in `docs/feedback.md` points to ("safely merge signature updates").

1. **Rename `@param` safely.** On a renamed parameter, the old `@param` stays with its description and a new `@param` gets a guessed one ("the name of the new"). Rename the tag and carry the old description over.
2. **Remove stale `@param`.** A tag for a removed parameter stays. `validate` flags it as a warning; `generate` should remove it.
3. **Reorder `@param`.** Tags out of declaration order are only reported (info). `generate` should reorder them.
4. **Drop `@return` when a method becomes `void`.** Only reported (info) today.
5. **Catch and remove a leftover `@throws`.** When an exception is removed from the `throws` clause, the old `@throws` stays and `validate` does not report it at all. Add the check, then remove it in `generate`. Take care with unchecked exceptions, which are documented without being declared.

Keep the lossless patching and same-code check; consider putting these edits behind a flag (for example `--fix-stale`) at first.

## Generated text quality

Seen on 2026-12-21 in a `generate --dry-run` over a real Quarkus audit package (15 files: records, static factories, CDI beans with `@Inject` and `@Transactional`). The tool parsed all of it; the issues are in the wording it wrote.

1. **Wrong parameter description.** `fullName` became "the name of the full". The suffix rule in `ParamDescriptionInferrer` splits it as "name of" + "full". It should read "the full name".
2. **Filler that repeats the type.** Plain `String` parameters (`username`, `roleCode`, `errorMessage`) became "the string value". This states nothing and counts as documented in `coverage` without `--strict`. It also goes against "gaps are marked, not guessed"; consider leaving a `TODO(javacodecommenter)` instead. PyCodeCommenter does the same ("float value."), so any change should be made in both.
3. **One-word summaries from the method name.** `added`, `changed`, `removed`, `none`, `write`, `all`, `of`, `success`, `failure`, `perform` became "Added.", "Changed.", and so on. They pass `validate` but add nothing. Consider marking a summary that only restates the method name as a gap.
4. **Awkward grammar.** `save(AuditEvent event)` became "Saves for the given event." (`JavadocGenerator`, the "for the given ..." clause).
5. **Noise on private members.** `private Foo() {}` became "Creates a new {@code Foo}.", and private methods were documented too. Consider a visibility option (for example `--min-visibility`); package-private needs a decision.
6. **Comment above new Javadoc.** A `//` comment above an undocumented method is kept and the new Javadoc repeats it. This is by design (`review` offers to remove the comment) but looks untidy in a diff.

## Known limitations (from the README)

- Fields and enum constants are not documented or counted. This matters for Panache entities with public fields.
- Type parameters (`@param <T>`) are not generated or checked.
- A declaration that shares its line with other code is skipped.
- Kotlin and Scala sources are not read.

## Release and documentation

- Maven Central: `pom.xml` sets `autoPublish` to `false`, so each release waits in the Central Portal until someone presses Publish. 1.1.0 was published there on 2026-12-21 and `javacodecommenter-1.1.0-all.jar` is served from Central. Remember the manual Publish step for every release, or consider `autoPublish` once releases are trusted.
- README still says "Once a version is on Maven Central", lists "Publish to Maven Central" as open in the roadmap, and only explains building from source. Now that 1.1.0 is on Central, add a section on installing the CLI jar from Central or the GitHub release, and the `javacc` alias, and tick the roadmap item.
- The README's CI example builds from a git clone; switch it to download the released jar from Central.
- Name clash: `javacc` is also the Java Compiler Compiler in apt. The README alias is fine, but the install section should say not to `apt install javacc`.

## Not verified yet

- A real run on a Quarkus project beyond one dry run: `generate --in-place --backup` then `validate`, to confirm the code is untouched and the result compiles.
- Which two of the 15 files in that dry run produced no change (likely enums or already documented).
- Maven and Gradle plugins and IDE extensions (already on the roadmap).
