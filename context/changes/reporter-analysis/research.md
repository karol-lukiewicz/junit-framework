---
date: 2026-07-04T12:23:48+0200
researcher: Karol Łukiewicz (z Claude Code)
git_commit: 3c49937a10e65a997f4a84a0174b325db341c37a
branch: kl/10x-architect
repository: junit-framework
topic: "Przepływ raportowania wyników testów: od zakończenia testu w Engine do emisji wyniku przez Listener/Reporter"
tags: [ research, codebase, platform-launcher, platform-engine, platform-reporting, platform-console, listeners, reporting ]
status: complete
last_updated: 2026-07-04
last_updated_by: Karol Łukiewicz (z Claude Code)
last_updated_note: "Follow-up: weryfikacja twierdzeń strukturalnych ast-grep — skorygowano predykat aborted Jupitera, zakres kolejności REVERSED, referencje assertEmpty(), liczności klas forwardujących i gałęzi addTestSource"
---

# Research: Przepływ raportowania wyników testów w JUnit

**Date**: 2026-07-04T12:23:48+0200
**Researcher**: Karol Łukiewicz (z Claude Code)
**Git Commit**: `3c49937a10e65a997f4a84a0174b325db341c37a`
**Branch**: `kl/10x-architect`
**Repository**: junit-framework

## Research Question

Przeanalizuj przepływ raportowania wyników testów w JUnit (od momentu zakończenia testu przez Engine, aż po wypuszczenie
wyniku przez Listener/Reporter), zwracając szczególną uwagę na powiązane obszary zdefiniowane w
`context/map/repo-map.md`. Trzy równoległe osie badania: (1) trace e2e z file:line i diagramem Mermaid, (2) luki w
pokryciu testowym na tej ścieżce, (3) blast radius — co musi zmieniać się razem (szew interfejsu, warstwy generowane,
model, testy; graf statyczny + co-change z gita). Wyłącznie analiza stanu obecnego.

## Summary

Przepływ raportowania to **łańcuch dekoratorów i kompozytów wokół dwóch interfejsów-szwów**: `EngineExecutionListener` (
strona silnika, STABLE od 1.0) i `TestExecutionListener` (strona launchera, STABLE od 1.0), połączonych mostem
`ExecutionListenerAdapter`, który tłumaczy `TestDescriptor`→`TestIdentifier`. Wynik testu (`TestExecutionResult`:
successful/aborted/failed) powstaje w `ThrowableCollector.toTestExecutionResult()` wewnątrz
`NodeTestTask.reportCompletion()` i wędruje przez ~5 warstw wrapperów launchera do terminalnych konsumentów: legacy XML,
Open Test Reporting XML, konsola, summary.

Najważniejsze ustalenia:

- **Brak globalnej serializacji zdarzeń** przy wykonaniu równoległym — kontrakt gwarantuje jedynie jednowątkowość
  `testPlanExecutionStarted/Finished`; porządek per-węzeł jest strukturalny (start przed finish, dzieci przed finish
  rodzica). Bezpieczeństwo wątkowe listenerów terminalnych opiera się na kolekcjach współbieżnych, nie na lockach.
- **Asymetria pokrycia testowego**: ścieżka legacy XML jest wzorcowo pokryta (łącznie z błędami IO), natomiast
  `OpenTestReportGeneratingListener` — nowszy, domyślnie rejestrowany przez ServiceLoader format — ma **cały klaster
  nieprzetestowanych gałęzi** (całe `executionSkipped`, konwersja statusu ABORTED, wszystkie catche IO/init).
- **Blast radius zmiany szwu jest wysoki i dobrze zmierzalny**: dodanie jednego callbacku do interfejsu (precedens
  `fileEntryPublished`, 1.13.3) pociąga zmiany w 4 klasach forwardujących (`CompositeEngineExecutionListener`,
  `CompositeTestExecutionListener`, `DelegatingEngineExecutionListener`, `ExecutionListenerAdapter` — policzone
  ast-grep), testkicie (`ExecutionRecorder`/
  `Event`/`EventConditions`), 3 printerach konsoli, 2 generatorach raportów, testach, docs i release notes. 31% commitów
  dotykających szwu zmienia też `junit-platform-testkit`.
- **Formaty wyjściowe są behawioralnie zamrożone** niezależnie od statusu API: legacy XML przez walidację
  `jenkins-junit.xsd`, wyjście konsoli przez 132 pliki golden, sygnatury przez bramkę binarnej kompatybilności (Roseau,
  baseline 6.1.0).

---

## 1. Feature overview

### 1.1 Przebieg krok po kroku (EVIDENCE — zweryfikowane odczytem plików)

**Faza A — setup launchera i punkt wejścia**

1. `LauncherFactory.create(LauncherConfig)` buduje `DefaultLauncher` i rejestruje listenery odkryte przez
   ServiceLoader —
   `junit-platform-launcher/src/main/java/org/junit/platform/launcher/core/LauncherFactory.java:137-148` (utworzenie),
   `:195-210` (rejestracja przez `ServiceLoaderRegistry.load(TestExecutionListener.class, …)`, filtrowana wzorcem
   `junit.platform.execution.listeners.deactivate`). Rejestracje SPI w repo:
    -
   `junit-platform-reporting/src/main/resources/META-INF/services/org.junit.platform.launcher.TestExecutionListener` →
   `OpenTestReportGeneratingListener`
    - `junit-platform-launcher/src/main/resources/META-INF/services/org.junit.platform.launcher.TestExecutionListener` →
      `UniqueIdTrackingListener`
2. Listenery trzymane są w `LauncherListenerRegistry` (`DefaultLauncher.java:45-47`); kompozyt tworzy generyczny
   `ListenerRegistry` (`junit-platform-launcher/.../core/ListenerRegistry.java:39-41`, fabryka
   `CompositeTestExecutionListener::new`).
3. Wszystkie warianty `Launcher.execute(...)` zbiegają do `DefaultLauncher.execute(LauncherExecutionRequest)` —
   `DefaultLauncher.java:93-128` → prywatne `execute` `:134-139` → `EngineExecutionOrchestrator.execute(...)` (`:137`).
4. `EngineExecutionOrchestrator.execute(InternalTestPlan, ...)` —
   `junit-platform-launcher/.../core/EngineExecutionOrchestrator.java:60-68`: scala listenery launchera z listenerami
   żądania (`buildListenerRegistryForExecution` `:240-246`), opcjonalnie dokłada
   `StreamInterceptingTestExecutionListener` (przechwytywanie stdout/stderr, republikowane jako `ReportEntry`;
   `withInterceptedStreams` `:160-173`; listener jest `EagerTestExecutionListener` —
   `StreamInterceptingTestExecutionListener.java:36,86,96-101`), i składa wszystko w jeden
   `CompositeTestExecutionListener` (`ListenerRegistry.java:87-90`).
5. Zdarzenia planu: `testPlanExecutionStarted(testPlan)` (`EngineExecutionOrchestrator.java:104`) → wykonanie silników
   `:105-112` → `testPlanExecutionFinished(testPlan)` (`:113`). Kontrakt gwarantuje ten sam wątek dla obu (javadoc
   `junit-platform-launcher/.../TestExecutionListener.java:64-68`).
6. Most do SPI silnika: `buildEngineExecutionListener` (`:141-152`) tworzy rejestr z
   `ExecutionListenerAdapter(testPlan, testExecutionListener)` (`:145`), kompozytowany przez
   `CompositeEngineExecutionListener` (`ListenerRegistry.java:43-45`); opcjonalnie owinięty w `MemoryCleanupListener` (
   `:148-150`).
7. Wrappery per-run: `StackTracePruningEngineExecutionListener` (domyślnie włączony; `:193-201`), następnie per silnik
   `OutcomeDelayingEngineExecutionListener` (`:253-254`) i wywołanie
   `testEngine.execute(ExecutionRequest.create(...))` (`:256-257`). Delaying listener wstrzymuje zdarzenie
   finished/skipped dla deskryptora silnika (`OutcomeDelayingEngineExecutionListener.java:45-98`), żeby wyjątek rzucony
   przez silnik dało się zaraportować jako `TestExecutionResult.failed(...)` (
   `EngineExecutionOrchestrator.java:261-274`; `UnrecoverableExceptions.rethrowIfUnrecoverable` `:262`).

