---
date: 2026-07-04T14:04:15+0200
researcher: Karol Łukiewicz (z Claude Code)
git_commit: 09eb249b46bc7c0c65a80aa99bd7e5c363796baf
branch: kl/10x-architect
repository: junit-framework
topic: "Co trzeba zrobić, żeby dodać dwa nowe reportery JSON: minimalny (liczniki run/failed/skipped/successful) oraz odpowiednik legacy XML w JSON"
tags: [research, codebase, platform-reporting, platform-launcher, platform-console, listeners, json, reporting]
status: complete
last_updated: 2026-07-04
last_updated_by: Karol Łukiewicz (z Claude Code)
---

# Research: Dodanie dwóch reporterów JSON (summary + odpowiednik legacy XML)

**Date**: 2026-07-04T14:04:15+0200
**Researcher**: Karol Łukiewicz (z Claude Code)
**Git Commit**: `09eb249b46bc7c0c65a80aa99bd7e5c363796baf`
**Branch**: `kl/10x-architect`
**Repository**: junit-framework

## Research Question

Co trzeba zrobić, żeby dodać do JUnit dwa nowe reportery, oba emitujące JSON:
(1) **reporter minimalny** — tylko liczby testów: uruchomione, nieudane, pominięte (ignored/skipped), udane;
(2) **reporter pełny** — działający niemal jak standardowy reporter (legacy XML), ale zwracający JSON zamiast XML.
Podstawa: `context/map/*.md`, `context/changes/reporter-analysis/research.md`,
`context/changes/refactor-opportunities/research.md` + weryfikacja w kodzie.

## Summary

Oba reportery to **nowe implementacje `TestExecutionListener`** — istniejącego, stabilnego szwu (STABLE 1.0).
**Nie trzeba dotykać żadnej z ryzykownych stref repo-mapy** (łańcuch wrapperów launchera, silniki, współbieżność) —
zmiana jest czysto addytywna na końcu łańcucha zdarzeń, dokładnie tam, gdzie siedzą `SummaryGeneratingListener`,
`LegacyXmlReportGeneratingListener` i `OpenTestReportGeneratingListener`.

Najważniejsze ustalenia:

1. **W całym projekcie nie ma żadnej biblioteki JSON dostępnej dla kodu produkcyjnego** (grep + katalog wersji —
   zero trafień; Jackson istnieje tylko w pluginach buildowych). Platforma ma politykę zero zależności runtime
   (jedyny wyjątek: `opentest4j`; precedens bundlowania = shadow+relocate `open-test-reporting-events`).
   Realistyczna ścieżka: **ręcznie napisany, mały emiter JSON** (analogicznie XML pisany jest gołym JDK
   `XMLStreamWriter`), ewentualnie shadowana biblioteka wg istniejącego wzorca.
2. **Reporter #1 jest niemal darmowy w warstwie danych**: wszystkie liczniki już istnieją w publicznym
   `TestExecutionSummary` (MAINTAINED 1.0) wypełnianym przez `SummaryGeneratingListener`. Rozszerzanie tej klasy jest
   jawnie odradzane w javadocu — właściwy wzorzec to **kompozycja** (własny listener delegujący callbacki do
   wewnętrznego `SummaryGeneratingListener`, serializacja w `testPlanExecutionFinished`).
3. **Reporter #2 to klon tria legacy XML**: `Listener` + kontener stanu (`XmlReportData` — CHM-y na wyniki, powody
   skip, znaczniki czasu, report entries) + writer. Zachowuje się per-root: plik `TEST-<engine>.xml` pisany, gdy
   kończy się korzeń silnika. Pułapki semantyczne do odwzorowania: `executionSkipped` **nie kaskaduje** na potomków,
   ABORTED jest zwijane do skipped-z-powodem, FAILED dzieli się na failure (AssertionError) vs error, czasy trwania
   trzeba mierzyć samemu (callbacki nie niosą duration).
4. **Rejestracja — trzy gotowe wzorce**: programowa (`launcher.registerTestExecutionListeners`), SPI
   (`META-INF/services` + `provides` w module-info + property `…enabled` domyślnie off — wzór OTR) i konsolowa
   (`--reports-dir` → `ExecuteTestsCommand` + `ConsoleTestExecutor`). Katalog wyjściowy pobiera się nowocześnie przez
   `testPlan.getOutputDirectoryCreator().getRootDirectory()` (uwaga: `getOutputDirectoryProvider()` jest
   deprecated-for-removal).
