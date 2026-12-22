# Progress

Last updated: 2026-12-21

## Now
1.1.0 is live on Maven Central and GitHub. Findings from a first Quarkus dry run are written up in `FUTURE_WORK.md`; no code changed.

## Next
1. Handle signature changes in `generate`: rename, remove and reorder stale `@param`, carry descriptions over on a rename, drop `@return` on `void`, catch leftover `@throws`. Details at the top of `FUTURE_WORK.md`.
2. Fix the `fullName` description bug in `ParamDescriptionInferrer` ("the name of the full" should be "the full name").
3. Decide how to handle filler text ("the string value") and one-word summaries, then plan 1.2.0.
4. Update the README: install from Central or the GitHub release, the `javacc` alias, stale roadmap and CI example.

## Done recently
- 2026-12-21: compared the tool with PyCodeCommenter; dry-ran it on a Quarkus package (parses fine, wording issues found); wrote `FUTURE_WORK.md`.
- 2026-12-21: v1.1.0 tagged, released on GitHub and published to Maven Central (the `-all` jar resolves from Central).

## Open questions / blockers
- Whether private members should get Javadoc by default is undecided.

## Context to remember
- `autoPublish` is `false` in `pom.xml`, so releases wait for a manual Publish in the Central Portal.
- On the work proxy Maven could not download some plugins, so a local build may need another network; the CLI jar is `javacodecommenter-<version>-all.jar`.
- `javacc` is a shell alias for `java -jar ~/tools/javacodecommenter-1.1.0-all.jar`, not an installed program; do not `apt install javacc`.