**Faza B — wewnątrz silnika (Jupiter / hierarchical engine)**

8. `JupiterTestEngine` rozszerza `HierarchicalTestEngine`; `HierarchicalTestEngine.execute` —
   `junit-platform-engine/.../support/hierarchical/HierarchicalTestEngine.java:62-72` — tworzy executor service (
   same-thread domyślnie `:92-94`; równoległy w Jupiterze przy konfiguracji —
   `junit-jupiter-engine/.../JupiterTestEngine.java:80-86`) i `ThrowableCollector.Factory` (domyślnie
   `OpenTest4JAwareThrowableCollector::new`, `:115-117`; **Jupiter tę fabrykę nadpisuje** — patrz krok 11).
9. `HierarchicalTestExecutor` zgłasza korzeniowy `NodeTestTask` —
   `junit-platform-engine/.../hierarchical/HierarchicalTestExecutor.java:51-61`. `NodeTestTaskContext` niesie listener
   launchera + `NodeExecutionAdvisor` z `NodeTreeWalker` (`:63-69`) — walker wylicza locki zasobów/tryby wykonania, *
   *nie porządkuje zdarzeń listenera**.
10. `NodeTestTask.execute()` — `junit-platform-engine/.../hierarchical/NodeTestTask.java:106-141` — świeży
    `ThrowableCollector` (`:108`); `executeRecursively` (`:157-189`) emituje `executionStarted` (`:158`), wykonuje
    before/execute/after, rekursja przez `executorService.invokeAll(children)` (`:180`). W Jupiterze
    `TestMethodTestDescriptor` zbiera throwable z `@BeforeEach`/test/`@AfterEach` w kolektorze węzła (
    `junit-jupiter-engine/.../descriptor/TestMethodTestDescriptor.java:145-167`) i rethrowuje w `cleanUp` przez
    `assertEmpty()` (`:175`).
11. **Moment `executionFinished`**: `NodeTestTask.reportCompletion()` — `NodeTestTask.java:195-226`: skipped →
    `executionSkipped(...)` (`:209`); w przeciwnym razie `throwableCollector.toTestExecutionResult()` (`:217`, `:224`) i
    `listener().executionFinished(testDescriptor, result)` (`:224`). Mapowanie w
    `ThrowableCollector.toTestExecutionResult()` —
    `junit-platform-engine/.../hierarchical/ThrowableCollector.java:178-186`: brak throwable → `successful()`; throwable
    pasujący do predykatu aborted → `aborted(t)`; inaczej `failed(t)`. Predykat aborted — **korekta po weryfikacji
    ast-grep**: `OpenTest4JAwareThrowableCollector.java:29` (`TestAbortedException.class::isInstance`) to tylko
    **domyślna fabryka `HierarchicalTestEngine`**; Jupiter nadpisuje `createThrowableCollectorFactory`
    (`JupiterTestEngine.java:99-100`) i faktycznie używa `OpenTest4JAndJUnit4AwareThrowableCollector`
    (`JupiterThrowableCollectorFactory.java:34`), którego predykat to `TestAbortedException` **lub** — gdy klasa jest
    ładowalna z classpathu — JUnit-owe 4 `org.junit.internal.AssumptionViolatedException`
    (`OpenTest4JAndJUnit4AwareThrowableCollector.java:48-56`).

**Faza C — z powrotem przez launcher do `TestExecutionListener`ów**

12. Łańcuch odwija się: `StackTracePruningEngineExecutionListener` (przycina stacktrace) →
    `OutcomeDelayingEngineExecutionListener` (pass-through dla deskryptorów nie-silnikowych, `:66-76`) →
    `CompositeEngineExecutionListener.executionFinished` —
    `junit-platform-launcher/.../core/CompositeEngineExecutionListener.java:58-62` — notyfikuje listenery w **odwróconej
    ** kolejności **tylko dla `executionFinished`** (`IterationOrder.REVERSED`, `:59`); pozostałe zdarzenia
    (dynamic/started/skipped/reporting/file) idą w kolejności oryginalnej (`:39-73` — zweryfikowane ast-grep). Wyjątki
    listenerów łapane i logowane, chyba że są unrecoverable (`:78-90`).
13. `ExecutionListenerAdapter.executionFinished` —
    `junit-platform-launcher/.../core/ExecutionListenerAdapter.java:56-58` — tłumaczy `TestDescriptor`→`TestIdentifier`
    przez `testPlan.getTestIdentifier(uniqueId)` (`:70-72`), przekazuje **ten sam** `TestExecutionResult`. Testy
    dynamiczne najpierw dodawane do `TestPlan` (`:39-43`, `testPlan.addInternal`); `reportingEntryPublished`/
    `fileEntryPublished` adaptowane analogicznie (`:61-68`). `TestPlan` używa wewnętrznie `synchronizedSet`
    (`junit-platform-launcher/.../TestPlan.java:64,127`) i `ConcurrentHashMap(32)` (`:65-66`).
14. `CompositeTestExecutionListener.executionFinished` —
    `junit-platform-launcher/.../core/CompositeTestExecutionListener.java:67-74` — najpierw
    `EagerTestExecutionListener.executionJustFinished` (np. flush przechwyconego stdout/stderr jako `ReportEntry` *
    *zanim** inni zobaczą `executionFinished`), potem `executionFinished` wszystkich listenerów.
    `IterationOrder.REVERSED`
    dotyczy wyłącznie `executionFinished` (eager `:68`, zwykłe `:71`) i `testPlanExecutionFinished` (`:85`);
    `executionSkipped`, `reportingEntryPublished` i `fileEntryPublished` idą w kolejności **oryginalnej** (`:52`, `:92`,
    `:99` — doprecyzowane ast-grep). Wyjątki listenerów łapane, logowane i połykane,
    chyba że unrecoverable (`:104-116`) — wadliwy listener jest „wyciszany".

**Faza D — konsumenci terminalni**

15. **Legacy XML** (`junit-platform-reporting`): `LegacyXmlReportGeneratingListener` (rejestrowany programowo, np. przez
    konsolę) akumuluje stan w `XmlReportData` (`ConcurrentHashMap`y —
    `junit-platform-reporting/.../legacy/xml/XmlReportData.java:41-45`). Na `executionFinished` zapisuje wynik (
    `LegacyXmlReportGeneratingListener.java:104-107`), a gdy kończy się **root** (silnik) — pisze `TEST-<root>.xml`
    przez `XmlReportWriter` (`:109-124`).
16. **Open Test Reporting**: `OpenTestReportGeneratingListener` (SPI, bramkowany
    `junit.platform.reporting.open.xml.enabled` — `OpenTestReportGeneratingListener.java:107,172-174`) streamuje
    inkrementalnie: otwiera `DocumentWriter` do `open-test-report.xml` lub socketa na `testPlanExecutionStarted` (
    `:128-170`), monotonically rosnące id (`AtomicInteger` `:111`, `ConcurrentHashMap` `:112`), emituje elementy dla
    `executionStarted` (`:242-246`), `executionFinished` (`:343-349`, `<result>` + `<throwable>`),
    `reportingEntryPublished` (`:304-322`) i `fileEntryPublished` (`:332-340`), zamyka writer na
    `testPlanExecutionFinished` (`:217-227`).
