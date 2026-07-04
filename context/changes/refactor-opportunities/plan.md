# Domknięcie ścieżki regeneracji golden files konsoli (K5) — Implementation Plan

## Overview

Realizujemy opportunity **K5** z rankingu `research.md`: rozszerzenie istniejącego mechanizmu `writeResultOut`
w `ConsoleDetailsTests` o pełny, jawny tryb regeneracji golden files (flow approval-testowy: regeneruj →
review diff → commit), udokumentowanie workflow i wyniesienie zmiany upstream jako issue + PR — z działającą
implementacją na forku jako dowodem.

Decyzja zakresu zapadła w sesji planowania 2026-07-04 na bazie rozstrzygniętych Open Questions
(patrz `research.md`, sekcja Open Questions): cel = kontrybucja upstream, a K5 ma najniższe ryzyko
(wyłącznie infrastruktura testowa) i najwyższe prawdopodobieństwo merge'a (maintainerzy sami płacą podatek
fixtur — historycznie commity po 20–48 ręcznie edytowanych plików; mechanizm rozszerza narzędzie zbudowane
przez maintainera w 2017).

## Current State Analysis

- `ConsoleDetailsTests` (`platform-tests/src/test/java/org/junit/platform/console/ConsoleDetailsTests.java`)
  to matryca `@TestFactory` (metoda testowa × `Details` × `Theme`) uruchamiająca realny `ConsoleLauncher`
  i porównująca stdout ze 132 golden files w `platform-tests/src/test/resources/console/details/{basic,fail,report,skip}/`.