5. **Bramki przejdziemy tanio**: zmiana addytywna przechodzi Roseau (baseline 6.1.0) bez konfiguracji; golden files
   konsoli (132) nie są dotknięte, bo listener pisze pliki, nie stdout; ArchUnit wymusza `@API` na klasach
   publicznych, `@NullMarked` w `package-info.java`, zakaz stdout/java.util.logging/generic exceptions.
6. **Proces upstream**: CONTRIBUTING.md wymaga najpierw issue zaakceptowanego przez core team — jeśli celem jest
   kontrybucja do JUnit, a nie fork/własny artefakt, to pierwszy krok w ogóle nie jest kodowy.

Szacunkowy kształt zmiany: reporter #1 ≈ 1 nowa klasa + wspólny `JsonWriter` + testy + wiring; reporter #2 ≈ 2–3 nowe
klasy (listener + stan + writer) + testy + wiring. Zero modyfikacji istniejących klas produkcyjnych poza
`module-info.java`, plikiem services i (opcjonalnie) dwoma klasami konsoli.

---

## Detailed Findings

### 1. Gdzie żyją takie reportery i jak wygląda ich anatomia

Nowe reportery naturalnie trafiają do modułu **`junit-platform-reporting`** (tam mieszkają oba reportery plikowe;
`SummaryGeneratingListener` żyje w launcherze, ale nie pisze plików). Hipotetyczny pakiet
`org.junit.platform.reporting.json` wymaga:

- `exports org.junit.platform.reporting.json;` w `junit-platform-reporting/src/main/java/module-info.java`
  (istniejące exports `:28-30`); przy auto-rejestracji dopisanie klasy do klauzuli
  `provides org.junit.platform.launcher.TestExecutionListener with …` (`:32-33`).
- `package-info.java` z `@NullMarked` (wzór: `open/xml/package-info.java:15-18`) — wymuszane przez ArchUnit
  (`ArchUnitTests.java:122-141`).
- Adnotacji `@API` na każdej publicznej klasie — wymuszane przez ArchUnit (`ArchUnitTests.java:79-87`). Precedensy
  statusów: `SummaryGeneratingListener` MAINTAINED 1.0 (`SummaryGeneratingListener.java:40`), legacy XML STABLE 1.7
  (`LegacyXmlReportGeneratingListener.java:47`), OTR MAINTAINED 1.13.3 (`OpenTestReportGeneratingListener.java:104`).
  Nowa klasa startuje jako **EXPERIMENTAL** (konwencja apiguardian; por. nowsze klucze `LauncherConstants:250,296`).
- Moduł już ma `requires transitive org.junit.platform.launcher` (`module-info.java:24`) — API listenerów dostępne
  bez zmian grafu zależności.

**Dwa style konstruktorów** (do wyboru wg sposobu rejestracji):

| Styl | Wzorzec | Dowód |
|---|---|---|
| Programowy/konsolowy | `public …(Path reportsDir, PrintWriter out)` + pakietowy overload z `Clock` „for tests only"; błędy IO drukowane do `PrintWriter`, nigdy nie rzucane | `LegacyXmlReportGeneratingListener.java:56,61,134-137` |
| ServiceLoader | publiczny no-arg (`@SuppressWarnings("unused") // Used via ServiceLoader`) + pakietowy `(Path)` do testów; samokonfiguracja w `testPlanExecutionStarted` z `testPlan.getConfigurationParameters()`; **opt-in** przez property, domyślnie `false` | `OpenTestReportGeneratingListener.java:118-130,172-174` |

**Katalog wyjściowy — nowoczesna ścieżka**: `testPlan.getOutputDirectoryCreator().getRootDirectory()`
(`OpenTestReportGeneratingListener.java:137`, plik rozwiązywany `:163`). `TestPlan.getOutputDirectoryCreator()` jest
`@API(MAINTAINED, since="1.14")` (`TestPlan.java:309-312`); **pułapka**: starszy `getOutputDirectoryProvider()` to
`@Deprecated(forRemoval=true)` (`TestPlan.java:296-301`). Katalog konfigurowalny przez
`junit.platform.reporting.output.dir` (`LauncherConstants.java:211`, placeholder `{uniqueNumber}` `:225`); konsola
mapuje `--reports-dir` na tę property (`ConsoleTestExecutor.java:160-161`).