17. **Konsola**: `ConsoleTestExecutor.registerListeners` —
    `junit-platform-console/.../command/ConsoleTestExecutor.java:187-199` — zawsze `SummaryGeneratingListener`, plus wg
    `--details`: `FlatPrintingListener`/`TreePrintingListener`/`VerboseTreePrintingListener`/
    `TestFeedPrintingListener` (`:201-214`), plus `LegacyXmlReportGeneratingListener` przy `--reports-dir` (`:229-231`),
    plus `FailFastListener` (`:233-235`). `FlatPrintingListener` drukuje per zdarzenie (`FlatPrintingListener.java:69`);
    `TreePrintingListener` buforuje `TreeNode`y w `ConcurrentHashMap` (`:36`) i drukuje całość dopiero na
    `testPlanExecutionFinished` (`:61-63`); `SummaryGeneratingListener.executionFinished` (
    `junit-platform-launcher/.../listeners/SummaryGeneratingListener.java:114-151`) inkrementuje liczniki w
    `MutableTestExecutionSummary` (`AtomicLong` + zsynchronizowana lista porażek, `:48-64`).

**Faza E — wątki i porządek zdarzeń**

18. **Brak globalnej serializacji zdarzeń.** W trybie równoległym (`ForkJoinPoolHierarchicalTestExecutorService`) każdy
    `NodeTestTask` emituje zdarzenia z wątku roboczego; locki zasobów (`ExclusiveTask.compute`,
    `ForkJoinPoolHierarchicalTestExecutorService.java:253-265`) serializują *wykonanie testów*, nie notyfikacje.
    Kontrakt jest jawny: tylko `testPlanExecutionStarted/Finished` jednowątkowo; „wszystkie inne metody mogą być wołane
    współbieżnie" (`TestExecutionListener.java:64-68`). Porządek per-węzeł strukturalny: `executionStarted` zawsze przed
    `executionFinished` tego samego deskryptora (`NodeTestTask.java:158`, `:213-214` — start syntetyzowany w razie
    potrzeby „to comply with the contract"); finish kontenera po zakończeniu dzieci (`:178-183`).

### 1.2 Diagram sekwencji (Mermaid)

```mermaid
sequenceDiagram
    participant Client
    participant DL as DefaultLauncher
    participant ORCH as EngineExecutionOrchestrator
    participant ENG as JupiterTestEngine<br/>(HierarchicalTestEngine)
    participant NTT as NodeTestTask
    participant TC as ThrowableCollector
    participant STP as StackTracePruning /<br/>OutcomeDelaying listeners
    participant CEEL as CompositeEngineExecutionListener
    participant ELA as ExecutionListenerAdapter
    participant CTEL as CompositeTestExecutionListener
    participant XML as LegacyXmlReportGeneratingListener
    participant OTR as OpenTestReportGeneratingListener
    participant CON as Console listeners<br/>(Tree/Flat/Summary)

    Client->>DL: execute(LauncherExecutionRequest)
    DL->>ORCH: execute(internalTestPlan, ...)
    ORCH->>CTEL: testPlanExecutionStarted(testPlan)
    CTEL->>XML: testPlanExecutionStarted (utwórz XmlReportData)
    CTEL->>OTR: testPlanExecutionStarted (otwórz writer XML)
    ORCH->>ENG: execute(ExecutionRequest(delayingListener))
    ENG->>NTT: submit root NodeTestTask (executor service)
    NTT->>STP: executionStarted(testDescriptor)
    STP->>CEEL: executionStarted
    CEEL->>ELA: executionStarted
    ELA->>CTEL: executionStarted(TestIdentifier)
    NTT->>TC: execute(before/test/after) — zbieranie Throwable
    NTT->>TC: toTestExecutionResult()
    TC-->>NTT: SUCCESSFUL / ABORTED / FAILED
    NTT->>STP: executionFinished(testDescriptor, result)
    STP->>CEEL: executionFinished (przycięte stacktrace)
    CEEL->>ELA: executionFinished (odwrócona kolejność)
    ELA->>CTEL: executionFinished(TestIdentifier, result)
    Note over CTEL: najpierw eager listenery (flush stdout/stderr),<br/>potem wszystkie, odwrócona kolejność,<br/>wyjątki łapane i logowane
    CTEL->>XML: executionFinished (zapisz; TEST-*.xml gdy root)
    CTEL->>OTR: executionFinished (dopisz <finished><result/>)
    CTEL->>CON: executionFinished (druk / liczniki)
    ENG-->>ORCH: silnik kończy
    ORCH->>STP: reportEngineOutcome() (opóźnione finished silnika)
    ORCH->>CTEL: testPlanExecutionFinished(testPlan)
    CTEL->>OTR: zamknij plik zdarzeń
    CTEL->>CON: TreePrinter.print(root) / summary
```

### 1.3 Kluczowe klasy

| Klasa                                                                                                              | Moduł                                          | Rola                                                                                         |
|--------------------------------------------------------------------------------------------------------------------|------------------------------------------------|----------------------------------------------------------------------------------------------|
| `DefaultLauncher`                                                                                                  | junit-platform-launcher                        | Punkt wejścia; trzyma `LauncherListenerRegistry`                                             |
| `EngineExecutionOrchestrator`                                                                                      | junit-platform-launcher                        | Hub: buduje łańcuchy listenerów, zdarzenia planu, wykonuje silniki, obsługuje awarie silnika |
| `HierarchicalTestEngine` / `HierarchicalTestExecutor`                                                              | junit-platform-engine                          | Rdzeń silnika; executor service + `ThrowableCollector.Factory`                               |
| `NodeTestTask`                                                                                                     | junit-platform-engine                          | Wykonuje węzeł; emituje `executionStarted/Skipped/Finished`                                  |
| `ThrowableCollector` / `OpenTest4JAwareThrowableCollector` (Jupiter: `OpenTest4JAndJUnit4AwareThrowableCollector`) | junit-platform-engine (+ junit-jupiter-engine) | Zbiera throwable; mapuje na `TestExecutionResult`                                            |
| `OutcomeDelayingEngineExecutionListener`                                                                           | junit-platform-launcher                        | Opóźnia wynik roota silnika (wyjątki silnika → failed result)                                |
| `StackTracePruningEngineExecutionListener`                                                                         | junit-platform-launcher                        | Przycina wewnętrzne ramki stacktrace (domyślnie on)                                          |
| `CompositeEngineExecutionListener`                                                                                 | junit-platform-launcher                        | Fan-out na poziomie zdarzeń silnika; wycisza wyjątki listenerów                              |
| `ExecutionListenerAdapter`                                                                                         | junit-platform-launcher                        | Most `TestDescriptor`→`TestIdentifier`; rejestruje testy dynamiczne w `TestPlan`             |
| `CompositeTestExecutionListener`                                                                                   | junit-platform-launcher                        | Fan-out do `TestExecutionListener`ów; eager listenery; wycisza wyjątki                       |
| `StreamInterceptingTestExecutionListener`                                                                          | junit-platform-launcher                        | Przechwytuje stdout/stderr → `ReportEntry` przed `executionFinished`                         |
| `LauncherFactory` / `ServiceLoaderRegistry`                                                                        | junit-platform-launcher                        | Odkrywanie SPI listenerów/silników                                                           |
| `SummaryGeneratingListener` / `MutableTestExecutionSummary`                                                        | junit-platform-launcher                        | Thread-safe liczniki + lista porażek                                                         |
| `LegacyXmlReportGeneratingListener` / `XmlReportData` / `XmlReportWriter`                                          | junit-platform-reporting                       | `TEST-*.xml` per root (styl JUnit 4)                                                         |
| `OpenTestReportGeneratingListener`                                                                                 | junit-platform-reporting                       | Streaming XML Open Test Reporting (+ `ReportEntry`/`FileEntry`)                              |
| `ConsoleTestExecutor` + printery `output/`                                                                         | junit-platform-console                         | Rejestracja listenerów konsoli/XML/summary i druk wyników                                    |

---

## 2. Technical debt

Syntetyczna ocena długu na ścieżce raportowania. Każdy punkt oznaczony: **[E]** evidence / **[I]** inference / **[U]**
unknown.

### 2.1 Asymetria pokrycia: nowy format raportów jest najsłabiej przetestowany

- **[E]** `OpenTestReportGeneratingListener` — jedyny listener rejestrowany przez ServiceLoader z
  `junit-platform-reporting` — ma nieprzetestowane: **całą metodę `executionSkipped`** (
  `OpenTestReportGeneratingListener.java:229-239`), **konwersję statusu ABORTED** (`convertStatus`, `:355`), wszystkie
  catche błędów init/IO (`:142-144`, `:157-159`, `:166-168`, `:221-222`), ścieżkę disabled/no-op (`:130`, `:172-174`),
  gałąź tagów (`:252-255`) i wszystkie 8 gałęzi `instanceof` w `addTestSource` (`:265-299` —
  Composite/Class/Method/ClasspathResource/Package/File/Directory/Uri; policzono ast-grep, korekta zakresu linii z
  `:260-301`). Zero scenariuszy skipped/aborted w `OpenTestReportGeneratingListenerTests` potwierdzone grepem
  (0 trafień `skipped|aborted`), a `case ABORTED` w `convertStatus` potwierdzony na `:355`.
- **[E]** Dla kontrastu ścieżka legacy XML jest wzorcowa: oba catche IO przetestowane (
  `platform-tests/.../LegacyXmlReportGeneratingListenerTests.java:367`, `:381`), znaki nielegalne w XML, CDATA split,
  null throwable — pokryte (`XmlReportWriterTests.java:149-304`).
- **[I]** Testy pominięte/przerwane (skipped/aborted) mogą w raporcie OTR generować błędną lub brakującą treść bez
  żadnej czerwonej lampki w CI — to realne ryzyko regresji w shipowanym formacie.

### 2.2 Pokrycie „przechodnie" — kruche wobec refaktoringu

- **[E]** `OutcomeDelayingEngineExecutionListener`, `OpenTest4JAwareThrowableCollector`, `TreePrintingListener`, `Style`
  nie mają żadnego dedykowanego testu jednostkowego — zachowanie asertowane wyłącznie tranzytywnie (np.
  `DefaultLauncherTests.java:337`, `HierarchicalTestExecutorTests.java:380-436`, golden files konsoli).
- **[E]** `ThrowableCollector.assertEmpty()` (`ThrowableCollector.java:161-165`) — publiczne API **bez testu
  behawioralnego**. *Korekta po ast-grep:* wcześniejsze twierdzenie „zero referencji w testach" było nieścisłe —
  istnieje dokładnie jedna referencja w platform-tests (`CloseablePathTests.java:127-129`, utilitarne użycie
  `OpenTest4JAwareThrowableCollector` jako helpera testu, bez asercji na zachowaniu `assertEmpty`). W produkcji 10
  call-site'ów (jupiter-engine, vintage-engine).
- **[I]** Refaktoring może po cichu zgubić to pokrycie — nic nie wiąże tych klas z konkretnymi asercjami.

### 2.3 Asymetria najnowszego callbacku (`fileEntryPublished`)

- **[E]** Ścieżka „listener rzuca wyjątek" jest przetestowana dla wszystkich callbacków **oprócz** `fileEntryPublished`
  w obu kompozytach: `CompositeTestExecutionListener.java:98` i `CompositeEngineExecutionListener.java:72` (rzucający
  stub istnieje w teście `:173`, ale nigdy nie jest wywoływany).
- **[I]** Wzorzec: nowe callbacki dziedziczą „ceremonię" (4 klasy forwardujące + testkit — patrz §2.8), ale nie
  dziedziczą
  automatycznie testów odporności — dług narasta z każdym nowym callbackiem.

### 2.4 Logika mutacji `TestPlan` tylko mockowana

- **[E]** `TestPlan.removeInternal`/`removeSubtree` (`TestPlan.java:131-151`; `removeSubtree` jest **prywatna** —
  `:142`, wołana wyłącznie z `removeInternal` `:134` i rekurencyjnie `:147`; jedyni produkcyjni wywołujący
  `removeInternal` to `InternalTestPlan.java:66` i `MemoryCleanupListener.java:66` — ast-grep) — realna logika usuwania
  jest jedynie `verify()`-owana jako wywołanie mocka (`MemoryCleanupListenerTests.java:134`), nigdy nie wykonana na
  prawdziwym `TestPlan`. Współbieżny `addInternal` (rejestracja dynamiczna przy wykonaniu równoległym) nie ma testu
  thread-safety.
- **[I]** Eksperymentalny tryb memory-cleanup (`795d3d444`) opiera się na niezweryfikowanej mutacji struktury
  współdzielonej między wątkami.

### 2.5 Nieprzetestowane ścieżki błędów w hubie orkiestracji

- **[E]** `EngineExecutionOrchestrator.executeEngine` — gałąź `LinkageError` → `ClasspathAlignmentChecker` (`:264-266`)
  i rethrow OOM (`:262`) nie są przetestowane in situ (checker tylko w izolacji; grep `LinkageError` w
  `DefaultLauncherTests` = 0 trafień).
- **[E]** Catche błędów listenera w `NodeTestTask` (`nodeSkipped` `:204-208`, `nodeFinished` `:216-223`) i unwrap
  `ExecutionException` w `awaitFinished` (`:283-285`) — bez testów.
- **[E]** Gałęzie IO-failure `UniqueIdTrackingListener` (`:189-193`, `:200-202`) — tylko logowane, nieprzetestowane; *
  *[I]** regresja po cichu psuje workflow GraalVM native-image oparty na pliku trackingu.

### 2.6 Zamrożenie formatów przez fixtury — podatek od każdej zmiany

- **[E]** 132 pliki golden `platform-tests/src/test/resources/console/details/**/*.out.txt` (konsumowane przez
  `ConsoleDetailsTests.java`) zamrażają tekstowe wyjście konsoli; wszystkie z `--disable-ansi-colors`, **bez scenariusza
  ABORTED i bez file-entry**.
- **[E]** Legacy XML zamrożony walidacją `platform-tests/src/test/resources/jenkins-junit.xsd` (
  `XmlReportAssertions.java:42`) — 0 zmian XSD w 24 miesiącach historii.
- **[E]** Oczekiwane XML-e OTR to inline'owe bloki tekstu w teście (
  `OpenTestReportGeneratingListenerTests.java:121-125`).
