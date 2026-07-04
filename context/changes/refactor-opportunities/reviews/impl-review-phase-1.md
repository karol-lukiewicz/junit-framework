<!-- IMPL-REVIEW-REPORT -->
# Implementation Review: Domknięcie ścieżki regeneracji golden files konsoli (K5)

- **Plan**: context/changes/refactor-opportunities/plan.md
- **Scope**: Phase 1 of 3
- **Date**: 2026-07-04
- **Verdict**: NEEDS ATTENTION
- **Findings**: 0 critical, 4 warnings, 1 observation

## Verdicts

| Dimension | Verdict |
|-----------|---------|
| Plan Adherence | WARNING |
| Scope Discipline | PASS |
| Safety & Quality | WARNING |
| Architecture | PASS |
| Pattern Consistency | WARNING |
| Success Criteria | PASS |

All four planned changes exist and MATCH intent (verified against the commit diff and the reference `AssertLinesMatch`). Both sub-agents independently confirmed: OFF path byte-for-byte identical, no accidental CI trigger (`defaultValue=false`, no `fromEnvironment`), UTF-8+LF+trailing-newline write matches `.gitattributes`, build-parameter + forwarding follow the `dryRun` idiom exactly, and idempotence is guaranteed by the algorithm (0 failures across 2M fuzzed pairs). The warnings below are latent/transient, none reachable with the 132 fixtures committed today.

## Findings

### F1 — merge can emit a fixture longer than actual (voids the correctness invariant)

- **Severity**: ⚠️ WARNING
- **Impact**: 🔬 HIGH — the correctness guarantee is load-bearing for the whole feature; small fix but reason it through
- **Dimension**: Safety & Quality
- **Location**: platform-tests/src/test/java/org/junit/platform/console/GoldenFileRegenerator.java:110-119
- **Detail**: An unlimited non-terminal fast-forward marker whose *following* expected line already matches the current actual line consumes **zero** actual lines, yet the marker is still kept — so `merged.size() > actual.size()`. `assertLinesMatch` rejects that before any fast-forward walk via its size guard (`AssertLinesMatch.java:95`: `expectedSize > actualSize → fail`). Reproduced standalone: `merge(["caught: X", ">> STACKTRACE >>", "end"], ["caught: X", "end"]) → ["caught: X", ">> STACKTRACE >>", "end"]` (3 lines) which then fails `assertLinesMatch(merged, ["caught: X","end"])` with *"expected 3 lines, but only got 2"*. Regeneration would silently write a permanently-failing fixture and abort with a success-looking message. The 13-case test matrix never contains a zero-width fast-forwarded region, so invariant (h) passes while the guarantee it claims to prove is false in general. **Not reachable with today's fixtures** (a failing test always emits ≥1 stack-trace line, so `>> STACKTRACE >>` never consumes zero), but it directly contradicts the plan's unconditional correctness guarantee and the "expected longer than actual" edge the plan asked to verify.
- **Fix**: In the unlimited non-terminal branch, drop the marker instead of keeping it when it would consume zero actual lines (i.e. when the next expected line already matches the current actual line); guarantee ≥1 consumed line via a do-while. Add a test case for the empty fast-forwarded region to the matrix so invariant (h) actually exercises it.
  - Strength: Closes the only class of correctness-invariant violation the fuzzer found (18,874/2M cases, all this shape); keeps `merged.size() ≤ actual.size()`; preserves idempotence.
  - Tradeoff: A marker that matched zero lines this run is dropped from the regenerated fixture — correct for regeneration (output reflects current actual), and unreachable with real fixtures anyway.
  - Confidence: HIGH — reproduced the bug and the fix logic against the reference size-guard semantics.
  - Blind spot: None significant; will re-run the full matrix + module after the fix.
- **Decision**: FIXED — zero-width-marker guard (do-while ensures ≥1 consumed line, drop otherwise) + 4 new test cases (empty region, empty region at end, adjacent markers, standalone). Re-fuzzed 2M pairs against a faithful assertLinesMatch port: 0 correctness + 0 idempotence violations.

### F2 — `@since 6.1` should be `@since 6.2`