### 2. Reporter #1 — minimalny JSON summary (run/failed/skipped/successful)

**Wszystkie potrzebne dane już istnieją** w publicznym interfejsie `TestExecutionSummary`
(`@API(MAINTAINED, since="1.0")`, `TestExecutionSummary.java:28`): 12 liczników (`:53-114` — containers/tests ×
found/started/skipped/aborted/succeeded/failed), `getTimeStarted/Finished` (`:34-39`), `getTotalFailureCount` (`:48`),
`getFailures()` z `Failure{getTestIdentifier,getException}` (`:162-182`). Wypełnia go `SummaryGeneratingListener`:

- started: `executionStarted` z podziałem `isContainer()/isTest()` (`SummaryGeneratingListener.java:103-111`);
- succeeded/aborted/failed: switch na `testExecutionResult.getStatus()` w `executionFinished` (`:114-151`);
- skipped: `executionSkipped` — **uwaga, zdarzenie przychodzi tylko dla wierzchołka pominiętego poddrzewa**;
  potomków trzeba doliczyć przez `testPlan.getDescendants(...)` (`:87-100`). Naiwny licznik **zaniży** liczbę
  pominiętych.
- testy dynamiczne dochodzą przez `dynamicTestRegistered` (`:76-84`).

**Kształt implementacji**: javadoc `SummaryGeneratingListener` jawnie odradza dziedziczenie
(`SummaryGeneratingListener.java:32-35`), a `MutableTestExecutionSummary` jest pakietowe
(`MutableTestExecutionSummary.java:38`) — więc **kompozycja**: nowy listener trzyma wewnętrzny
`SummaryGeneratingListener`, forwarduje do niego callbacki i w `testPlanExecutionFinished` serializuje
`getSummary()` do pliku JSON (albo prowadzi 4 własne liczniki `AtomicLong` — wzór thread-safety:
`MutableTestExecutionSummary.java:48-64`; test współbieżny z 250 wątkami: `SummaryGenerationTests.java:227-246`).

Mapowanie na wymagane pola: `run` = testsStartedCount (lub Started−Skipped, zależnie od definicji), `failed` =
testsFailedCount (+ decyzja: czy aborted liczyć osobno), `ignored` = testsSkippedCount (+aborted, jeśli wzorem
legacy XML), `successful` = testsSucceededCount. To decyzja planistyczna, nie techniczna.

### 3. Reporter #2 — JSON-owy odpowiednik legacy XML

Szablon = trio `legacy/xml`: `LegacyXmlReportGeneratingListener` + `XmlReportData` (stan) + `XmlReportWriter` (emisja).

**Cykl życia i trigger zapisu (per-root, nie per-plan)**:

- `testPlanExecutionStarted`: eager utworzenie katalogu raportów (`LegacyXmlReportGeneratingListener.java:74-79`).
- Akumulacja: `markStarted/markFinished` zapisują `clock.instant()` do map (`XmlReportData.java:67-72,91-95`) —
  **callbacki nie niosą czasu trwania, trzeba go mierzyć samemu** (wstrzykiwalny `Clock` dla testowalności:
  `LegacyXmlReportGeneratingListener.java:61`, `XmlReportData.java:50-53`).
- `executionFinished`/`executionSkipped` na **korzeniu** (`getParentIdObject().isEmpty()`, `:130-132`) → zapis pliku
  `TEST-<pierwszy-segment-UniqueId>.xml` per silnik (`:109-124`). Analogicznie JSON: `TEST-junit-jupiter.json` itp.
- `testPlanExecutionFinished`: zerowanie stanu (`:84`).