- **[I]** To sprzężenie „przez regenerację" przewidziane w repo-map §3 jako `unknown` — potwierdzone: zmiana
  formatowania = ręczna edycja/regeneracja fixtur, koszt zmiany wyższy niż sugeruje sam graf importów.

### 2.7 Zależność bezpieczeństwa wątkowego od zewnętrznej biblioteki

- **[U]** Czy `DocumentWriter` (zewnętrzna biblioteka `org.opentest4j.reporting`, shadowana/relokowana do jara
  reporting — `junit-platform-reporting.gradle.kts:30-38`) serializuje wewnętrznie współbieżne `append`? Poza repo —
  bezpieczeństwo współbieżnych zdarzeń OTR spoczywa na implementacji tej biblioteki.
- **[U]** Polityka bumpowania wersji schemy OTR (wersje w zewnętrznej zależności, w testach referencje do core/events
  0.2.0).

### 2.8 Wysoka ceremonia ewolucji szwu

- **[I]** (na bazie precedensu `fileEntryPublished`/1.13.3 i statystyk co-change) Recepta na nowy callback: default
  method w interfejsie → 4 klasy forwardujące (dokładnie, policzone ast-grep: `CompositeEngineExecutionListener`,
  `CompositeTestExecutionListener`, `DelegatingEngineExecutionListener`, `ExecutionListenerAdapter`; subklasy
  `DelegatingEngineExecutionListener` — `StackTracePruning…`, `OutcomeDelaying…`, `MemoryCleanupListener` — nadpisują
  wybiórczo i dziedziczą forward) → testkit (`ExecutionRecorder`/`Event`/
  `EventType`/`EventConditions`) → 3 printery konsoli + 2 generatory raportów → `DefaultLauncherTests`/testy adaptera →
  docs adoc + release notes. **[E]** 31% z 89 commitów dotykających szwu zmienia też `junit-platform-testkit`; 56% —
  `platform-tests/`; 40% — `documentation/`.