- Porównanie przez `assertLinesMatch` (`ConsoleDetailsTests.java:224`) — fixtury zawierają linie-regexy
  (`Test run finished after [\d]+ ms`) i markery fast-forward (`>> STACKTRACE >>`), więc tolerancja na
  zmienność (czasy, stacktrace'y zależne od środowiska) jest wbudowana.
- Mechanizm regeneracji jest **częściowy**: system property
  `org.junit.platform.console.ConsoleDetailsTests.writeResultOut` (`ConsoleDetailsTests.java:206-213`)
  zapisuje wyjście do katalogu temp **tylko dla brakujących** plików i abortuje test. Mismatch z istniejącym
  golden file = ręczna edycja. Brak taska, brak README, brak trybu „update".
- Golden file jest rozwiązywany z **classpathu** (`toUri`, `:228-240`), ale working directory testów to katalog
  projektu `platform-tests` — dowód: `new File("src/test/resources/console/details")` jako source hint (`:107`).
  Ścieżka zapisu do źródeł jest więc osiągalna jako `src/test/resources/<dirName>/<outName>`.
- Końce linii zneutralizowane (`.gitattributes` `* text eol=lf` + split po `\R`); testy przechodzą na 3 OS w CI.

## Desired End State

Kontrybutor, który zamierza zmienić wyjście konsoli, uruchamia jedną komendę Gradle z jedną flagą,
a wszystkie niezgodne golden files zostają nadpisane w `src/test/resources/console/details/**` w sposób
**zachowujący markery tolerancji** — po czym robi review `git diff` i commituje. Uruchomienie bez flagi
zachowuje się identycznie jak dziś. Zmiana jest zgłoszona upstream jako issue z linkiem do działającej
implementacji.

Weryfikacja końcowa: rundtrip „regeneruj bez zmiany kodu produkcyjnego → zero diffu w git" oraz demo
„celowa zmiana wyjścia → diff ograniczony do dotkniętych fixtur, linie-regexy i markery nietknięte".

### Key Discoveries:

- **Naiwny overwrite jest destrukcyjny** (ustalenie tej sesji, nieobecne w research.md): literalna regeneracja
  z faktycznego wyjścia zniszczyłaby linie-regexy (zapisany literalny czas „after 13 ms" nie przejdzie
  następnego biegu) i markery fast-forward (literalne stacktrace'y łamią się między środowiskami/JDK).
  Regeneracja musi być **match-preserving**: linia oczekiwana, która nadal pasuje (literalnie lub jako regex),
  zostaje; wymieniane są tylko linie realnie zmienione. To prawdopodobnie powód, dla którego narzędzia nie
  dokończono przez 9 lat — i sedno tej zmiany.
- Semantyka dopasowania do odwzorowania to udokumentowany kontrakt `Assertions.assertLinesMatch`
  (equals → regex `String.matches` → fast-forward `>> … >>` z opcjonalnym limitem liczbowym).
- Testy abortowane (`TestAbortedException`) nie failują builda — tryb regeneracji może abortować każdy
  zregenerowany test i cały bieg pozostaje zielony, co daje wygodną regenerację bulk (wzorzec już użyty
  w istniejącym `writeResultOut`, `ConsoleDetailsTests.java:211-212`).
- System property musi dotrzeć do JVM testów — zweryfikowane (plan review 2026-07-04): żaden forwarding
  `-D` nie istnieje w konwencjach. Idiom repo dla przełączników testowych to typowany build parameter
  (`buildParameters.testing.dryRun` → `systemProperty`, `junitbuild.testing-conventions.gradle.kts:133`);
  parametr czyni property inputem taska → cache miss → testy realnie się wykonają.
- Upstream: PR wymaga wcześniejszego issue zaakceptowanego przez core team (`CONTRIBUTING.md:6-10`),
  commitów z `Issue: #NNN` (`:29-34`) i linii CLA w opisie PR (`:45-49`).

## What We're NOT Doing

- **K1** (deduplikacja rdzenia forwardingu) — odroczone; dla celu kontrybucyjnego ma udokumentowany headwind
  (PR #1789: odchylenie współdzielonego notifiera; #5202: inwestycja w testy ręcznego forwardingu).
- **K2** (serializujący dispatcher) — odrzucone na podstawie rozstrzygniętych Open Questions: ścieżka OTR już
  jest thread-safe (`DefaultDocumentWriter.append` synchronized), brak dowodu bólu ekosystemowego.
- **Bug-fix dwóch nie-thread-safe listenerów** (`VerboseTreePrintingListener`, `UniqueIdTrackingListener`) —
  rekomendowany jako **osobna zmiana** z własnym issue upstream (precedens naprawy in-place: #1524 → PR #1529).
- Migracja na bibliotekę snapshot-tests — przepisanie działającego setupu 132 fixtur, najgorsze szanse merge'a.
- Task Gradle typu `regenerateConsoleGoldenFiles` — możliwy follow-up PR; teraz tylko build parameter +
  property + docs (parametr o podobnej nazwie z Fazy 1 to przełącznik, nie task).
- Jakiekolwiek zmiany formatów wyjściowych, XSD (świadomy kontrakt zewnętrzny) i kodu produkcyjnego.
- Generalizacja regeneracji na inne populacje fixtur (np. przyszłe raporty JSON) — helper ma mieć **kształt
  reużywalny** (API bez typów konsolowych), ale jedynym konsumentem w tej zmianie jest `ConsoleDetailsTests`.

## Implementation Approach

Trzy fazy: (1) mechanizm match-preserving regeneracji z własnymi testami jednostkowymi, (2) dokumentacja
workflow przy fixturach, (3) proces upstream (issue z dowodem, potem PR). Kod i dokumentacja deliverables
po angielsku (cel: upstream). Fazy 1–2 to osobne, niezależnie odwracalne commity na forku — na **dedykowanej
czystej gałęzi odciętej od upstream main**, bez żadnych artefaktów `context/` (te zostają na bieżącej gałęzi
roboczej `kl/10x-architect`); inaczej PR zaciągnąłby wewnętrzne dokumenty planistyczne do review junit-team.
Faza 3 przekuwa je w kontrybucję.

## Critical Implementation Details

**Merge match-preserving.** Algorytm scalania idzie równolegle po liniach oczekiwanych i faktycznych tą samą
logiką co `assertLinesMatch`: equals → zachowaj linię oczekiwaną; regex-match → zachowaj linię oczekiwaną
(to ratuje `[\d]+ ms`); marker fast-forward → zachowaj marker i przeskocz faktyczne linie aż do ponownego
zsynchronizowania (linia oczekiwana po markerze pasuje do bieżącej faktycznej); brak dopasowania → weź linię
faktyczną i próbuj ponownie zsynchronizować. Wymagane własności: **poprawność** —
`assertLinesMatch(merged, actual)` przechodzi (bez tego regeneracja może zapisać fixturę failującą następny
bieg, czego nie wykryje ani rundtrip zero-diff, ani idempotencja) — oraz **idempotencja** (druga regeneracja
na tym samym wyjściu = zero zmian). Dla regionów niedających się zsynchronizować dopuszczalny fallback:
literalne linie faktyczne (reviewer poprawia markery na diffie) — byle deterministycznie i idempotentnie.

Semantyka referencyjna to **implementacja** `AssertLinesMatch` (junit-jupiter-api), nie sam javadoc —
istotne kanty: equals/regex próbowane **przed** detekcją markera fast-forward; nieograniczony fast-forward
może pominąć zero linii i **nie konsumuje** linii resynchronizacji; marker z limitem liczbowym pomija
dokładnie N linii bez weryfikacji lądowania; expected dłuższe niż actual = natychmiastowy fail.

**Zapis do źródeł, nie na classpath.** Cel zapisu to `src/test/resources/<dirName>/<outName>` względem working
directory testu (katalog projektu platform-tests — dowód: `ConsoleDetailsTests.java:107`). Zapis w UTF-8
z `\n` (repo wymusza LF przez `.gitattributes`). Po nadpisaniu test abortuje z komunikatem wskazującym plik —
nigdy nie przechodzi „na zielono" na świeżo zapisanym pliku w tym samym biegu.

**Propagacja property przez Gradle.** Zweryfikowane: `-D` z CLI nie dociera do JVM testów — żaden forwarding
nie istnieje, bez zmiany w buildzie workflow działa tylko z IDE. Rozwiązanie w idiomie repo: typowany build
parameter wzorem `testing.dryRun` (deklaracja: `gradle/plugins/build-parameters/build.gradle.kts:74-77`,
konsumpcja: `systemProperty(...)` w `junitbuild.testing-conventions.gradle.kts:133`) mapowany w
`platform-tests.gradle.kts` na system property regeneracji. Uwaga configuration cache: nie czytać
`System.getProperty` w fazie konfiguracji.

## Phase 1: Tryb match-preserving regeneracji

### Overview

Rdzeń zmiany: helper scalający + nowy tryb w `Runner` + wiring property, z testami jednostkowymi samego
mechanizmu.

### Changes Required:

#### 1. Helper scalania golden files

**File**: nowa klasa w `platform-tests/src/test/java/org/junit/platform/console/` (nazwa w gestii
implementera, np. `GoldenFileRegenerator`)

**Intent**: Czysta, testowalna logika match-preserving merge — serce zmiany, niezależne od uruchamiania
konsoli.

**Contract**: package-private klasa o API wolnym od typów konsolowych (kształt reużywalny):
`List<String> merge(List<String> expectedLines, List<String> actualLines)` + pomocnicze `boolean matches(...)`
odwzorowujące semantykę `assertLinesMatch` (equals / regex / fast-forward `>> … >>` z limitem i bez).
Gwarancje: poprawność (wynik merge przechodzi `assertLinesMatch` wobec faktycznych linii), deterministyczność
i idempotencja (patrz Critical Implementation Details).

#### 2. Testy jednostkowe helpera

**File**: nowa klasa testowa obok helpera (np. `GoldenFileRegeneratorTests`)

**Intent**: Przypiąć własności merge'a zanim zostanie wpięty w `Runner`.

**Contract**: przypadki minimum: (a) pełna zgodność → wynik identyczny z expected; (b) linia-regex nadal
pasująca → zachowana w formie regexowej; (c) zmieniona linia literalna → zastąpiona faktyczną; (d) marker
fast-forward z pasującym ogonem → zachowany; (e) dodane/usunięte linie na końcu i w środku; (f) idempotencja
(merge(merge(e,a),a) == merge(e,a)); (g) plik pusty / faktyczne wyjście puste; (h) inwariant poprawności:
dla **całej** macierzy przypadków `Assertions.assertLinesMatch(merge(e,a), a)` przechodzi (wywołane wprost
w teście).

#### 3. Tryb regeneracji w `Runner`

**File**: `platform-tests/src/test/java/org/junit/platform/console/ConsoleDetailsTests.java`

**Intent**: Nowa system property (konwencja nazewnicza jak istniejąca, np.
`org.junit.platform.console.ConsoleDetailsTests.regenerateResults`) włączająca tryb: przy mismatch — merge
i nadpisanie fixtury w `src/test/resources`, abort testu z komunikatem; przy braku pliku — zapis nowej fixtury
bezpośrednio do źródeł (dopełnienie ścieżki bootstrap). Istniejąca property `writeResultOut` pozostaje
nietknięta.

**Contract**: z property off zachowanie bajt-w-bajt identyczne z obecnym (`assertLinesMatch` na `:224`);
z property on żaden test nie kończy się „passed" po zapisie pliku w tym samym biegu (abort). Zapis wyłącznie
gdy merged != istniejąca zawartość (rundtrip bez zmian = zero I/O, zero diffu).

#### 4. Build parameter i forwarding w buildzie

**File**: `gradle/plugins/build-parameters/build.gradle.kts` + `platform-tests/platform-tests.gradle.kts`

**Intent**: Umożliwić workflow z CLI w idiomie repo: nowy typowany parametr boolean (np.
`testing.regenerateConsoleGoldenFiles`, default false) wzorem `testing.dryRun`, mapowany w
`platform-tests.gradle.kts` na system property regeneracji. Wywołanie:
`./gradlew :platform-tests:test --tests "*ConsoleDetailsTests*" -Ptesting.<param>=true`.

**Contract**: brak wpływu na build, gdy parametr nieustawiony; zero odczytów `System.getProperty` w fazie
konfiguracji (configuration cache). Istniejąca `writeResultOut` bez forwardingu — pozostaje ścieżką IDE/legacy;
tryb regeneracji pokrywa też brakujące pliki, więc z CLI wystarcza nowy parametr.

### Success Criteria:

#### Automated Verification:

- Testy helpera przechodzą: `./gradlew :platform-tests:test --tests "*GoldenFileRegenerator*"`
- Pełne `ConsoleDetailsTests` zielone bez property: `./gradlew :platform-tests:test --tests "org.junit.platform.console.ConsoleDetailsTests"`
- Rundtrip zero-diff: bieg z property regeneracji na niezmienionym kodzie → `git status --porcelain platform-tests/src/test/resources/console/details` puste
- Cały moduł zielony: `./gradlew :platform-tests:test`

#### Manual Verification:

- Demo celowej zmiany: tymczasowo zmienić wyjście konsoli (np. drobny tekst w printerze), zregenerować,
  obejrzeć diff — tylko dotknięte fixtury zmienione, linie `[\d]+ ms` i markery `>> STACKTRACE >>` zachowane;
  revert zmiany i fixtur
- Regeneracja działa z CLI (nie tylko z IDE)

**Implementation Note**: Po ukończeniu fazy i przejściu weryfikacji automatycznej zatrzymaj się na
potwierdzenie manualnego demo przez człowieka przed przejściem do fazy 2.

---

## Phase 2: Dokumentacja workflow

### Overview

Utrwalenie workflow tak, żeby kontrybutor bez kontekstu umiał zregenerować fixtury.

### Changes Required:

#### 1. README przy fixturach

**File**: `platform-tests/src/test/resources/console/details/README.md` (nowy, po angielsku)

**Intent**: Opis: czym są fixtury (matryca metoda × Details × Theme), mechanizm tolerancji
(`assertLinesMatch`: regexy, fast-forward), tryb regeneracji z dokładną komendą Gradle (build parameter
`-Ptesting.<param>=true`; legacy `writeResultOut` jako ścieżka IDE), flow regeneruj → review diff → commit,
wskazówki review (na co uważać: zniszczone markery).

**Contract**: samowystarczalny — bez odsyłania do kodu testu; jedna komenda copy-paste. Zawiera notę:
regeneracja wymaga zwykłego lokalnego biegu (bez Develocity Test Distribution — na zdalnym executorze
workingDir to sandbox i zapisy giną bez błędu; lokalnie distribution jest domyślnie wyłączone).

#### 2. Javadoc klasy testowej

**File**: `platform-tests/src/test/java/org/junit/platform/console/ConsoleDetailsTests.java`

**Intent**: Krótki javadoc klasy wskazujący README i obie properties (dziś klasa ma tylko `@since 1.0`).

**Contract**: zmiana wyłącznie komentarzowa.

### Success Criteria:

#### Automated Verification:

- Build przechodzi (formatowanie/licencje): `./gradlew :platform-tests:check -x test` (lub pełny `check`)

#### Manual Verification:

- Test świeżego oka: wykonanie regeneracji wyłącznie według README, bez zaglądania do kodu

---

## Phase 3: Kontrybucja upstream

### Overview

Przekucie działającej zmiany w issue + (po akceptacji) PR, zgodnie z procesem issue-first.

### Changes Required:

#### 1. Draft issue

**File**: `context/changes/refactor-opportunities/upstream-issue.md` (nowy, po angielsku)

**Intent**: Tekst issue dla `junit-team/junit-framework`: problem (ręczna edycja fixtur przy zamierzonych
zmianach wyjścia — dowody: commity `8f92c8b19` 32 pliki, `e4789f3a1` 48, `33c89c3dc` 20, `291b5427b` 22),
proponowane rozwiązanie (dopełnienie istniejącego `writeResultOut` z `04422e32d`, 2017, o match-preserving
regenerate), zero wpływu na CI/runtime, link do implementacji na forku jako dowód wykonalności.

**Contract**: gotowy do wklejenia; nie zgłaszamy bez review i zgody użytkownika (akcja zewnętrzna).

#### 2. Zgłoszenie issue i (warunkowo) PR

**File**: brak zmian w repo (akcje na GitHubie + ewentualny rebase commitów)

**Intent**: Po akceptacji tekstu przez użytkownika: otwarcie issue (`gh`); po akceptacji core teamu:
uporządkowanie commitów faz 1–2 (`Issue: #NNN` w stopce), PR z linią CLA
(„I hereby agree to the terms of the JUnit Contributor License Agreement.").

**Contract**: kryterium sukcesu planu = dobrze uargumentowane zgłoszenie; decyzja o merge'u jest zewnętrzna.
Prerekwizyt CLA: zgoda pracodawcy na kontrybucję (do potwierdzenia przez użytkownika przed PR).

### Success Criteria:

#### Automated Verification:

- Plik draftu istnieje: `test -f context/changes/refactor-opportunities/upstream-issue.md`

#### Manual Verification:

- Użytkownik zaakceptował tekst issue
- Issue zgłoszone upstream (numer odnotowany w change.md)
- (Warunkowo, po akceptacji core teamu) PR otwarty zgodnie z CONTRIBUTING.md

---

## Testing Strategy

### Unit Tests:

- Helper merge'a: pełna macierz przypadków z Changes Required 1.2 (regexy, fast-forward, idempotencja,
  brzegi puste)

### Integration Tests:

- Istniejące 132 fixtury `ConsoleDetailsTests` jako test regresji trybu domyślnego (property off)
- Rundtrip zero-diff jako test integracyjny trybu regeneracji

### Manual Testing Steps:

1. `./gradlew :platform-tests:test --tests "org.junit.platform.console.ConsoleDetailsTests"` — zielone
2. Bieg z property regeneracji bez zmian kodu → `git status` czysty
3. Celowa zmiana tekstu w printerze konsoli → regeneracja → inspekcja diffu (markery zachowane) → revert

## Performance Considerations

Brak wpływu: tryb regeneracji nie działa w CI ani w normalnym buildzie. W idiomie dryRun property jest
inputem taska zawsze (stabilny default false = brak wpływu na cache; zmiana wartości parametru wymusza
realny bieg testów — dokładnie to, czego regeneracja potrzebuje).

## Migration Notes

Nie dotyczy — zero zmian produkcyjnych i zero zmian zachowania przy wyłączonej property. Pojedynczy revert
cofa całość.

## References

- Research: `context/changes/refactor-opportunities/research.md` (K5: linie 271–311, ranking #2: 339–354,
  rozstrzygnięte Open Questions)
- Mechanizm obecny: `platform-tests/src/test/java/org/junit/platform/console/ConsoleDetailsTests.java:197-240`
- Semantyka dopasowania: implementacja `junit-jupiter-api/src/main/java/org/junit/jupiter/api/AssertLinesMatch.java`
  (javadoc `Assertions.assertLinesMatch` jako wstęp)
- Proces upstream: `CONTRIBUTING.md:6-49`
- Kontekst json-reporters (reużywalny kształt helpera): `context/changes/json-reporters/research.md` (§6, Q4)

## Progress

> Convention: `- [ ]` pending, `- [x]` done. Append ` — <commit sha>` when a step lands. Do not rename step titles.

### Phase 1: Tryb match-preserving regeneracji

#### Automated

- [x] 1.1 Testy helpera przechodzą (`*GoldenFileRegenerator*`) — 33af08d01
- [x] 1.2 Pełne ConsoleDetailsTests zielone bez property — 33af08d01
- [x] 1.3 Rundtrip zero-diff z property regeneracji — 33af08d01
- [x] 1.4 Cały moduł platform-tests zielony — 33af08d01

#### Manual

- [x] 1.5 Demo celowej zmiany: diff ograniczony, markery zachowane, revert wykonany — 33af08d01
- [x] 1.6 Regeneracja działa z CLI — 33af08d01

### Phase 2: Dokumentacja workflow

#### Automated

- [ ] 2.1 Build/check przechodzi po zmianach dokumentacyjnych

#### Manual

- [ ] 2.2 Test świeżego oka: regeneracja wyłącznie według README

### Phase 3: Kontrybucja upstream

#### Automated

- [ ] 3.1 Draft `upstream-issue.md` istnieje

#### Manual

- [ ] 3.2 Tekst issue zaakceptowany przez użytkownika
- [ ] 3.3 Issue zgłoszone upstream (numer w change.md)
- [ ] 3.4 (Warunkowo) PR otwarty po akceptacji core teamu