**Semantyka do wiernego odwzorowania** (to jest realna treść „prawie jak standardowy reporter"):

| Reguła | Dowód |
|---|---|
| Stan w `ConcurrentHashMap`ach kluczowanych `TestIdentifier` (wyniki, powody skip, instanty, report entries) | `XmlReportData.java:41-45` |
| Skip **kaskadowany ręcznie** przy zapisie: ancestor-walk, prefiks „parent was skipped: " | `XmlReportData.java:87-106,119-132` |
| ABORTED → reprezentowane jak skipped-z-powodem (stacktrace jako powód) | `XmlReportData.java:73-76` |
| FAILED dzieli się na FAILURE (`AssertionError`) vs ERROR (reszta) | `XmlReportWriter.java:447-462` |
| Do raportu wchodzą testy + **bezdzietne kontenery** | `XmlReportWriter.java:111-113` |
| Atrybuty suite: name, tests/skipped/failures/errors, time, hostname, timestamp | `XmlReportWriter.java:166-184` |
| `ReportEntry` foldowane do system-out/err; klucze `stdout`/`stderr` ekstrahowane osobno | `XmlReportWriter.java:283-311`; klucze: `LauncherConstants.java:89,95` |
| Błędy IO połykane i drukowane do `PrintWriter`, nie rzucane | `LegacyXmlReportGeneratingListener.java:121-123,134-137` |

**Ostrzeżenie środowiskowe**: eksperymentalny tryb `junit.platform.execution.memory.cleanup.enabled`
(`LauncherConstants.java:274-297`) usuwa zakończone testy z `TestPlan` w trakcie biegu i wprost deklaruje, że „psuje
niektóre istniejące implementacje TestExecutionListener" — dotyczy to ancestor/descendant-walków reportera #2
wykonywanych przy zapisie per-root.

### 4. JSON: ograniczenie zależności i opcje serializacji

- **Zero JSON-a w produkcie**: grep `json` po wszystkich `*/src/main/java` trafia tylko stałe `MediaType`
  w jupiter-api i wzmiankę w javadocu (`ClasspathResourceSelector.java:40`); zero w `documentation/` (`.adoc`).
  JSON-owe raportowanie nigdy nie było w tym repo dokumentowane.
- **Katalog wersji nie ma biblioteki JSON do shipowania**: `gradle/libs.versions.toml` deklaruje Jacksona (`:8`)
  tylko jako `jackson-dataformat-yaml`/`jackson-module-kotlin` (`:39-40`) używane wyłącznie w pluginach buildowych
  (`gradle/plugins/antora`, `backward-compatibility`, `code-generator`); `jackson-databind` pojawia się jedynie
  wewnątrz plugina Roseau (`junitbuild.backward-compatibility.gradle.kts:28`).
- **Polityka zależności**: moduły platformy mają zero zewnętrznych zależności runtime poza `opentest4j`
  (`junit-platform-engine.gradle.kts:10`; apiguardian/jspecify są `compileOnlyApi` —
  `junit-platform-commons.gradle.kts:13-14`, `junit-platform-launcher.gradle.kts:10-13`).
- **Precedens bundlowania** (gdyby jednak biblioteka): `shadowed(libs.openTestReporting.events)` + `relocate(...)`
  do `org.junit.platform.reporting.shadow.…` + `--add-modules/--add-reads` w `compileJava`
  (`junit-platform-reporting.gradle.kts:20,30-45`; mechanika `junitbuild.shadow-conventions.gradle.kts:6,15-27,39,51-53`).
  Do tego licencja do META-INF i wykluczenie `**/shadow/**` z jacoco (`codeCoverageClassesJar`).
- **Rekomendowany kierunek faktograficzny** (bez decyzji): legacy XML pisany jest gołym JDK `XMLStreamWriter`
  (`XmlReportWriter.java:56-58,130-131`) — symetryczny ruch to mały, ręczny emiter JSON (escaping + wcięcia),
  współdzielony przez oba reportery. JDK nie ma wbudowanego API JSON, więc alternatywą jest tylko shadow.

### 5. Rejestracja i wiring — trzy ścieżki (niewykluczające się)

1. **Programowa**: `launcher.registerTestExecutionListeners(...)` — tak konsola rejestruje swoje listenery
   (`ConsoleTestExecutor.java:192-197`).
2. **SPI (auto-rejestracja)**: wpis w
   `junit-platform-reporting/src/main/resources/META-INF/services/org.junit.platform.launcher.TestExecutionListener`
   (dziś jedna linia: OTR) + `provides` w module-info (`:32-33`) + **property bramkująca domyślnie off**
   (wzór: `junit.platform.reporting.open.xml.enabled`, `OpenTestReportGeneratingListener.java:107,130,172-174`;
   analogicznie `UniqueIdTrackingListener.java:104,147`). Launcher deklaruje `uses` (`module-info.java:44`)
   i pozwala deaktywować wzorcem `junit.platform.execution.listeners.deactivate` (`LauncherConstants.java:142`).
   Proponowane klucze w tej konwencji: `junit.platform.reporting.json.summary.enabled` /
   `junit.platform.reporting.json.enabled`.
3. **Konsolowa** (opcjonalna ekspozycja CLI): opcja `--reports-dir` żyje w inner-klasie `ReportingOptions`
   (`ExecuteTestsCommand.java:94,105-110`; **nie** w pakiecie `options/`), listener tworzony w
   `createXmlWritingListener` i rejestrowany w `registerListeners` (`ConsoleTestExecutor.java:229-231,196`).
   Nowa opcja (np. `--reports-format=json` albo osobny katalog) dotyka: `ExecuteTestsCommand` (pole+getter+sygnatura
   `execute`), `ConsoleTestExecutor` (fabryka+rejestracja, sygnatury `execute/executeTests/launchTests`
   `:94,126,156`) oraz testy parsowania (`ExecuteTestsCommandTests.java:100-106`,
   `CommandLineOptionsParsingTests.java:355-356`). **Help konsoli nie jest snapshotowany** — asercje to substringi
   (`ConsoleLauncherTests.java:37-41,77`), więc nowa opcja nie łamie żadnych fixtur.

### 6. Testy — gdzie i jak

- **Dom testów**: `platform-tests/src/test/java/org/junit/platform/reporting/…` — moduł reporting ma w `src/test`
  tylko README-drogowskaz (potwierdzone; pułapka nawigacyjna z repo-map §2). Wiring:
  `testImplementation(testFixtures(projects.junitPlatformReporting))` (`platform-tests.gradle.kts:59`).
- **Harness dla reportera #2** (wzór legacy XML, `LegacyXmlReportGeneratingListenerTests.java:426-441`):
  `DemoHierarchicalTestEngine` + `createLauncher(engine)` (`LauncherFactoryForTestingPurposesOnly`) +
  `registerTestExecutionListeners` + `@TempDir`; wstrzykiwany `Clock` do deterministycznych czasów (`:202-238`).
  Do edge-case'ów: bezpośrednie wywołania callbacków na fake `TestPlan.from(...)` z `TestDescriptorStub`
  (`:366-424`). Asercje wyjścia: dziś jOOX + XSD Jenkinsa — **w platform-tests nie ma żadnej biblioteki asercji
  JSON** (jOOX/XmlUnit są XML-owe); trzeba albo dodać zależność testową, albo asertować tekstowo/`assertLinesMatch`.
- **Harness dla reportera #1** (wzór `SummaryGenerationTests.java`): czysto bezpośrednie wywołania callbacków na
  syntetycznych `TestIdentifier`ach (`:248-264`), plus **test współbieżny do zreplikowania**: `@RepeatedTest(10)`,
  250 wątków przez `ConcurrencyTestingUtils.executeConcurrently` (`:227-246`).
- **Uwaga na `testWoodstox`**: task filtruje `**/org/junit/platform/reporting/**` i wpina się w `check`
  (`platform-tests.gradle.kts:123-133`) — testy JSON w tym pakiecie zostaną przez niego przemielone drugi raz
  (nieszkodliwe, ale warto wiedzieć).
- Golden files konsoli (132 × `console/details/**`): testują wyłącznie stdout subkomendy `execute`
  (`ConsoleDetailsTests.java:89,197-225`) — reporter piszący pliki ich **nie dotyka** (precedens: auto-rejestrowany
  OTR też ich nie zmienia).

### 7. Bramki jakości i proces

- **Roseau (kompatybilność binarna)**: baseline `6.1.0` (`gradle.properties:4`); `--fail-on-bc` reaguje tylko na
  zmiany łamiące — **dodanie nowych klas/pakietów przechodzi bez konfiguracji** (`RoseauDiff.kt:72-95`;
  `accepted-breaking-changes.csv` nadal nie istnieje — spójne z ustaleniem refactor-opportunities).
- **ArchUnit** (`ArchUnitTests.java`): `@API` na publicznych typach (`:79-87`), `@NullMarked` per pakiet
  (`:122-141`), zakaz `System.out/err` poza whitelistą (`:198-211` — dlatego wzorzec `PrintWriter` w konstruktorze!),
  zakaz `java.util.logging` (`:184-188` — używać `LoggerFactory` platformy), zakaz generic exceptions (`:191-196`),
  brak cykli pakietowych (`:150-181`).
- **Pokrycie**: bramka agregatu `jacocoRootCoverageVerification` 0.90 — nowe klasy z dedykowanymi testami tylko jej
  pomagają (ustalone wcześniej w refactor-opportunities).
- **Dokumentacja**: sekcja w
  `documentation/modules/ROOT/pages/advanced-topics/junit-platform-reporting.adoc` (dziś: „two flavors" XML `:3-6`,
  output dir `:11-28`, OTR `:30-58`, legacy `:165+`) + atrybut AsciiDoc-owy dla linku do klasy + bullet w
  `documentation/modules/ROOT/partials/release-notes/release-notes-<wersja>.adoc` (szablon `:41-44`).
- **Proces upstream**: CONTRIBUTING.md (`:6-9`) — przed kodem issue zgłoszony i przydzielony przez core team;
  commity referencjonują issue (`Issue: #999`, `:29-34`). Kontakt merytoryczny wg mapy kontrybutorów: reporting =
  Marc Philipp (backup: Christoph Läubrich).

---

## Co konkretnie trzeba zrobić — checklisty

### Wspólne (raz)

1. (Upstream) issue + akceptacja core teamu — albo decyzja, że budujemy we własnym forku/artefakcie.
2. Mały emiter JSON (escaping, zagnieżdżanie) — package-private util w `org.junit.platform.reporting.json`;
   brak biblioteki JSON w produkcie, JDK nie ma API JSON.
3. `package-info.java` z `@NullMarked`; `exports org.junit.platform.reporting.json;` w module-info.
4. Decyzje planistyczne: kształt schematu JSON obu raportów; definicja „run" (started vs started−skipped);
   klasyfikacja ABORTED (osobno vs do skipped, wzorem XML); nazewnictwo plików (`TEST-<engine>.json`?
   `junit-summary.json`?); rejestracja SPI-opt-in vs tylko konsolowa/programowa.

### Reporter #1 — JSON summary

1. Klasa `…reporting.json.JsonSummaryReportGeneratingListener` (`@API(EXPERIMENTAL)`), komponująca
   `SummaryGeneratingListener` (nie dziedzicząca — javadoc odradza); zapis w `testPlanExecutionFinished`
   do `getOutputDirectoryCreator().getRootDirectory()`.
2. Rejestracja: wpis do META-INF/services + `provides` + property `…json.summary.enabled` (default off) —
   albo tylko programowa/konsolowa.
3. Testy w `platform-tests` wg wzoru `SummaryGenerationTests` (w tym test 250-wątkowy) + test zawartości pliku.
4. Docs + release notes.

### Reporter #2 — JSON odpowiednik legacy XML

1. Trio: `JsonReportGeneratingListener` + `JsonReportData` (CHM-y: wyniki, skip-reasons, instanty, report entries,
   wstrzykiwalny `Clock`) + `JsonReportWriter`; zapis per-root (`TEST-<engine>.json`), katalog tworzony eagerly
   w `testPlanExecutionStarted`.
2. Odwzorowanie semantyki XML: kaskada skip przez ancestor-walk, ABORTED→skipped-z-powodem, FAILED→failure/error,
   testy+bezdzietne kontenery, fold ReportEntry (stdout/stderr osobno), błędy IO do `PrintWriter`.
3. Konstruktor `(Path, PrintWriter)` + pakietowy z `Clock`; opcjonalnie wariant SPI-opt-in.
4. (Opcjonalnie) ekspozycja w konsoli: opcja w `ReportingOptions` + fabryka w `ConsoleTestExecutor` + testy parsowania.
5. Testy wg wzoru `LegacyXmlReportGeneratingListenerTests` (DemoHierarchicalTestEngine + `@TempDir` + fixed/incrementing
   Clock); decyzja o sposobie asercji JSON (brak biblioteki w platform-tests).
6. Docs + release notes.

---

## Code References

Szablony listenerów:

- `junit-platform-launcher/src/main/java/org/junit/platform/launcher/listeners/SummaryGeneratingListener.java:32-35,76-151` — liczniki per callback; odradzane dziedziczenie
- `junit-platform-launcher/src/main/java/org/junit/platform/launcher/listeners/TestExecutionSummary.java:28-182` — publiczne API liczników (dane reportera #1)
- `junit-platform-launcher/src/main/java/org/junit/platform/launcher/listeners/MutableTestExecutionSummary.java:38,48-64` — pakietowa implementacja; wzorzec thread-safety
- `junit-platform-reporting/src/main/java/org/junit/platform/reporting/legacy/xml/LegacyXmlReportGeneratingListener.java:47,56-61,74-79,104-137` — szablon reportera #2
- `junit-platform-reporting/src/main/java/org/junit/platform/reporting/legacy/xml/XmlReportData.java:41-45,63-106,119-132` — kontener stanu; kaskada skip; ABORTED
- `junit-platform-reporting/src/main/java/org/junit/platform/reporting/legacy/xml/XmlReportWriter.java:56-58,111-113,166-184,283-311,447-462` — emisja; failure/error; system-out/err
- `junit-platform-reporting/src/main/java/org/junit/platform/reporting/open/xml/OpenTestReportGeneratingListener.java:104-174` — wzorzec SPI + opt-in property + OutputDirectoryCreator

Wiring i konfiguracja:

- `junit-platform-reporting/src/main/java/module-info.java:24,28-33` — exports/provides
- `junit-platform-reporting/src/main/resources/META-INF/services/org.junit.platform.launcher.TestExecutionListener` — rejestracja SPI
- `junit-platform-launcher/src/main/java/module-info.java:44-47` — `uses` + provides (UniqueIdTrackingListener)
- `junit-platform-launcher/src/main/java/org/junit/platform/launcher/LauncherConstants.java:89,95,142,211,225,274-297` — klucze konfiguracyjne
- `junit-platform-launcher/src/main/java/org/junit/platform/launcher/TestPlan.java:296-312` — OutputDirectoryCreator (nowe) vs Provider (deprecated)
- `junit-platform-console/src/main/java/org/junit/platform/console/command/ExecuteTestsCommand.java:94-110` — opcja `--reports-dir`
- `junit-platform-console/src/main/java/org/junit/platform/console/command/ConsoleTestExecutor.java:160-161,192-197,229-231` — rejestracja listenerów konsoli

Build i bramki:

- `junit-platform-reporting/junit-platform-reporting.gradle.kts:20,30-45` — precedens shadow+relocate
- `gradle/libs.versions.toml:8,39-40` — Jackson tylko YAML/Kotlin, build-only
- `platform-tests/platform-tests.gradle.kts:52-59,123-133` — wiring testów; task testWoodstox
- `platform-tooling-support-tests/src/archUnit/java/platform/tooling/support/tests/ArchUnitTests.java:74-211` — bramki architektoniczne
- `gradle/plugins/backward-compatibility/src/main/kotlin/junitbuild/compatibility/roseau/RoseauDiff.kt:72-95` — addytywne zmiany przechodzą
- `documentation/modules/ROOT/pages/advanced-topics/junit-platform-reporting.adoc:3-58,165+` — miejsce na dokumentację
- `CONTRIBUTING.md:6-9,29-34` — proces issue-first

Testy-wzorce:

- `platform-tests/src/test/java/org/junit/platform/reporting/legacy/xml/LegacyXmlReportGeneratingListenerTests.java:202-238,366-441`
- `platform-tests/src/test/java/org/junit/platform/reporting/open/xml/OpenTestReportGeneratingListenerTests.java:96,381-404`
- `platform-tests/src/test/java/org/junit/platform/launcher/listeners/SummaryGenerationTests.java:227-276`

## Architecture Insights

1. **Dodanie reportera nie dotyka żadnej strefy 🔴 z repo-mapy** — to czysta addycja na terminalnym końcu łańcucha
   listenerów; ceremonia „100 plików na callback" (K1 z refactor-opportunities) dotyczy ewolucji *interfejsu* szwu,
   nie dodawania *implementacji*. Nowy listener = nowe pliki + 2-3 linie wiringu.
2. **Kontrakt wątkowości spada na nas**: „wszystkie metody poza testPlanExecutionStarted/Finished mogą być wołane
   współbieżnie" (`TestExecutionListener.java:64-68`) — oba reportery muszą używać CHM/AtomicLong od pierwszej
   wersji (anty-wzorce w shipowanym kodzie już istnieją: `VerboseTreePrintingListener`, `UniqueIdTrackingListener` —
   ustalenie K2 refactor-opportunities; nie powielać).
3. **Zero-dependency to twarda granica projektu**: brak JSON-a w JDK + polityka zależności = ręczny emiter JSON jest
   jedyną ścieżką bez precedensowego shadowowania. To główna „niespodzianka" tego badania.
4. **Wzorzec „SPI + property opt-in domyślnie off"** to kanoniczny sposób shipowania nowego reportera bez zmiany
   zachowania dla nikogo (OTR, UniqueIdTracking) — spójny z wzorcem feature-flag opisanym w refactor-opportunities
   (Insight 4).
5. **Semantyka legacy XML nie jest trywialna do sklonowania**: kaskada skip, ABORTED→skipped, failure/error split
   i bezdzietne kontenery to zachowania, których brak w JSON-owym klonie byłby cichą niezgodnością z „prawie jak
   standardowy reporter".

## Historical Context (from prior changes)

- `context/changes/reporter-analysis/research.md` — pełny trace przepływu zdarzeń do listenerów terminalnych;
  potwierdzone tu: rejestracje SPI (S2), kontrakt wątkowości, rola `ExecutionListenerAdapter`. Nowe reportery
  konsumują ten przepływ bez modyfikowania go.
- `context/changes/refactor-opportunities/research.md` — K1 (ceremonia szwu) *nie* dotyczy tej zmiany (nie dodajemy
  callbacków); K2 (thread-safety listenerów) bezpośrednio informuje wymagania na nowe klasy; rozstrzygnięcie Roseau
  (plik accepted-changes nie istnieje, addytywne przechodzi) potwierdzone ponownie.
- `context/map/repo-map.md` §4 — strefa `platform-reporting` 🟠 „krytyczna dla CI, niski wolumen"; §5 kontakt:
  Marc Philipp / Christoph Läubrich.
- `context/foundation/lessons.md` — nadal nie istnieje.

## Related Research

- `context/changes/reporter-analysis/research.md` — przepływ raportowania (baza)
- `context/changes/refactor-opportunities/research.md` — ranking refaktorów na tej samej ścieżce
- `context/map/repo-map.md` + artefakty 1–3 — mapa onboardingowa

## Open Questions

1. **Cel dystrybucji**: kontrybucja upstream (wymaga issue + akceptacji core teamu i prawdopodobnie dyskusji
   o formacie JSON) czy własny fork/oddzielny artefakt (wtedy CONTRIBUTING nie obowiązuje, a listener może żyć
   poza repo — API jest publiczne i stabilne)? To zmienia koszt o rząd wielkości.
2. **Schemat JSON**: brak jakiegokolwiek standardu w repo; czy wzorować się strukturalnie na legacy XML
   (testsuite/testcase), na Open Test Reporting (eventy), czy zaprojektować od zera? (Open Test Reporting w wersji
   używanej tutaj — 0.2.6 — nie ma wyjścia JSON.)
3. **Klasyfikacja ABORTED i definicja „run"** w reporterze minimalnym — cztery liczniki użytkownika nie mapują się
   1:1 na 12 liczników `TestExecutionSummary`.
4. **Asercje JSON w testach**: dodać zależność testową (np. JSONAssert/jsonunit — brak w katalogu wersji) czy
   asertować tekstowo (`assertLinesMatch` — wzorzec golden-file z tolerancją regex już istnieje w repo)?
5. **[U]** Czy upstream był kiedykolwiek proszony o raport JSON (wymaga przeszukania issue trackera GitHub —
   poza zasięgiem tego badania; w samym repo i docs nie ma śladu).