- **[E]** Bramka binarnej kompatybilności (Roseau, baseline `apiBaselineVersion = 6.1.0` w `gradle.properties:4`)
  mechanicznie wymusza ścieżkę „tylko default methods" dla typów STABLE. **[U]** Mechanizm akceptowania zamierzonych
  złamań (plik accepted-changes nie znaleziony).

---

## Detailed Findings

### Luki w testach — tabela zbiorcza (agent 2)

Fakt strukturalny **[E]**: żaden z czterech modułów ścieżki nie ma własnych testów w `src/test` — wszystko w
`platform-tests/` (potwierdza pułapkę nawigacyjną z repo-map §2).

| Klasa produkcyjna                                                         | Testy                                                                                                               | Ocena                                  | Kluczowe luki (file:line produkcji)                                                                                |
|---------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------|----------------------------------------|--------------------------------------------------------------------------------------------------------------------|
| `EngineExecutionListener`                                                 | mock w `HierarchicalTestExecutorTests.java:76`                                                                      | dobra (jako kontrakt)                  | domyślne no-op body (trywialne)                                                                                    |
| `TestExecutionResult`                                                     | brak dedykowanego; pośrednio                                                                                        | częściowa                              | `toString()` `:125-133`; guard null-status `:102`                                                                  |
| `ThrowableCollector`                                                      | `ThrowableCollectorTests.java` (3 testy) + pośrednio                                                                | częściowa/dobra łącznie                | `assertEmpty()` `:161-165` — brak testu behawioralnego (1 użycie utilitarne: `CloseablePathTests.java:129`)        |
| `NodeTestTask`                                                            | `HierarchicalTestExecutorTests`, `SameThreadExecutionIntegrationTests.java:35`, `ParallelExecutionIntegrationTests` | dobra                                  | catche `nodeFinished`/`nodeSkipped` `:204-223`; `awaitFinished` `:283-285`                                         |
| `EngineExecutionOrchestrator`                                             | `DefaultLauncherTests.java:218-339,634,993-1024`                                                                    | częściowa                              | `LinkageError`→checker `:264-266`; OOM `:262`; toggle pruningu `:193-201`                                          |
| `ExecutionListenerAdapter`                                                | `ExecutionListenerAdapterTests.java:57-110` (6 callbacków)                                                          | dobra                                  | —                                                                                                                  |
| `CompositeTestExecutionListener`                                          | `CompositeTestExecutionListenerTests.java` (throw per callback, OOM, reverse order)                                 | dobra                                  | throw-path `fileEntryPublished` `:98`                                                                              |
| `CompositeEngineExecutionListener`                                        | `CompositeEngineExecutionListenerTests.java:43-96`                                                                  | dobra                                  | throw-path `fileEntryPublished` `:72`                                                                              |
| `ListenerRegistry` / `ServiceLoaderRegistry`                              | `ListenerRegistryTests.java` (tylko prekondycje)                                                                    | częściowa/brak                         | filtr/logowanie `ServiceLoaderRegistry.java:34-53` bez testu                                                       |
| `TestPlan` (mutacje)                                                      | `TestPlanTests.java`, `DefaultLauncherTests.java:517`                                                               | częściowa                              | `removeInternal`/`removeSubtree` `:131-151` tylko mock; brak testu współbieżnego `addInternal`                     |
| `SummaryGeneratingListener` + `MutableTestExecutionSummary`               | `SummaryGenerationTests.java` (liczniki, konkurencja 250 wątków, circular refs)                                     | dobra                                  | truncation stacktrace `:242-290`; `dynamicTestRegistered` `:76-84`                                                 |
| `UniqueIdTrackingListener`                                                | `UniqueIdTrackingListenerIntegrationTests.java:131-188`                                                             | częściowa                              | catche IO `:189-193`, `:200-202`                                                                                   |
| `OutcomeDelayingEngineExecutionListener`                                  | tylko pośrednio (`DefaultLauncherTests.java:337`)                                                                   | częściowa                              | brak testu izolowanego; thread-safety                                                                              |
| `StreamInterceptingTestExecutionListener`                                 | 2 testy integracyjne                                                                                                | częściowa                              | gałąź registration-failure `:57-65`                                                                                |
| `LegacyXmlReportGeneratingListener` / `XmlReportData` / `XmlReportWriter` | dedykowane testy + `XmlReportAssertions`                                                                            | **dobra** (wraz z IO errors)           | `getHostname()` fallback `:328-329`; drugorzędne overloady `ReplacingWriter` `:498-566`                            |
| `OpenTestReportGeneratingListener`                                        | `OpenTestReportGeneratingListenerTests.java` (plik+socket, git info)                                                | **częściowa — największy klaster luk** | patrz §2.1                                                                                                         |
| `GitInfoCollector`                                                        | brak dedykowanego                                                                                                   | częściowa                              | git-not-installed `:37-38`; IOException/Interrupted `:150-174`                                                     |
| Printery konsoli (`Flat`/`VerboseTree`/`Tree`/`TestFeed`)                 | testy dedykowane + `ColorPaletteTests` + golden files                                                               | dobra/częściowa                        | `listTests` we wszystkich; `TreePrinter` duration>10000 `:78`; brak asercji ANSI-on dla `TestFeedPrintingListener` |
| `ConsoleTestExecutor`                                                     | `ConsoleTestExecutorTests.java`                                                                                     | częściowa                              | color-palette-file `:220-221`; `discover` `:87-124`; komunikat fail-fast `:148-151`                                |

**Priorytetyzacja luk** (INFERENCE — ranking wg wpływu na użytkownika): (1) klaster OTR §2.1, (2) sub-gałęzie catch
orkiestratora, (3) `TestPlan.removeInternal` + współbieżność, (4) IO-failure `UniqueIdTrackingListener`, (5) throw-path
`fileEntryPublished`, (6) catche `NodeTestTask`, (7) `assertEmpty()`, (8) ścieżki `listTests` konsoli, (9) drobne (
hostname fallback, truncation summary, `ColorPalette(Path)`).

### Blast radius — co musi zmieniać się razem (agent 3)

**Szew interfejsu** (kontrakt):

- `EngineExecutionListener` — `@API(STABLE, since 1.0)`; overload `reportingEntryPublished(FileEntry)` MAINTAINED
  1.13.3 (`EngineExecutionListener.java:33,160`)
- `TestExecutionListener` — STABLE 1.0; `fileEntryPublished` MAINTAINED 1.13.3 (`TestExecutionListener.java:75,200`)
- Typy modelu na szwie: `TestExecutionResult`, `TestIdentifier`, `UniqueId`, `ReportEntry` (wszystkie STABLE 1.0),
  `FileEntry` (**MAINTAINED 1.13.3** — najmłodszy, najbardziej zmienny)

**Implementacje wewnętrzne** (INTERNAL, `launcher/core/`): `EngineExecutionOrchestrator` (najwyższy churn w obszarze),
`ExecutionListenerAdapter`, oba kompozyty, `DelegatingEngineExecutionListener`, dekoratory (`OutcomeDelaying…`,
`StackTracePruning…`, `StreamIntercepting…`, `MemoryCleanupListener`), `DefaultLauncher`, `LauncherConstants` (klucze
konfiguracyjne `:105-121`).

**Implementacje publiczne/shipowane**: `SummaryGeneratingListener` (MAINTAINED), `LoggingListener`,
`UniqueIdTrackingListener` (STABLE 1.11), `LegacyXmlReportGeneratingListener` (STABLE 1.7 — IDE/narzędzia buildowe
instancjonują bezpośrednio), `OpenTestReportGeneratingListener` (MAINTAINED 1.13.3), printery konsoli (pakiet
niepubliczny), `FlightRecordingExecutionListener` (jfr), a między modułami: `SuiteTestDescriptor` (suite),
`RunListenerAdapter`/`TestRun`/`RunnerExecutor` (vintage), **`ExecutionRecorder` w testkicie** — feeding `Event`/
`Events`/`EventConditions`/`TestExecutionResultConditions` (publiczne MAINTAINED API; każdy nowy callback wymaga
odpowiednika w testkicie).