- **Severity**: ⚠️ WARNING
- **Impact**: 🏃 LOW — quick decision; fix is obvious and narrowly scoped
- **Dimension**: Pattern Consistency
- **Location**: platform-tests/src/test/java/org/junit/platform/console/GoldenFileRegenerator.java:49, GoldenFileRegeneratorTests.java:31
- **Detail**: `gradle.properties` has `version = 6.2.0-SNAPSHOT` and `apiBaselineVersion = 6.1.0` (already released). New classes on this branch should carry `@since 6.2`. Carrying a `@since` tag matches the directory convention (neighbors all have one); only the value is stale.
- **Fix**: Change both to `@since 6.2`.
- **Decision**: FIXED — both `@since 6.1` → `@since 6.2`.

### F3 — dangling reference to a not-yet-existing README

- **Severity**: ⚠️ WARNING
- **Impact**: 🏃 LOW — quick decision; resolves as Phase 2 lands
- **Dimension**: Plan Adherence
- **Location**: platform-tests/src/test/java/org/junit/platform/console/ConsoleDetailsTests.java:203, gradle/plugins/build-parameters/build.gradle.kts:79
- **Detail**: The `REGENERATE_RESULTS` javadoc, `writeGoldenFile` javadoc, and the build-parameter `description` (user-facing via `gradlew -q buildParameters`) all point to `platform-tests/src/test/resources/console/details/README.md`, which does not exist yet. It is the exact artifact Phase 2 creates.
- **Fix**: Accept as transient — Phase 2 (next) creates precisely this README, resolving all three pointers. No action needed now unless Phase 1 might ship independently.
- **Decision**: ACCEPTED — transient; Phase 2 creates the README.

### F4 — regeneration silently no-ops under Test Distribution / PTS

- **Severity**: ⚠️ WARNING
- **Impact**: 🔎 MEDIUM — real tradeoff; a "worked, wrote nothing" failure mode
- **Dimension**: Safety & Quality
- **Location**: platform-tests/src/test/java/org/junit/platform/console/ConsoleDetailsTests.java:266-270, platform-tests/platform-tests.gradle.kts:110-118
- **Detail**: The write target is relative to the test JVM working dir. Under Develocity Test Distribution the affected test runs on a remote executor whose working dir is a sandbox — the write lands there and never returns to the checkout, while the abort message reads as success. Additionally PTS (`predictiveTestSelection.enabled` default `true`) may skip `ConsoleDetailsTests` entirely and regenerate nothing. The plan's Phase 2 README contract already calls out Test Distribution (plan.md:220) but not PTS.
- **Fix**: Ensure the Phase 2 README instructs a plain local run with Test Distribution off **and** PTS off (e.g. `-Ptesting.testDistribution.enabled=false -Pjunit.develocity.predictiveTestSelection.enabled=false`). Optional follow-up: have the Test task disable both when `regenerateConsoleGoldenFiles` is set.
- **Decision**: DEFERRED TO PHASE 2 — README must cover Test Distribution off + PTS off. Carry into Phase 2 acceptance.

### F5 — `parseFastForwardLimit` treats a non-positive limit as unlimited (reference throws)

- **Severity**: 🔵 OBSERVATION
- **Impact**: 🏃 LOW — invalid input that already crashes today; near-zero reachability
- **Dimension**: Safety & Quality
- **Location**: platform-tests/src/test/java/org/junit/platform/console/GoldenFileRegenerator.java:164-171
- **Detail**: For a `>> 0 >>` / `>> -1 >>` marker, `parseFastForwardLimit` returns `Integer.MAX_VALUE` (treats as unlimited) whereas the reference `AssertLinesMatch.parseFastForwardLimit:213` throws a precondition violation. merge would preserve such a marker and the next `assertLinesMatch(merged, actual)` would then crash rather than pass. Only matters if a golden file ever contains a zero/negative numeric marker — none do, and such a fixture already crashes the normal test today (pre-existing, not introduced here).
- **Fix**: Optional — leave as-is (invalid input, unreachable), or note the divergence in a code comment. No behavior change needed for valid fixtures.
- **Decision**: SKIPPED — invalid input, unreachable with valid fixtures.
