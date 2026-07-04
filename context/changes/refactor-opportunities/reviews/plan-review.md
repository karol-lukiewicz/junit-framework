<!-- PLAN-REVIEW-REPORT -->
# Plan Review: Domknięcie ścieżki regeneracji golden files konsoli (K5)

- **Plan**: context/changes/refactor-opportunities/plan.md
- **Mode**: Deep
- **Date**: 2026-07-04
- **Verdict**: SOUND (all findings triaged and fixed same session)
- **Findings**: 0 critical, 2 warnings, 2 observations

## Verdicts

| Dimension | Verdict |
|-----------|---------|
| End-State Alignment | PASS |
| Lean Execution | PASS |
| Architectural Fitness | WARNING → fixed (F2) |
| Blind Spots | WARNING → fixed (F1, F3) |
| Plan Completeness | PASS (F4 observation fixed) |

## Grounding

6/6 paths ✓ (132 fixtures confirmed), 5/5 symbols at exact cited lines ✓, brief↔plan ✓, Progress section contract valid ✓.

Deep verification (sub-agent, all confirmed): test workingDir = Gradle default = platform-tests project dir, never overridden; no `-D` forwarding exists anywhere in build conventions; `writeResultOut` referenced only in ConsoleDetailsTests.java; no competing regeneration pattern in the repo; ConsoleDetailsTests is the only resource-file `assertLinesMatch` consumer; CONTRIBUTING.md claims (issue-first :8-10, `Issue: #NNN` :29-36, CLA line :45-50) accurate; fixtures use only unbounded `>> ... >>` markers.

## Findings

### F1 — Missing core invariant: merged output must itself pass assertLinesMatch

- **Severity**: ⚠️ WARNING
- **Impact**: 🏃 LOW — quick decision; fix is obvious and narrowly scoped
- **Dimension**: Blind Spots
- **Location**: Critical Implementation Details + Phase 1, Changes 1–2
- **Detail**: Helper contract required determinism + idempotence but not `assertLinesMatch(merge(expected, actual), actual)` passing — a deterministic, idempotent merge can still write a fixture that fails the next run; neither unit-test list (a)–(g) nor roundtrip zero-diff catches it. Verified `AssertLinesMatch.java` internals add sharp edges: regex/equals tried before fast-forward detection; unbounded FF may skip zero lines and doesn't consume the resync line; numeric FF skips exactly N without verifying the landing line; expected longer than actual fails immediately.
- **Fix**: Add the invariant as a required helper guarantee + test case (h) across the whole case matrix; reference AssertLinesMatch.java implementation, not just javadoc.
- **Decision**: FIXED (invariant added to Critical Implementation Details and helper contract; test case (h) added; References updated)

### F2 — Proposed Gradle forwarding snippet breaks repo build idiom (and config cache)

- **Severity**: ⚠️ WARNING
- **Impact**: 🔎 MEDIUM — real tradeoff; pause to reason through it
- **Dimension**: Architectural Fitness
- **Location**: Critical Implementation Details ("Propagacja property przez Gradle") + Phase 1, Change 4
- **Detail**: Plan's snippet `System.getProperty(key)?.let { systemProperty(key, it) }` reads a JVM property at configuration time — not configuration-cache-safe. Repo has no raw `-D` pass-through anywhere; its idiom for user-toggled test behavior is typed build parameters (`testing.dryRun` → `systemProperty`, junitbuild.testing-conventions.gradle.kts:133, declared gradle/plugins/build-parameters/build.gradle.kts:74-77).
- **Fix A**: `providers.systemProperty` conditional forwarding in platform-tests.gradle.kts — minimal, config-cache-safe.
- **Fix B**: Typed build parameter following the testing.dryRun pattern — repo idiom, wider diff (touches build-parameters plugin).
- **Decision**: FIXED via Fix B (new boolean parameter e.g. `testing.regenerateConsoleGoldenFiles`, mapped to the regeneration system property in platform-tests.gradle.kts; `writeResultOut` stays IDE/legacy since regenerate mode also covers missing files; plan-brief synced)

### F3 — Regeneration silently incompatible with Develocity Test Distribution

- **Severity**: ℹ️ OBSERVATION
- **Impact**: 🏃 LOW — quick decision; fix is obvious and narrowly scoped
- **Dimension**: Blind Spots
- **Location**: Phase 2 — README
- **Detail**: testing-conventions:90-104 can run tests on remote Develocity executors (off by default locally); there workingDir is a sandbox and regenerated files are silently lost. src/test/resources is a declared task input (platform-tests.gradle.kts:116-117), so regeneration dirties the task for the next run (harmless).
- **Fix**: Note in Phase 2 README contract: regeneration requires a plain local run (no Test Distribution).
- **Decision**: FIXED (note added to Phase 2 README contract)

### F4 — Branch strategy for the upstream PR unstated

- **Severity**: ℹ️ OBSERVATION
- **Impact**: 🏃 LOW — quick decision; fix is obvious and narrowly scoped
- **Dimension**: Plan Completeness
- **Location**: Implementation Approach + Phase 3, Change 2
- **Detail**: Current branch (kl/10x-architect) carries context/ planning-doc commits; without an explicit clean-branch requirement the upstream PR would drag internal planning docs into junit-team's review.
- **Fix**: State that phases 1–2 land on a dedicated clean branch cut from upstream main; context/ work stays on the working branch.
- **Decision**: FIXED (requirement added to Implementation Approach)

## Triage Summary

- Fixed: F1, F2 (Fix B), F3, F4 (4)
- Skipped/Accepted/Dismissed: none
- Verdict after fixes: SOUND

## Re-review (2026-07-04, second pass)

Full re-read of the revised plan plus verification of the new citations added by the F2 fix — `testing.dryRun` declaration (`gradle/plugins/build-parameters/build.gradle.kts:~72-77`) and consumption (`junitbuild.testing-conventions.gradle.kts:133`) both confirmed against source. All five dimensions PASS; all first-round fixes read consistently in context. One finding:

### R1 — Stale wording left over from the build-parameter switch

- **Severity**: ℹ️ OBSERVATION
- **Impact**: 🏃 LOW
- **Dimension**: Plan Completeness
- **Location**: "What We're NOT Doing" + Performance Considerations
- **Detail**: (1) "teraz tylko property + docs" predated the build-parameter scope, and the excluded Gradle *task* shares the example name with the new *parameter*; (2) "inputem taska tylko gdy ustawiona" — in the dryRun idiom the property is always set (stable default false), so it's an unconditional task input; conclusion unaffected.
- **Fix**: Two one-line rewordings clarifying scope wording and the always-input mechanics.
- **Decision**: FIXED

**Verdict after re-review: SOUND** — safe to hand to /10x-implement.