**Wiring SPI/JPMS**: META-INF/services (launcher→`UniqueIdTrackingListener`, reporting→
`OpenTestReportGeneratingListener`, reporting→`JUnitContributor` dla SPI htmlreport),
`junit-platform-launcher/src/main/java/module-info.java:39-46` (`uses`/`provides`),
`junit-platform-reporting/src/main/java/module-info.java:32-35`; fixtury testowe w
`platform-tests/src/test/resources/testservices/META-INF/services/*`.

**Formaty serializowane / fixtury (zamrożenie wstecznej kompatybilności)**:

- legacy XML ↔ `platform-tests/src/test/resources/jenkins-junit.xsd` (`XmlReportAssertions.java:42`) — de facto
  zamrożony format wire (0 zmian/24 mies.)
- OTR: schema rozszerzenia JUnit
  `junit-platform-reporting/src/main/resources/org/junit/platform/reporting/open/xml/junit.xsd` (namespace
  `https://schemas.junit.org/open-test-reporting`, `JUnitFactory.java:19`); core schemy z zależności
  `org.opentest4j.reporting:*` (pin w `gradle/libs.versions.toml:65-68`); `open-test-reporting-events` *
  *shadowany/relokowany** do jara (`junit-platform-reporting.gradle.kts:30-38`)
- wyjście konsoli ↔ 132 golden files (`console/details/**/*.out.txt` + `ConsoleDetailsTests.java`)
- sygnatury ↔ bramka Roseau backward-compatibility (baseline `6.1.0`, `gradle.properties:4`; plugin
  `gradle/plugins/backward-compatibility/...`)

**Top pary co-change z gita (24 mies., mega-sweepy >80 plików wykluczone)** [E]:

| Para                                                                             | Liczba |
|----------------------------------------------------------------------------------|--------|
| `EngineExecutionOrchestrator.java` ↔ `DefaultLauncherTests.java`                 | 8      |
| `OpenTestReportGeneratingListener.java` ↔ jego testy                             | 7      |
| `documentation/documentation.gradle.kts` ↔ `junit-platform-reporting.gradle.kts` | 5      |
| `EngineExecutionOrchestrator.java` ↔ `SuiteEngineTests.java`                     | 4      |
| `EngineExecutionOrchestrator.java` ↔ `EngineTestKitTests.java`                   | 4      |

Cross-cut dla 89 commitów dotykających rdzenia szwu: 56% także `platform-tests/`, 40% `documentation/`, *
*31% `junit-platform-testkit/`**, 18% release notes, 0% pliki `.xsd` i golden fixtures konsoli (oba efektywnie
zamrożone).

Istotne niedawne zmiany w obszarze [E — hasze]: `f6f1a701d` (LauncherExecutionRequest, 32 pliki), `e47c2538a` (
deprecacja OutputDirectoryProvider, 49 plików), `3ef97bfee` (restrukturyzacja ConsoleLauncher, 54 pliki), `824e0c8f8` (
stack-trace pruning), `1e8e78f67` (socket w OTR), `ee3a100cd` (pełny display name w legacy XML), `795d3d444` (
eksperymentalny memory cleanup).

**Klasyfikacja stabilności (co łamie zewnętrznych konsumentów — Gradle/Maven/IDE)**:

- **Łamiące przy zmianie sygnatury (STABLE)**: `TestExecutionListener`, `EngineExecutionListener`,
  `LauncherDiscoveryListener`, `TestExecutionResult`, `TestIdentifier`, `UniqueId`, `ReportEntry`,
  `LegacyXmlReportGeneratingListener`, `UniqueIdTrackingListener`. Historyczna bezpieczna ścieżka ewolucji: **default
  methods** (precedens `fileEntryPublished` 1.13.3).
- **Zmienialne ostrożnie (MAINTAINED)**: `OpenTestReportGeneratingListener`, `SummaryGeneratingListener`, `FileEntry`,
  testkit, `ConsoleLauncher`.
- **Wolne (INTERNAL)**: całe `launcher/core/` i `console/output/` — ale tekst wyjścia konsoli zamrożony przez golden
  files, a treść legacy XML przez XSD + parsery CI downstream, niezależnie od statusu API Javy.

## Code References

Ścieżka główna:

- `junit-platform-launcher/src/main/java/org/junit/platform/launcher/core/DefaultLauncher.java:93-139` — punkt wejścia
  execute
-

`junit-platform-launcher/src/main/java/org/junit/platform/launcher/core/EngineExecutionOrchestrator.java:60-68,141-152,160-173,193-201,248-275` —
orkiestracja i łańcuch listenerów

-

`junit-platform-engine/src/main/java/org/junit/platform/engine/support/hierarchical/NodeTestTask.java:106-141,157-189,195-226` —
wykonanie węzła i emisja `executionFinished`

- `junit-platform-engine/src/main/java/org/junit/platform/engine/support/hierarchical/ThrowableCollector.java:178-186` —
  powstanie `TestExecutionResult`
- `junit-jupiter-engine/src/main/java/org/junit/jupiter/engine/JupiterTestEngine.java:99-100` +
  `junit-jupiter-engine/src/main/java/org/junit/jupiter/engine/support/OpenTest4JAndJUnit4AwareThrowableCollector.java:48-56` —
  faktyczny predykat aborted Jupitera (OTA + JUnit 4)
- `junit-platform-launcher/src/main/java/org/junit/platform/launcher/core/ExecutionListenerAdapter.java:39-72` — most
  engine→launcher
- `junit-platform-launcher/src/main/java/org/junit/platform/launcher/core/CompositeTestExecutionListener.java:58-124` —
  fan-out + wyciszanie wyjątków
- `junit-platform-launcher/src/main/java/org/junit/platform/launcher/core/CompositeEngineExecutionListener.java:58-90`

Konsumenci terminalni:

-

`junit-platform-reporting/src/main/java/org/junit/platform/reporting/legacy/xml/LegacyXmlReportGeneratingListener.java:104-124`
-
`junit-platform-reporting/src/main/java/org/junit/platform/reporting/open/xml/OpenTestReportGeneratingListener.java:128-170,217-246,304-355`

- `junit-platform-console/src/main/java/org/junit/platform/console/command/ConsoleTestExecutor.java:187-243`
- `junit-platform-launcher/src/main/java/org/junit/platform/launcher/listeners/SummaryGeneratingListener.java:114-151`

Kontrakty i wiring:

- `junit-platform-launcher/src/main/java/org/junit/platform/launcher/TestExecutionListener.java:64-68` — kontrakt
  wątkowości
- `junit-platform-launcher/src/main/java/module-info.java:39-46`,
  `junit-platform-reporting/src/main/java/module-info.java:32-35`
- `platform-tests/src/test/resources/jenkins-junit.xsd`, `platform-tests/src/test/resources/console/details/**` (132
  golden files)
- `gradle.properties:4` (baseline 6.1.0), `junit-platform-reporting.gradle.kts:30-38` (shadow OTR)

## Architecture Insights

1. **Podwójny szew z adapterem pośrodku**: silniki znają tylko `EngineExecutionListener` + `TestDescriptor`; świat
   zewnętrzny — `TestExecutionListener` + `TestIdentifier`. `ExecutionListenerAdapter` to jedyny punkt tłumaczenia **w
   trakcie wykonania** (`TestIdentifier.from` `:40` dla testów dynamicznych + lookup `getTestIdentifier` `:70-72`);
   statyczny plan tłumaczy raz `TestPlan.from` (`TestPlan.java:94`) — poza tymi dwoma miejscami produkcyjny launcher
   nie woła `TestIdentifier.from` (zweryfikowane ast-grep). `TestExecutionResult` przechodzi przez most **bez
   kopiowania** (ten sam obiekt referencyjnie, `ExecutionListenerAdapter.java:56-58`).
