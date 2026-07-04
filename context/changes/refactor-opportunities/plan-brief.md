# Domknięcie regeneracji golden files konsoli (K5) — Plan Brief

> Full plan: `context/changes/refactor-opportunities/plan.md`
> Research: `context/changes/refactor-opportunities/research.md`

## What & Why

Z trzech opportunity zbadanych w research realizujemy **K5**: kompletny tryb regeneracji golden files
w `ConsoleDetailsTests`. Dziś każda zamierzona zmiana wyjścia konsoli oznacza ręczną edycję 20–50 plików
fixtur (historycznie commity po 32/48 plików) — mechanizm bootstrapu (`writeResultOut`, 2017) nigdy nie
został dokończony o ścieżkę „update". Cel dodatkowy: zgłoszenie zmiany upstream do JUnit jako kontrybucji.

## Starting Point

132 golden files porównywane przez `assertLinesMatch` z wbudowaną tolerancją (linie-regexy dla czasów,
markery fast-forward dla stacktrace'ów). Property `writeResultOut` zapisuje do temp wyłącznie **brakujące**
fixtury; mismatch = ręczna poprawka. Testy przechodzą na 3 OS w CI, końce linii znormalizowane.

## Desired End State

Kontrybutor zmieniający wyjście konsoli uruchamia jedną komendę Gradle z flagą, niezgodne fixtury zostają
nadpisane w `src/test/resources` **z zachowaniem markerów tolerancji**, robi review `git diff` i commituje.
Bez flagi — zachowanie identyczne jak dziś. Zmiana zgłoszona upstream jako issue z działającym dowodem.

## Key Decisions Made

| Decision | Choice | Why (1 sentence) | Source |
| --- | --- | --- | --- |
| Zakres | Tylko K5 | Cel = merge upstream; K5 ma najniższe ryzyko (test-infra) i najwyższe szanse akceptacji | Plan |
| K1 (dedup forwardingu) | Odroczone | Udokumentowany headwind upstream: PR #1789 odchylił współdzielony notifier, #5202 utrwala status quo | Plan (badanie sesji) |
| K2 (dispatcher) | Odrzucone | Rozstrzygnięte Open Questions: OTR już thread-safe, brak dowodu bólu ekosystemowego | Plan (badanie sesji) |
| Bug-fix 2 listenerów | Osobna zmiana | Realny bug (precedens #1524→#1529), ale to fix, nie refaktor — własne issue upstream | Plan |
| Mechanizm | Rozszerzenie `writeResultOut` + docs | Najmniejszy diff dopełniający narzędzie maintainera; bez taska Gradle i bez snapshot-tests | Plan |
| Kształt regeneracji | Match-preserving merge | Naiwny overwrite niszczy regexy czasów i markery stacktrace — fixtury by flakowały | Plan (odkrycie w kodzie) |
| Szerokość | Console-only, helper o reużywalnym API | Małe PR = szanse merge'a; drzwi dla fixtur JSON (json-reporters) otwarte | Plan |
| Proces upstream | Fork najpierw, potem issue + PR | Konkretny, mały, działający dowód = najłatwiejsze „tak" core teamu | Plan |

## Scope

**In scope:** tryb regeneracji w `ConsoleDetailsTests` + helper merge z testami, typowany build parameter
(idiom `testing.dryRun`) + forwarding w `platform-tests.gradle.kts`, README przy fixturach + javadoc,
draft i zgłoszenie issue upstream.

**Out of scope:** K1, K2, bug-fix listenerów, snapshot-tests, task Gradle, zmiany formatów/XSD,
generalizacja na inne populacje fixtur.

## Architecture / Approach

Czysta infrastruktura testowa w `platform-tests`. Serce: package-private helper merge'ujący linie starej
fixtury z faktycznym wyjściem semantyką `assertLinesMatch` (equals → regex → fast-forward), idempotentny,
o API wolnym od typów konsolowych. `Runner` w `ConsoleDetailsTests` dostaje drugą system property: przy
mismatch merge + nadpisanie w źródłach + abort testu (bieg nigdy nie „przechodzi" na świeżo zapisanym pliku).

## Phases at a Glance

| Phase | What it delivers | Key risk |
| --- | --- | --- |
| 1. Tryb regeneracji | Match-preserving merge + property + wiring CLI | Poprawność merge'a przy fast-forward markerach |
| 2. Dokumentacja | README przy fixturach + javadoc | Minimalne |
| 3. Upstream | Issue z dowodem; PR po akceptacji | Core team może odmówić (koszt ograniczony — zmiana użyteczna na forku) |

**Prerequisites:** brak twardych; przed PR — zgoda pracodawcy na CLA.
**Estimated effort:** ~1–2 sesje na fazy 1–2; faza 3 zależna od responsu upstream.

## Open Risks & Assumptions

- Working directory testów = katalog projektu platform-tests (dowód w kodzie `:107`) — warunek zapisu do źródeł.
- Propagacja do JVM testów zweryfikowana (plan review 2026-07-04): brak jakiegokolwiek forwardingu `-D`
  w konwencjach — rozwiązane przez typowany build parameter wzorem `testing.dryRun`.
- 9 lat bez narzędzia może znaczyć, że maintainerzy nie czują bólu — issue-first jest tanim testem tej tezy.

## Success Criteria (Summary)

- Bez property: 132 fixtury zielone, zachowanie identyczne z dzisiejszym.
- Z property: rundtrip bez zmian = zero diffu; celowa zmiana = diff tylko w dotkniętych fixturach,
  markery tolerancji zachowane.
- Issue upstream zgłoszone z działającą implementacją jako dowodem.
