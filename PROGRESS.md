# Progress

Last updated: 2026-12-21

## Now
1.1.0 is released on GitHub (jar attached) but not yet visible on Maven Central. Findings from a first Quarkus dry run are written up in `FUTURE_WORK.md`; no code changed.

## Next
1. Press Publish on the `javacodecommenter 1.1.0` deployment in the Central Portal, then check that https://repo1.maven.org/maven2/io/github/amosquety/javacodecommenter/1.1.0/ resolves.
2. Fix the `fullName` description bug in `ParamDescriptionInferrer` ("the name of the full" should be "the full name").
3. Decide how to handle filler text ("the string value") and one-word summaries, then plan 1.2.0.
4. Update the README: install from Central or the GitHub release, the `javacc` alias, stale roadmap and CI example.

## Done recently
- 2026-12-21: compared the tool with PyCodeCommenter; dry-ran it on a Quarkus package (parses fine, wording issues found); wrote `FUTURE_WORK.md`.
- 2026-12-21: v1.1.0 tagged and released on GitHub.

## Open questions / blockers
- Whether the Central Portal deployment validated or failed is unknown; it has to be checked in the Portal.
- Whether private members should get Javadoc by default is undecided.

## Context to remember
- `autoPublish` is `false` in `pom.xml`, so releases wait for a manual Publish in the Central Portal.
- Maven cannot reach Central through the work proxy, so local builds need a network that can; the CLI jar is `javacodecommenter-<version>-all.jar`.
- `javacc` is a shell alias for `java -jar ~/tools/javacodecommenter-1.1.0-all.jar`, not an installed program; do not `apt install javacc`.