2. **Kompozyty wyciszają, nie propagują**: wyjątek listenera nigdy nie zatrzymuje przepływu zdarzeń (poza
   `UnrecoverableExceptions` — OOM itd.). Odwrócona kolejność obejmuje wyłącznie `executionFinished` i
   `testPlanExecutionFinished` (nie `executionSkipped` ani publikacje wpisów) i daje semantykę stosu (wrappery widzą
   finish ostatnie).
3. **Wynik = brak wyjątku + predykat**: nie ma jawnego „ustaw status"; status wynika z zawartości `ThrowableCollector` i
   predykatu aborted (dla Jupitera: `TestAbortedException` **lub** — gdy JUnit 4 jest na classpathcie —
   `AssumptionViolatedException`; `OpenTest4JAndJUnit4AwareThrowableCollector.java:48-56`). To czyni mapowanie wyjątków
   na statusy centralnym, pojedynczym punktem decyzji.
4. **Porządek zdarzeń jest strukturalny, nie synchronizowany**: gwarancje wynikają z kształtu drzewa zadań, nie z
   locków — dlatego listenery terminalne muszą same być thread-safe (i są, przez kolekcje współbieżne).
5. **Ewolucja szwu tylko przez default methods**, wymuszona bramką binarnej kompatybilności; koszt = ręczna propagacja
   przez wszystkie wrappery i testkit (brak mechanizmu automatycznego).
6. Potwierdzenie tez repo-map: launcher jako hub ServiceLoader (§3 ⚠️ runtime coupling) — rejestracja
   `OpenTestReportGeneratingListener` i `UniqueIdTrackingListener` jest niewidoczna w grafie importów; strefa
   `platform-reporting` 🟠 (§4) — „format częściowo generowany (`unknown`)" doprecyzowane: format zamrożony przez XSD +
   fixtury, schemy OTR z zewnętrznej zależności shadowanej do jara.

## Historical Context (from prior changes)

- `context/archive/` zawiera tylko README — brak wcześniejszych zarchiwizowanych zmian.
- `context/map/repo-map.md` (oraz artefakty terytorium/struktury/kontrybutorów) — jedyny wcześniejszy artefakt
  analityczny; niniejsze badanie potwierdza i doprecyzowuje jego tezy §3 (runtime coupling, sprzężenie „przez
  regenerację") i §4 (strefa `platform-reporting` 🟠).
- `context/foundation/lessons.md` — nie istnieje (brak przyjętych lekcji zespołowych do uwzględnienia).

## Related Research

- `context/map/repo-map.md` — mapa onboardingowa (terytorium/struktura/kontrybutorzy)
- Brak innych `research.md` w `context/changes/**` i `context/archive/**`.

## Open Questions

1. **[U]** Czy `DocumentWriter` z `org.opentest4j.reporting` serializuje współbieżne `append`? (Bezpieczeństwo OTR przy
   równoległym wykonaniu zależy od zewnętrznej biblioteki.)
2. **[U]** Czy ścieżki `listTests`/`discover` konsoli i komunikaty fail-fast są pokryte przez `ConsoleLauncherTests`/
   `ExecuteTestsCommandTests`? (Grep daje trafienia; asercje nieprzejrzane.)
3. **[U]** Czy `addTestSource` (8 gałęzi typów źródeł) jest ćwiczone przez suite'y e2e poza `platform-tests` (np.
   `platform-tooling-support-tests`)?
4. **[U]** Mechanizm akceptowania zamierzonych złamań w bramce Roseau (rozszerzenie istnieje; plik accepted-changes nie
   znaleziony).
5. **[U]** Wewnętrzna emisja zdarzeń silników Vintage i Suite (implementują `TestEngine` bezpośrednio, nie przez
   `NodeTestTask`) — nie prześledzona linia po linii; zasilają ten sam łańcuch `EngineExecutionListener`.
6. **[U]** Realne liczby pokrycia (instrumentacja) — analiza była statycznym mapowaniem testów, bez uruchamiania;
   pokrycie pośrednie przez `jupiter-tests/` nie było śledzone.

## Follow-up Research 2026-07-04: weryfikacja twierdzeń strukturalnych (ast-grep)

