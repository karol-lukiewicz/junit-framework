# Review follow-ups — refactor-opportunities

Queued from `reviews/impl-review-phase-1.md` triage (2026-07-04).

## For Phase 2 (README)

- **F4 — Test Distribution / PTS caveat.** The regeneration README MUST tell contributors to run a
  plain **local** build with both Develocity Test Distribution **and** Predictive Test Selection
  disabled, otherwise regeneration silently no-ops (remote sandbox working dir) or is skipped (PTS
  deselects `ConsoleDetailsTests`). Concretely:
  `./gradlew :platform-tests:test --tests "*ConsoleDetailsTests*" -Ptesting.regenerateConsoleGoldenFiles=true -Ptesting.testDistribution.enabled=false -Pjunit.develocity.predictiveTestSelection.enabled=false`
  The plan's Phase 2 contract (plan.md:218-220) already covers Test Distribution; PTS is the addition.
- **F3 — dangling README reference** resolves automatically once the README lands (javadoc in
  `ConsoleDetailsTests.java:203` + build-parameter description reference it).