Wszystkie twierdzenia strukturalne raportu (liczby call-site'ów, „tylko tutaj", „zawsze przez X", liczności metod i
gałęzi, powtarzające się kształty wywołań) zweryfikowano wzorcami `ast-grep` 0.44.0; każdy wynik zerowy potwierdzono
klasycznym grepem, żeby odróżnić realny brak wystąpień od złego wzorca. Korekty naniesiono w tekście powyżej
(oznaczone „korekta/doprecyzowanie po ast-grep").

### Werdykty

| #      | Twierdzenie                                                                                                              | Werdykt                        | Dowód (file:line)                                                                                                                                                                                                                                                                                                                                                                                                                             |
|--------|--------------------------------------------------------------------------------------------------------------------------|--------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| S1     | Wszystkie warianty `Launcher.execute` zbiegają do `DefaultLauncher.execute(LauncherExecutionRequest)`                    | ✅ potwierdzone                 | 3 metody interfejsu (`Launcher.java:111,132,162`); oba warianty varargs budują `LauncherExecutionRequestBuilder.request(...)` i wołają `execute(executionRequest)` (`DefaultLauncher.java:93-112`), stamtąd do prywatnego `execute` (`:115-139`); `DelegatingLauncher.java:53-71` forwarduje                                                                                                                                                  |
| S2     | Dokładnie 2 rejestracje SPI `TestExecutionListener` w `src/main`                                                         | ✅ potwierdzone                 | `junit-platform-launcher/.../META-INF/services/...TestExecutionListener` → `UniqueIdTrackingListener`; `junit-platform-reporting/...` → `OpenTestReportGeneratingListener`; trzeci plik to fixture testowa (`platform-tests/src/test/resources/testservices/...`)                                                                                                                                                                             |
| S3     | `ExecutionListenerAdapter` jedynym punktem tłumaczenia `TestDescriptor`→`TestIdentifier`                                 | 🔶 doprecyzowane               | Produkcyjne call-site'y `TestIdentifier.from`: tylko `ExecutionListenerAdapter.java:40` (runtime, testy dynamiczne) i `TestPlan.java:94` (jednorazowo przy budowie planu). Adapter jest jedyny **w trakcie wykonania**; plan statyczny tłumaczy `TestPlan.from`                                                                                                                                                                               |
| S4     | Adapter przekazuje ten sam `TestExecutionResult` bez kopiowania                                                          | ✅ potwierdzone                 | `ExecutionListenerAdapter.java:56-58` — parametr `testExecutionResult` przekazany referencyjnie; 6 callbacków, wszystkie forwardują bez transformacji payloadu                                                                                                                                                                                                                                                                                |
| S5     | Zdarzenia „finish" w odwróconej kolejności, „start" w oryginalnej (oba kompozyty)                                        | 🔶 doprecyzowane               | `IterationOrder.REVERSED` **tylko** dla: `executionFinished` w `CompositeEngineExecutionListener` (`:59`) oraz `executionFinished` (eager `:68`, zwykłe `:71`) i `testPlanExecutionFinished` (`:85`) w `CompositeTestExecutionListener`. `executionSkipped`, `reportingEntryPublished`, `fileEntryPublished`, `dynamicTestRegistered` — ORIGINAL (`CompositeEngineExecutionListener.java:39-73`, `CompositeTestExecutionListener.java:45-99`) |
| S6     | Oba kompozyty wyciszają wyjątki przez `rethrowIfUnrecoverable`                                                           | ✅ potwierdzone                 | `CompositeTestExecutionListener.java:111`, `CompositeEngineExecutionListener.java:85`; ten sam kształt też w `NodeTestTask.java:205,220` i `EngineExecutionOrchestrator.java:262` (38 call-site'ów w repo ogółem)                                                                                                                                                                                                                             |
| S7     | Eager listenery notyfikowane przed zwykłymi przy `executionFinished`                                                     | ✅ potwierdzone                 | `CompositeTestExecutionListener.java:68` (eager, REVERSED) przed `:71` (zwykłe, REVERSED); analogicznie start: `:59` przed `:62`                                                                                                                                                                                                                                                                                                              |
| S8     | Predykat aborted Jupitera = `TestAbortedException.class::isInstance` w `OpenTest4JAwareThrowableCollector:29`            | ❌ obalone (skorygowane)        | `:29` to **domyślna** fabryka `HierarchicalTestEngine` (`:115-117`); Jupiter nadpisuje ją w `JupiterTestEngine.java:99-100` → `JupiterThrowableCollectorFactory.java:34` → `OpenTest4JAndJUnit4AwareThrowableCollector.java:48-56`: `TestAbortedException` LUB JUnit-owe 4 `AssumptionViolatedException` (gdy ładowalna)                                                                                                                      |
| S9/S10 | `reportCompletion`: skipped→`executionSkipped`, inaczej `toTestExecutionResult`+`executionFinished`; syntetyzowany start | ✅ potwierdzone                 | `NodeTestTask.java:209` (skipped), `:217` (`toTestExecutionResult` → `node.nodeFinished`), `:224` (→ listener), `:213-214` (syntetyczny start z komentarzem kontraktowym; korekta z `:212-215`)                                                                                                                                                                                                                                               |
| S11    | `TestPlan`: `ConcurrentHashMap` + zsynchronizowane sety                                                                  | ✅ potwierdzone                 | `TestPlan.java:64` (`synchronizedSet`), `:65-66` (`new ConcurrentHashMap<>(32)`), `:127` (`synchronizedSet`). Uwaga metodyczna: wzorzec `new ConcurrentHashMap<$$$>()` dał fałszywe zero (konstruktor ma argument `32`) — wykryte grepem                                                                                                                                                                                                      |
| S12    | Kolekcje współbieżne w listenerach terminalnych                                                                          | ✅ potwierdzone                 | `XmlReportData.java:41-45` (5× CHM), `TreePrintingListener.java:36`, `OpenTestReportGeneratingListener.java:111-112` (`AtomicInteger`+CHM), `MutableTestExecutionSummary.java:48-63` (12× `AtomicLong` + `synchronizedList`)                                                                                                                                                                                                                  |
| S13    | Konsola zawsze rejestruje `SummaryGeneratingListener`                                                                    | ✅ potwierdzone                 | `ConsoleTestExecutor.registerListeners` — bezwarunkowe `new SummaryGeneratingListener()` z komentarzem „always register summary generating listener"; details listener opcjonalny (switch z `Optional.empty()` dla SUMMARY/NONE)                                                                                                                                                                                                              |
| S14    | `assertEmpty()` — zero referencji w testach platform-tests                                                               | ❌ obalone (skorygowane)        | ast-grep `$X.assertEmpty()`: 10 produkcyjnych call-site'ów (jupiter/vintage) + **1 w platform-tests**: `CloseablePathTests.java:129` (użycie utilitarne, nie test behawioralny). Twierdzenie osłabione do „brak testu behawioralnego"                                                                                                                                                                                                         |
| S15    | `LinkageError` — 0 trafień w `DefaultLauncherTests`                                                                      | ✅ potwierdzone                 | `grep -c` = 0; jedyny plik testowy z `LinkageError` to `ClasspathAlignmentCheckerTests.java` (checker w izolacji — zgodnie z tezą raportu)                                                                                                                                                                                                                                                                                                    |
| S16    | 132 pliki golden konsoli                                                                                                 | ✅ potwierdzone                 | `find ... -name '*.out.txt'` policzone do 132 plików                                                                                                                                                                                                                                                                                                                                                                                          |
| S17    | Brak scenariuszy skipped/aborted w testach OTR                                                                           | ✅ potwierdzone                 | grep `kipped\|borted\|ABORTED` w `OpenTestReportGeneratingListenerTests.java` = 0 trafień                                                                                                                                                                                                                                                                                                                                                     |
| S18    | Throw-path `fileEntryPublished` nietestowany; stub istnieje, nie jest wołany                                             | ✅ potwierdzone                 | ast-grep `$X.fileEntryPublished($$$)` w obu plikach testowych kompozytów: 0 wywołań; grep potwierdza — jedyne trafienie to **definicja** stubu (`CompositeEngineExecutionListenerTests.java:173`), brak call-site'u                                                                                                                                                                                                                           |
| S19    | Brak dedykowanych klas testowych dla 7 klas                                                                              | ✅ potwierdzone                 | `find ... -name '<X>Tests.java'` = 0 dla: `OutcomeDelayingEngineExecutionListener`, `OpenTest4JAwareThrowableCollector`, `TreePrintingListener`, `Style`, `TestExecutionResult`, `ServiceLoaderRegistry`, `GitInfoCollector`                                                                                                                                                                                                                  |
| S20    | `removeInternal`/`removeSubtree` w testach tylko mock-verify                                                             | ✅ potwierdzone + doprecyzowane | Call-site'y `removeInternal`: `InternalTestPlan.java:66`, `MemoryCleanupListener.java:66` (produkcja), `MemoryCleanupListenerTests.java:134` (`verify(testPlan)` — mock). `removeSubtree` jest prywatna (`TestPlan.java:142`), wołana tylko z `:134` i `:147` — ast-grep dał zero dla wzorca z receiverem (this-call), grep rozstrzygnął                                                                                                      |
| S21    | `addTestSource` ma 8 gałęzi typów źródeł                                                                                 | ✅ potwierdzone (korekta linii) | 8× `instanceof`: `OpenTestReportGeneratingListener.java:266,269,274,282,287,290,295,298` (Composite/Class/Method/ClasspathResource/Package/File/Directory/Uri); zakres metody `:265-299`, nie `:260-301`. `case ABORTED` w `convertStatus` na `:355` — zgodnie z raportem                                                                                                                                                                     |
| S22    | „4 kompozyty/delegaty" do aktualizacji przy nowym callbacku                                                              | 🔶 doprecyzowane               | Dokładnie 4 klasy forwardujące w `launcher/core`: `CompositeEngineExecutionListener:27`, `DelegatingEngineExecutionListener:22`, `CompositeTestExecutionListener:28`, `ExecutionListenerAdapter:28` (adapter **wliczony** w 4, nie osobno jak sugerowała recepta). Subklasy `Delegating…`: `StackTracePruning…:31`, `OutcomeDelaying…:28`, `MemoryCleanupListener:30` — nadpisują wybiórczo                                                   |
| S23    | ~5 warstw wrapperów między `NodeTestTask` a listenerem użytkownika                                                       | ✅ potwierdzone                 | Łańcuch: `StackTracePruning` → `OutcomeDelaying` → `CompositeEngineExecutionListener` → `ExecutionListenerAdapter` → `CompositeTestExecutionListener` = 5 (+ opcjonalny `MemoryCleanupListener`)                                                                                                                                                                                                                                              |
| S24    | `ExecutionListenerAdapter` ma 6 callbacków, wszystkie testowane                                                          | ✅ potwierdzone                 | 6 `@Override` w `ExecutionListenerAdapter.java:39-69` (dynamicTestRegistered, executionStarted, executionSkipped, executionFinished, reportingEntryPublished, fileEntryPublished); `ExecutionListenerAdapterTests.java:57-110` pokrywa wszystkie 6                                                                                                                                                                                            |

### Wnioski metodyczne

- **2 twierdzenia obalone** (S8 — predykat Jupitera; S14 — „zero referencji" `assertEmpty`), **4 doprecyzowane**
  (S3, S5, S20, S22), **reszta potwierdzona**. Wszystkie korekty naniesione w tekście głównym.
- Dwa fałszywe zera ast-grep wykryte grepem: `new ConcurrentHashMap<$$$>()` nie łapie konstruktora z argumentem
  (`new ConcurrentHashMap<>(32)`), a wzorzec z receiverem `$X.removeSubtree($$$)` nie łapie wywołań bez receivera
  (this-call). Lekcja: każde zero z ast-grep wymaga kontroli klasycznym grepem.
