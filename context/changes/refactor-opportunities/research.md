---
date: 2026-07-04T13:23:43+0200
researcher: Karol Łukiewicz (z Claude Code)
git_commit: e77bf66201efd980ea0ce75d3e98df54ca547687
branch: kl/10x-architect
repository: junit-framework
topic: "Refactor opportunities: które problemy z analizy reporter-analysis warto naprawić, w jakim kształcie i w jakiej kolejności"
tags: [ research, codebase, refactoring, platform-launcher, platform-reporting, platform-console, listeners, technical-debt ]
status: complete
last_updated: 2026-07-04
last_updated_by: Karol Łukiewicz (z Claude Code)
---

# Research: Refactor opportunities na ścieżce raportowania wyników

**Date**: 2026-07-04T13:23:43+0200
**Researcher**: Karol Łukiewicz (z Claude Code)
**Git Commit**: `e77bf66201efd980ea0ce75d3e98df54ca547687`
**Branch**: `kl/10x-architect`
**Repository**: junit-framework

## Research Question

Analiza `context/changes/reporter-analysis/research.md` dokumentuje dług techniczny i ryzyka strukturalne na ścieżce
raportowania wyników. Ta zmiana odpowiada na pytanie, które tamta analiza celowo zostawiła otwarte: **które** z tych
problemów warto naprawić, w jakim docelowym kształcie i w jakiej kolejności. Metoda: inwentarz problemów → klasyfikacja
kandydatów (kandydat = naprawa zmieniłaby strukturę kodu) → trzy równoległe osie badania per kandydat (obecny kształt /
historia i intencjonalność / wykonalność migracji) → ranking refactor opportunities z trade-offami. Wyłącznie
eksploracja — żadna decyzja nie zapada w tym dokumencie; ranking jest propozycją dla osobnej sesji planowania.

## Summary

Z 13 problemów odnotowanych w raporcie bazowym **5 zakwalifikowało się jako kandydaci strukturalni**; po badaniu
trzech osi **2 kandydatów odrzucono jako świadome, nośne decyzje architektoniczne** (centralizacja testów,
ServiceLoader), a **3 weszły do rankingu**:

1. **K1 — deduplikacja rdzenia forwardingu w łańcuchu listenerów** (`launcher/core`): każdy z wrapperów powstał
   świadomie, ale ich *suma* — ceremonia „nowy callback = 100 plików w jednym commicie" (precedens `fileEntryPublished`,
   `dbd4e2ea2`) — to złożoność przypadkowa, której nikt nigdy nie zważył. Zmiana czysto wewnętrzna (klasy
   package-private, poza bramką Roseau), z mocnymi osłonami testowymi i jasnym pierwszym krokiem.
2. **K5 — domknięcie ścieżki regeneracji golden files konsoli**: strategia fixtur jest świadoma i ma wbudowane
   mechanizmy tolerancji, ale narzędzia bulk-regeneracji nie dorobiono się przez 9 lat — każda zamierzona zmiana
   wyjścia to ręczna edycja 20–50 plików. Mały, odwracalny ruch wyłącznie w infrastrukturze testowej.
3. **K2 (warunkowo) — opt-in serializujący dispatcher zdarzeń**: współbieżna notyfikacja to świadoma decyzja z 2018,
   ale badanie ujawniło, że **dwa shipowane listenery są po cichu nie-thread-safe** wobec własnego kontraktu
   (`VerboseTreePrintingListener`, `UniqueIdTrackingListener`). Zaostrzenie kontraktu jest kompatybilne; istnieje
   gotowy wzorzec feature-flag. Rekomendacja warunkowa — tańszą alternatywą jest punktowe utwardzenie dwóch klas.

Badanie **rozstrzygnęło też otwarte pytanie raportu bazowego o bramkę Roseau**: mechanizm akceptowania zamierzonych
złamań istnieje w pluginie (`accepted-breaking-changes.csv` przez flagę `--ignored`), ale plik nie istnieje w repo —
zawór jest podłączony i nieużywany; dodatkowo `config.yaml` wyklucza z diffu wszystko oznaczone `@API(INTERNAL)`.

---

## Inwentarz problemów i klasyfikacja kandydatów (audyt)

Wszystkie problemy odnotowane w `reporter-analysis/research.md`, niezależnie od etykiety. **KANDYDAT** = naprawa
zmieniłaby strukturę kodu; pozostałe zachowano jako wejście do oceny wykonalności i kosztu.

| #   | Problem (źródło w raporcie bazowym)                                                                                     | Klasyfikacja                                                                                  |
|-----|-------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------|
| P1  | Klaster nieprzetestowanych gałęzi `OpenTestReportGeneratingListener` (§2.1)                                             | NIE-kandydat — luka testowa; wejście do wykonalności (brak osłon OTR)                         |
| P2  | Pokrycie wyłącznie tranzytywne 4 klas; `assertEmpty()` bez testu behawioralnego (§2.2)                                  | NIE-kandydat — luka testowa; kruche osłony wokół refaktoru                                    |
| P3  | Throw-path `fileEntryPublished` nietestowany; wzorzec „callback nie dziedziczy testów odporności" (§2.3)                | NIE-kandydat jako luka; wzorzec zasila K1                                                     |
| P4  | Mutacje `TestPlan` tylko mock-verify; brak testu współbieżnego `addInternal` (§2.4)                                     | NIE-kandydat — luka testowa                                                                   |
| P5  | Nieprzetestowane ścieżki błędów orkiestratora / `NodeTestTask` / `UniqueIdTrackingListener` (§2.5)                      | NIE-kandydat — luka testowa                                                                   |
| P6  | Zamrożenie formatów przez fixtury — podatek od każdej zmiany (§2.6)                                                     | **KANDYDAT K5** (graniczny: struktura infrastruktury testowej)                                |
| P7  | Thread-safety `DocumentWriter` i polityka wersji schem OTR = unknown, zewnętrzne (§2.7)                                 | NIE-kandydat — ryzyko zewnętrzne; wejście do oceny K2                                         |
| P8  | Wysoka ceremonia ewolucji szwu listenerów (§2.8)                                                                        | **KANDYDAT K1**                                                                               |
| P9  | Brak globalnej serializacji zdarzeń; thread-safety zepchnięta na każdy listener terminalny (Summary, faza E, Insight 4) | **KANDYDAT K2**                                                                               |
| P10 | ~5 warstw wrapperów na ścieżce zdarzenia (Summary, S23)                                                                 | składnik **K1**                                                                               |
| P11 | Testy poza modułami produkcyjnymi — wszystko w `platform-tests/` (Detailed Findings [E]; repo-map §2)                   | **KANDYDAT K3**                                                                               |
| P12 | Runtime coupling przez ServiceLoader niewidoczny w grafie importów (Insight 6; repo-map §3)                             | **KANDYDAT K4**                                                                               |
| P13 | Mechanizm accepted-changes bramki Roseau nieznaleziony (§2.8 [U])                                                       | NIE-kandydat — luka wiedzy o ograniczeniu; **rozstrzygnięta** (patrz „Ustalenia przekrojowe") |

---

## Ustalenia przekrojowe (CI, bramki, osłony)

- **[E]** CI: `ci.yml` fan-out na reużywalne workflowy; Build = 3 joby OS (Linux/Windows/macOS), pełen zestaw testów
  przez `build` → `check` na każdym OS (`.github/workflows/ci.yml:25-66`, `.github/workflows/_build.yml:12,41-55`,
  `.github/actions/main-build/action.yml:7`).
- **[E]** Bramka Roseau (odpowiedź na otwarte pytanie P13): plugin podłącza
  `gradle/config/roseau/accepted-breaking-changes.csv` przez flagę `--ignored` **jeśli plik istnieje**
  (`gradle/plugins/backward-compatibility/src/main/kotlin/junitbuild.backward-compatibility.gradle.kts:78-82`,
  `.../roseau/RoseauDiff.kt:81-83`) — **pliku obecnie nie ma w repo** (w `gradle/config/roseau/` jest tylko
  `config.yaml`). `config.yaml` wyklucza z diffu wszystko z adnotacją `@API(status = INTERNAL)`. Bramka wpięta w
  `check` (każdy `build`, każdy OS), baseline 6.1.0 z Maven Central, wyłączana offline.
- **[E]** Klasy forwardujące K1 są **package-private bez żadnej adnotacji `@API`**
  (`CompositeEngineExecutionListener.java:27`, `CompositeTestExecutionListener.java:28`,
  `DelegatingEngineExecutionListener.java:22`, `ExecutionListenerAdapter.java:28`) — poza powierzchnią API i poza
  zasięgiem bramki Roseau.
- **[E]** Bramka pokrycia: `jacocoRootCoverageVerification` z agregatem `minimum = 0.90`, jawnie opisana jako sanity
  check agregacji i **wyłączana przy włączonym Predictive Test Selection**
  (`gradle/plugins/common/src/main/kotlin/junitbuild.jacoco-aggregation-conventions.gradle.kts:20-33`). Nowe testy
  charakteryzacyjne mogą jej tylko pomóc.
- **[E]** Retry testów ×2 na CI; równoległość przez Develocity Test Distribution / PTS, nie `maxParallelForks`
  (`junitbuild.testing-conventions.gradle.kts:87-114`).

---

## Detailed Findings — kandydaci

### K1 — Ceremonia ewolucji szwu listenerów i warstwowanie wrapperów

**Obecny kształt (z dowodami)**

- **[E]** `CompositeEngineExecutionListener` implementuje 6 callbacków `EngineExecutionListener` mechanicznie
  identycznymi ciałami (`CompositeEngineExecutionListener.java:37-76`); każde ciało niesie trzy decyzje per callback:
  lambdę, `IterationOrder` (ORIGINAL dla zdarzeń startowych, REVERSED dla kończących — `:59` vs `:53`) i supplier
  opisu do logowania błędów. `CompositeTestExecutionListener` — 8 callbacków w tym samym wzorcu, plus podwójny
  dispatch `executionStarted/Finished` (najpierw `EagerTestExecutionListener`, potem zwykłe;
  `CompositeTestExecutionListener.java:57-74`, interfejs wewnętrzny `:118-124`).
- **[E]** **Korekta względem raportu bazowego**: generyczny helper dispatchu *istnieje* — `notifyEach(listeners,
  iterationOrder, consumer, description)` z try/catch, `rethrowIfUnrecoverable` i `logger.warn` — ale jest
  **zduplikowany niemal verbatim jako `private static` w obu kompozytach**
  (`CompositeEngineExecutionListener.java:78-90`, `CompositeTestExecutionListener.java:104-116`). Jedyny współdzielony
  element to enum `IterationOrder` (`IterationOrder.java:18-35`).
- **[E]** `DelegatingEngineExecutionListener`: 6 jednoliniowych pass-through (`:30-58`); trzy podklasy nadpisują tylko
  to, co je obchodzi (StackTracePruning 1 metodę `:37-47`, OutcomeDelaying 3 `:45-76`, MemoryCleanup 2 `:41-51`) —
  **[I]** baza delegująca istnieje właśnie po to, żeby podklasy nie forwardowały reszty, ale sama baza musi być
  edytowana przy każdym nowym callbacku. `ExecutionListenerAdapter`: 6 metod tłumaczących
  `TestDescriptor`→`TestIdentifier` (`:38-68`).
- **[E]** Montaż łańcucha zlokalizowany w `EngineExecutionOrchestrator`: `buildEngineExecutionListener` (`:141-158`,
  z opcjonalnym `MemoryCleanupListener`, domyślnie off), owinięcie w `StackTracePruning…` (`:193-201`, domyślnie on),
  per-engine `OutcomeDelaying…` (`:253-254`, zawsze). **Korekta kolejności względem raportu bazowego**: zdarzenia z
  silnika trafiają najpierw do `OutcomeDelaying`, potem `StackTracePruning` → [`MemoryCleanup`] →
  `CompositeEngineExecutionListener` → `ExecutionListenerAdapter` → `CompositeTestExecutionListener` → listenery
  terminalne. Dwie warstwy są warunkowe.
- **[E]** Lustro testkitu przy dodaniu jednego callbacku silnika: `ExecutionRecorder` (`:48-95`), `EventType`
  (`:28-74`), `Event` (`:51-124`), `Events` (`:158-236`), `EventStatistics` (`:58-138`), `EventConditions` (~28
  fabryk) — **[I]** 5–6 klas testkitu (publiczne API MAINTAINED) na callback, ponad 4 klasy forwardujące i
  zainteresowane podklasy.
- **[E]** Dwa interfejsy mają równoległe zestawy 6 callbacków (różnica: typ parametru i 2 metody planu po stronie
  launchera) — `EngineExecutionListener.java:52-162`, `TestExecutionListener.java:86-202`.

**Werdykt intencjonalności: ROZSZCZEPIONY — pojedyncze dekoratory świadome, ceremonia jako całość przypadkowa.**

- **[E]** Każdy wrapper powstał osobno, dla konkretnej funkcji, na przestrzeni dekady: `ExecutionListenerAdapter` —
  `961fd4734` (2016-01, rdzeń projektu); `OutcomeDelaying` + baza `Delegating…` — `121b4439a` (2019-09, raportowanie
  awarii silnika, #1909); `CompositeTestExecutionListener` + `ListenerRegistry` — `03db7151f` (2021-01);
  `CompositeEngineExecutionListener` — `77e863ce7` (2022-04, kompozycja suite; w tym commicie także komentarz o prawie
  Hyruma, do dziś w `EngineExecutionOrchestrator.java:98-99`); `StackTracePruning` — `b41ae6965` (2023-05, #3247);
  `MemoryCleanup` — `795d3d444` (2026-04, #5588).
- **[E]** Precedens kosztu: `fileEntryPublished` wjechał **jednym atomowym commitem `dbd4e2ea2` (2024-11-26, #4138):
  100 zmienionych plików, +1376/−233** — oba interfejsy, 4 klasy forwardujące, 7 klas testkitu, 4 printery konsoli,
  JFR listener.
- **[U]** Czy generyczny mechanizm dispatchu był kiedykolwiek rozważany/odrzucony — brak śladu w commitach, issue,
  docs. Słaby kontrsygnał **[I]**: `b06e0529e` (2025-12, #5202) inwestuje w testowanie ręcznego forwardingu zamiast go
  zastępować.

**Wykonalność migracji**

- **[E]** Zmiana czysto wewnętrzna: package-private, poza Roseau, ograniczona do jednego modułu Gradle — każdy commit
  niezależnie odwracalny, zero wpływu na API downstream.
- **[E]** Osłony mocne na kompozytach i adapterze: `CompositeTestExecutionListenerTests` pinuje wyciszanie wyjątków
  per callback (9 testów), rethrow OOM bez logowania (`:123,:139`), throw-path eager listenerów (`:101,:112`) i
  odwróconą kolejność finished przez Mockito InOrder (`:154`); `CompositeEngineExecutionListenerTests` lustrzanie
  (kolejność `:96`); `ExecutionListenerAdapterTests` — wszystkie 6 callbacków (`:57-110`).
- **[E]** **Luka osłon**: nie istnieje żaden test na poziomie orkiestratora pinujący *kolejność złożonego
  łańcucha 5 warstw* (brak pliku `*OrchestratorTests`); gałęzie `LinkageError`/OOM w `executeEngine` (`:261-274`)
  nieprzetestowane. Gotowy harness charakteryzacyjny istnieje: testkitowy `ExecutionRecorder` — publiczny
  `EngineExecutionListener` nagrywający pełne strumienie zdarzeń (`ExecutionRecorder.java:36-37`).
- **Pierwszy krok-prerekwizyt**: test charakteryzacyjny `EngineExecutionOrchestratorTests`
  (platform-tests, pakiet `org.junit.platform.launcher.core`) utrwalający uporządkowany strumień zdarzeń przez
  zmontowany łańcuch — w tym wariant z rzucającym silnikiem (opóźniony wynik OutcomeDelaying) i pruning on/off —
  zanim dotknie się którejkolwiek z 4 klas.

### K2 — Model współbieżności dostarczania zdarzeń

**Obecny kształt (z dowodami)**

- **[E]** Kontrakt na `TestExecutionListener` (STABLE 1.0): tylko `testPlanExecutionStarted/Finished` z tego samego
  wątku; „All other methods could be called from different threads concurrently" (`TestExecutionListener.java:64-68`).
  **Napięcie w javadocu**: kilkanaście linii wyżej ten sam dokument mówi „All TestExecutionListener methods are called
  sequentially" (`:32-35`) — **[I]** „sequentially" odnosi się do iteracji po zarejestrowanych listenerach, nie do
  serializacji między wątkami, ale oba akapity czyta się jako sprzeczne. `EngineExecutionListener` **nie ma żadnego
  kontraktu wątkowości** (pełen odczyt `EngineExecutionListener.java:1-164`).
- **[E]** Listenery samobroniące się (własna maszyneria współbieżności): `XmlReportData` (5× CHM, `:41-45`),
  `OpenTestReportGeneratingListener` (`:111-112`), `MutableTestExecutionSummary` (`:48-64`), `TreePrintingListener`
  (`:36`; `TreeNode` 3× `ConcurrentLinkedQueue`, `:39-41`), `FlightRecordingExecutionListener`
  (pakiet `launcher.jfr`, CHM `:45`), `TestPlan` (`:64-66,126-127`).
- **[E]** **Nowe znalezisko — listenery po cichu nie-thread-safe wobec własnego kontraktu**:
  `VerboseTreePrintingListener` — zwykły `ArrayDeque<Long> frames` push/pop w `executionStarted/Finished`
  (`VerboseTreePrintingListener.java:37,48,64,73,91,105`); `UniqueIdTrackingListener` — zwykły `ArrayList<String>`
  z `add` w `executionFinished` (`UniqueIdTrackingListener.java:135,160-165,176`). **[I]** Oba ulegają korupcji przy
  wykonaniu równoległym. `FlatPrintingListener`/`TestFeedPrintingListener` — stan bezpieczny, ale wieloliniowy output
  może się przeplatać między wątkami (nic nie serializuje sekwencji `println`).
- **[E]** Brak jakiejkolwiek abstrakcji serializacji/kolejkowania w łańcuchu (grep locks/queues po launcher core,
  reporting, console; jedyny `synchronized` w launcher core to tworzenie katalogów —
  `HierarchicalOutputDirectoryCreator.java:58`). **[I]** Naturalny punkt przechwycenia już istnieje: wszystkie
  zdarzenia przechodzą przez `notifyEach` obu kompozytów.

**Werdykt intencjonalności: ROZSZCZEPIONY — zachowanie świadome, dokumentacja retrofitowana.**

- **[E]** Wykonanie równoległe: `2f3440e0f` (2018-06, 5.3.0-M1) z treścią commita „a number of TestExecutionListeners
  have been made thread-safe" — zespół świadomie zaakceptował współbieżną notyfikację i utwardził *własne* listenery,
  ale nie zapisał kontraktu na interfejsie.
- **[E]** Kontrakt w javadocu dopisano 4+ lata później: `4a87980a4` (2022-10), wywołane pytaniem użytkownika
  (issue #2539, Apache Ant, 2021-01), na które Marc Philipp odpowiedział opisem istniejącej semantyki jako faktu.
- **[U]** Czy serializujący dispatcher / kolejka zdarzeń były kiedykolwiek rozważane — brak śladu.

**Wykonalność migracji**

- **[E]** Kontrakt *pozwala* na współbieżność, ale jej nie *obiecuje* — zaostrzenie (serializacja) jest kompatybilne
  kontraktowo, poluzowanie nie. **[I]** Jedyne ryzyko zgodności to konsumenci w duchu prawa Hyruma zależni od
  tożsamości wątku dostarczającego zdarzenia (thread-locals).
- **[E]** `ParallelExecutionIntegrationTests` asertuje liczby zdarzeń i nazwy wątków, **nie** serializację ani
  globalny porządek (`:99-113,181-186,208-243`) — dispatcher by ich nie złamał, ale też nic nie wykryje regresji
  porządku dostarczania. Brak testu współbieżnego wywołania *użytkowego* listenera.
- **[E]** Gotowy wzorzec dla opt-in: klucze `LauncherConstants` czytane przez orkiestrator — `DRY_RUN` (`:185` →
  orkiestrator `:117`), `STACKTRACE_PRUNING_ENABLED` (`:195` → `:195-198`, już dziś warunkowo owija listener),
  `MEMORY_CLEANUP_ENABLED` (`:297` → `:154-158`). Jeden wrapper, jeden klucz, domyślnie off — w pełni odwracalne.
- **Pierwszy krok-prerekwizyt**: test (platform-tests) rejestrujący celowo nie-thread-safe nagrywający listener pod
  równoległym Jupiterem i asertujący, że zdarzenia *są* dziś dostarczane współbieżnie (tożsamość wątków, wzorzec
  `ThreadReporter` z `ParallelExecutionIntegrationTests`) — utrwalenie obecnego zachowania w obu kierunkach.

### K3 — Centralizacja testów poza modułami produkcyjnymi

**Obecny kształt (z dowodami)**

- **[E]** **Doprecyzowanie względem raportu bazowego**: wszystkie 14 modułów kodowych *ma* katalog `src/test`, ale w
  13 z nich jest wyłącznie README: „For compatibility with the Eclipse IDE, the tests for this module are in the
  `platform-tests` project" (`junit-platform-launcher/src/test/README.md:1`). Wyjątek: **junit-vintage-engine trzyma
  19 realnych klas testowych w `src/test`** (+69 plików testFixtures). 8 modułów ma zasiedlone `src/testFixtures`.
- **[E]** Wiring bez JPMS-owych sztuczek: zero `--patch-module`/`--add-opens` w konfiguracji testów (grep po
  `gradle/`, `platform-tests/`, `jupiter-tests/` pusty); dostęp whitebox przez **parytet pakietów na classpathcie**
  (testy w pakietach produkcyjnych, np. `platform-tests/.../launcher/core/CompositeEngineExecutionListenerTests.java`).
  `platform-tests` zależy od modułów + ich testFixtures (`platform-tests.gradle.kts:32-59`), ma specjalne taski
  (`testWoodstox` `:124-133`, tag junit4).

**Werdykt intencjonalności: ŚWIADOME OGRANICZENIE (decyzja nośna).**

- **[E]** Układ pierwotny, nie migracja: `950bd890c` (2015-12-03) „introduce new subproject junit-tests and moved
  existing tests over — #24"; issue #24 wymienia to jako punkt checklisty przygotowania repo do fazy alpha. Rename na
  platform-tests: `e6a65acc0` (2016-06). `jupiter-tests` (2024-08, `10dd4002f`+) z jawnym uzasadnieniem w PR #3920:
  testy w `junit-jupiter-engine` nie mogły używać parametryzacji, bo tworzyłoby to **cykliczną zależność projektów w
  Eclipse IDE** — rozszerzenie istniejącego wzorca platform-tests, nie nowy pomysł.

**Wykonalność / dlaczego odpada**: naprawa oznaczałaby odwrócenie dwukrotnie potwierdzonej decyzji (2015, 2024) z
udokumentowanym powodem, który nadal obowiązuje (cykle zależności projektowych). „Problem" z raportu bazowego to w
istocie pułapka nawigacyjna dla nowych osób — adresowalna dokumentacyjnie (README już istnieją), nie strukturalnie.

### K4 — Runtime coupling przez ServiceLoader

**Obecny kształt (z dowodami)**

- **[E]** ServiceLoader ograniczony do dwóch package-private klas (`ServiceLoaderRegistry.java:30-63`,
  `ServiceLoaderTestEngineRegistry.java:33`); `LauncherFactory` spina 5 SPI (`LauncherFactory.java:150-210`);
  deklaracje `uses`/`provides` w module-info launchera (`:39-47`) i reportingu (`:32-36`).
- **[E]** **„Naprawa" już jest shipnięta jako opt-in**: `LauncherConfig` (STABLE 1.7) daje pełną jawną rejestrację —
  `addTestEngines` (`:281`), `addTestExecutionListeners` (`:325`) itd. — plus toggle auto-rejestracji per kategoria
  (wszystkie domyślnie true, `:181-185`); `LauncherFactory` bramkuje każdy load na tych flagach (`:160-201`). Do tego
  `DEACTIVATE_LISTENERS_PATTERN` (`LauncherConstants.java:142`) i opt-in interceptorów (`:169`).
- **[E]** Osłony dobre: `LauncherFactoryTests` testuje kuratorowany classpath (`withAdditionalClasspathRoot`,
  fixtury `testservices/`), pary on/off dla każdego toggle'a (`:144-352`); `platform-tooling-support-tests` pinuje
  dokładny log runtime'owego ładowania (`standalone/expected-err.txt:1-20`).

**Werdykt intencjonalności: ŚWIADOME OGRANICZENIE (architektura założycielska).**

- **[E]** SPI od pierwszego tygodnia prototypu junit-lambda (`cbf97077b`/`36f0d6266`, 2015-10); `9c963d4a5` (2016-01)
  usuwa abstrakcję rejestru na rzecz ServiceLoadera jako *jedynego* mechanizmu; uzasadnienie w user guide
  (`launcher-api.adoc:3-6`): decoupling wewnętrznych mechanizmów od narzędzi zewnętrznych to deklarowany cel
  Platformy. Niewidoczność w grafie importów **jest zamierzonym efektem**, nie defektem.

**Wykonalność / dlaczego odpada**: nie ma czego migrować — jawna alternatywa istnieje, jest STABLE i przetestowana.
Rezydualne braki (brak `addLauncherInterceptors`, brak per-engine deactivation) to addytywne rozszerzenia API, nie
refaktor. **[I]** Jedyny sensowny ślad do planowania: test ekwiwalencji „launcher bez ServiceLoadera (5 toggle'ów off +
jawna rejestracja) daje identyczny strumień zdarzeń" — dziś testy weryfikują obecność/nieobecność, nie ekwiwalencję.

### K5 — Zamrożenie formatów wyjściowych przez fixtury

**Obecny kształt (z dowodami)**

- **[E]** **Doprecyzowanie względem raportu bazowego**: golden files konsoli *nie* są sztywnym tekstem —
  `ConsoleDetailsTests` porównuje przez `assertLinesMatch` (`:221-224`), a fixtury zawierają linie-regexy
  (`Test run finished after [\d]+ ms`) i markery fast-forward (`>> STACKTRACE >>`) — mechanizm tolerancji wbudowany
  od początku. Matryca `@TestFactory` (metoda × Details × Theme) uruchamia realny `ConsoleLauncher` (`:84-104`).
- **[E]** Mechanizm regeneracji jest **częściowy**: system property
  `org.junit.platform.console.ConsoleDetailsTests.writeResultOut` (`:206-214`, dodany `04422e32d`, 2017-03) zapisuje
  wyjście do temp **tylko dla brakujących** plików; mismatch z istniejącym golden file = ręczna poprawka. Brak
  jakiegokolwiek taska Gradle / README / trybu „update".
- **[E]** OTR: asercje semantyczne, nie tekstowe — XmlUnit z `PlaceholderDifferenceEvaluator`
  (`${xmlunit.ignore}`, `${xmlunit.isNumber}`…), XPath, walidacja schematem `DefaultValidator`
  (`OpenTestReportGeneratingListenerTests.java:59-62,118-186,209-244`). **[I]** `areIdentical` nadal zamraża strukturę
  i kolejność elementów, ale timestampy/host już są abstrahowane.
- **[E]** Legacy XML: walidacja XSD (`XmlReportAssertions.java:29-58`) + asercje joox/XPath — bez golden files.
  Biblioteka approval-testowa (`de.skuzzle.test:snapshot-tests`) **już jest w katalogu wersji**
  (`gradle/libs.versions.toml:17,72-73`), używana przez platform-tooling-support-tests.
- **[E]** Ryzyko końców linii zneutralizowane podwójnie: `.gitattributes:1` (`* text eol=lf`) + normalizacja `\R`;
  testy golden przechodzą na 3 OS w CI.

**Werdykt intencjonalności: ŚWIADOMA STRATEGIA + przypadkowa ceremonia utrzymania.**

- **[E]** Golden files: `571f925ee` (2017-03, Christian Stein) + seria commitów budujących fast-forward markery w tym
  samym miesiącu — kruchość mitygowana z premedytacją od pierwszego tygodnia. Masowe commity `.out.txt` zawsze
  feature-driven (`8f92c8b19` 32 pliki, `e4789f3a1` 48, `33c89c3dc` 20, `291b5427b` 22) — koszt realny, ale
  ograniczony; **9 lat bez narzędzia bulk-regeneracji to warstwa przypadkowa na świadomej strategii**.
- **[E]** XSD Jenkinsa: `1a40920fb` (2016-01, #86) — jawnie zaimportowany jako kontrakt kompatybilności dla formatu,
  który „nie jest formalnie wyspecyfikowany"; 10-letnie zamrożenie **jest funkcją, nie zaniedbaniem**. Nie ruszać.

**Wykonalność migracji**

- **[E]** Żadna nowa abstrakcja porównywania nie jest potrzebna — markery `assertLinesMatch`, placeholdery XmlUnit i
  walidatory schematów już dają punkty tolerancji; brakuje wyłącznie *kompletnej* ścieżki regeneracji. Zmiana
  ograniczona do platform-tests, diffy fixtur review'owalne, pojedynczy revert.
- **Pierwszy krok-prerekwizyt**: rozszerzenie istniejącego `writeResultOut` (`ConsoleDetailsTests.java:206-214`) o
  świadomy tryb overwrite/regenerate (nadal za system property), żeby niezgodne golden files dało się regenerować i
  review'ować jako diff. Dla strony producenta: testy charakteryzacyjne nieprzetestowanych gałęzi OTR
  (`executionSkipped`, konwersja ABORTED) zanim dotknie się kodu reportingu.

---

## Refactor opportunities (ranking — propozycja dla sesji planowania)

### #1 — K1: Deduplikacja rdzenia forwardingu w łańcuchu listenerów

- **Obecny → docelowy kształt**: dziś polityka dispatchu (iteracja, kolejność, wyciszanie wyjątków, opis do logów)
  jest zduplikowana jako `private static notifyEach` w dwóch kompozytach, a forwarding rozpisany ręcznie per callback
  w 4 klasach package-private. Docelowy kształt (nazwany, nie zaprojektowany): **jeden współdzielony rdzeń
  dispatch/forwarding w `launcher/core`** — pojedynczy punkt definiowania polityki iteracji i wyjątków, do którego
  kompozyty i baza delegująca się zwężają. Interfejsy publiczne bez zmian.
- **Dlaczego to miejsce**: koszt długu jest powtarzalny i udowodniony — każdy nowy callback to edycja 4 klas
  forwardujących + 5–6 klas testkitu + printerów (precedens: 100 plików w `dbd4e2ea2`), a interfejs *będzie* dalej
  ewoluował (fileEntryPublished 2024, memory-cleanup 2026). Koszt zmiany niski: klasy poza API (package-private, poza
  Roseau), zlokalizowane w jednym module, z mocnymi testami inwariantów (kolejność REVERSED, wyciszanie, eager).
  Historia mówi wprost: każdy wrapper świadomy, suma nigdy nie zważona — klasyczna złożoność przypadkowa.
- **Uczciwa granica**: refaktor usuwa **wewnętrzną** część ceremonii. Część lustra testkitu, printerów i docs jest
  *inherentna* dla shipowania nowego typu zdarzenia (publiczne API) i żaden refaktor struktury jej nie zlikwiduje.
- **Blast radius**: `junit-platform-launcher/src/main/java/.../launcher/core/` (4 klasy + 3 podklasy delegatów +
  orkiestrator) i `platform-tests` (testy kompozytów/adaptera). Zero API, zero formatów, zero testkitu.
- **Szkic ścieżki inkrementalnej**: (1) test charakteryzacyjny łańcucha na poziomie orkiestratora → (2) wyciągnięcie
  wspólnego `notifyEach`/polityki do jednego miejsca (czysta deduplikacja, zachowanie identyczne) → (3) dopiero potem
  ewentualne zwężanie forwardingu per klasa, commit po commicie, każdy niezależnie odwracalny.
- **Pierwszy krok-prerekwizyt**: `EngineExecutionOrchestratorTests` — charakteryzacja uporządkowanego strumienia
  zdarzeń przez zmontowany 5-warstwowy łańcuch (w tym rzucający silnik i pruning on/off), z użyciem testkitowego
  `ExecutionRecorder` jako harnessu.

### #2 — K5: Domknięcie ścieżki regeneracji golden files konsoli

- **Obecny → docelowy kształt**: dziś `writeResultOut` bootstrapuje tylko *brakujące* fixtury; zamierzona zmiana
  wyjścia konsoli = ręczna edycja 20–50 plików (historycznie do 48). Docelowy kształt: **kompletny, jawny tryb
  regeneracji golden files** (flow approval-testowy: regeneruj → review diff → commit), zbudowany na istniejącym
  mechanizmie; opcjonalnie z użyciem już obecnej w katalogu biblioteki snapshot-tests.
- **Dlaczego to miejsce**: najlepszy stosunek kosztu do zysku w całym zbiorze — zmiana mała, wyłącznie w
  infrastrukturze testowej, bez dotykania produkcji i formatów (XSD zostaje nietknięty — to świadomy kontrakt);
  obniża podatek od *każdej* przyszłej zmiany wyjścia konsoli, także tej z opportunity #1, i od luk fixtur
  wskazanych w raporcie bazowym (brak scenariusza ABORTED i file-entry w golden files).
- **Blast radius**: `platform-tests` (ConsoleDetailsTests + zasoby `console/details/**`); CI bez zmian (testy już
  przechodzą na 3 OS, eol znormalizowany).
- **Szkic ścieżki inkrementalnej**: (1) rozszerzyć `writeResultOut` o tryb overwrite za system property → (2) opis
  w README/CONTRIBUTING → (3) opcjonalnie task Gradle; każdy krok osobno odwracalny.
- **Pierwszy krok-prerekwizyt**: brak twardego prerekwizytu testowego — mechanizm i markery tolerancji już istnieją;
  pierwszym commitem jest samo rozszerzenie trybu (z testem samego mechanizmu).

### #3 (warunkowo) — K2: Opt-in serializujący dispatcher zdarzeń

- **Obecny → docelowy kształt**: dziś thread-safety spoczywa na każdym listenerze terminalnym z osobna — i badanie
  wykazało, że dwa shipowane listenery tego nie spełniają (`VerboseTreePrintingListener`, `UniqueIdTrackingListener`).
  Docelowy kształt (nazwany): **opcjonalny wrapper serializujący notyfikacje** w punkcie, przez który i tak przechodzą
  wszystkie zdarzenia (`notifyEach` kompozytów), za kluczem `LauncherConstants` domyślnie off — wzorem
  `STACKTRACE_PRUNING_ENABLED`/`MEMORY_CLEANUP_ENABLED`.
- **Dlaczego dopiero tu i warunkowo**: zachowanie współbieżne to świadoma decyzja z 2018 (retrofitowana tylko
  dokumentacyjnie), zaostrzenie jest kontraktowo kompatybilne, wzorzec opt-in gotowy — ale **dowód realnego bólu
  użytkowników jest słaby** (jedno pytanie-issue #2539). Tańsza alternatywa adresująca twarde znalezisko: punktowe
  utwardzenie dwóch nie-thread-safe listenerów (bug-fix, nie refaktor — poza zakresem tej zmiany). Opportunity
  strukturalna ma sens, jeśli w planowaniu uznamy, że chcemy zdjąć obowiązek thread-safety z *ekosystemu* listenerów,
  nie tylko z własnych klas.
- **Blast radius**: `launcher/core` (1 nowy wrapper + wpięcie w orkiestrator), `LauncherConstants` (addytywny klucz —
  Roseau-safe), docs; ryzyko Hyruma: konsumenci zależni od tożsamości wątku zdarzenia.
- **Szkic ścieżki inkrementalnej**: (1) test pinujący dzisiejszą współbieżną dostawę → (2) wrapper + klucz
  domyślnie off → (3) dokumentacja; pełna odwracalność (flaga off = stan obecny).
- **Pierwszy krok-prerekwizyt**: test rejestrujący celowo nie-thread-safe listener pod równoległym wykonaniem,
  asertujący dzisiejszą współbieżność dostarczania (żeby zmiana była mierzalna w obu kierunkach).

### Kandydaci rozważeni i odrzuceni

- **K3 — przeniesienie testów do modułów produkcyjnych**: odrzucony. Świadoma decyzja założycielska (issue #24,
    2015) potwierdzona ponownie w 2024 z jawnym uzasadnieniem (PR #3920: cykliczne zależności projektów w Eclipse);
          README-drogowskazy w `src/test` już adresują pułapkę nawigacyjną. Odwracanie tej decyzji nie ma poparcia w
          dowodach. (Ciekawostka do ewentualnego porządkowania: vintage-engine jako jedyny łamie konwencję — 19 testów
          in-module.)
- **K4 — jawność wiązania ServiceLoader**: odrzucony. Architektura założycielska Platformy z udokumentowanym
  uzasadnieniem (decoupling narzędzi od wnętrza); jawna alternatywa (`LauncherConfig`, STABLE 1.7) i wyłączniki już
  istnieją i są przetestowane. Rezydualne braki to addytywne API, nie refaktor struktury.

---

## Code References

Kandydat K1:

- `junit-platform-launcher/src/main/java/org/junit/platform/launcher/core/CompositeEngineExecutionListener.java:37-90` —
  6 callbacków + zduplikowany `notifyEach`
- `junit-platform-launcher/src/main/java/org/junit/platform/launcher/core/CompositeTestExecutionListener.java:57-124` —
  8 callbacków, eager dispatch, drugi `notifyEach`
-
`junit-platform-launcher/src/main/java/org/junit/platform/launcher/core/DelegatingEngineExecutionListener.java:30-58` —
baza pass-through
- `junit-platform-launcher/src/main/java/org/junit/platform/launcher/core/ExecutionListenerAdapter.java:38-68` — most z
  tłumaczeniem typów
-
`junit-platform-launcher/src/main/java/org/junit/platform/launcher/core/EngineExecutionOrchestrator.java:141-158,193-201,253-274` —
montaż łańcucha; komentarz Hyruma `:98-99`
- `junit-platform-testkit/src/main/java/org/junit/platform/testkit/engine/ExecutionRecorder.java:36-95` — gotowy harness
  charakteryzacyjny

Kandydat K2:

- `junit-platform-launcher/src/main/java/org/junit/platform/launcher/TestExecutionListener.java:32-35,64-68` —
  kontrakt (z napięciem „sequentially")
-
`junit-platform-console/src/main/java/org/junit/platform/console/options/VerboseTreePrintingListener.java:37,48,64,73,91,105` —
nie-thread-safe `ArrayDeque`
-
`junit-platform-launcher/src/main/java/org/junit/platform/launcher/listeners/UniqueIdTrackingListener.java:135,160-176` —
nie-thread-safe `ArrayList`
- `junit-platform-launcher/src/main/java/org/junit/platform/launcher/LauncherConstants.java:185,195,297` — wzorzec
  kluczy opt-in

Kandydat K5:

- `platform-tests/src/test/java/org/junit/platform/console/ConsoleDetailsTests.java:84-104,197-225` — matryca,
  `assertLinesMatch`, `writeResultOut`
-
`platform-tests/src/test/java/org/junit/platform/reporting/open/xml/OpenTestReportGeneratingListenerTests.java:59-62,118-186` —
asercje XmlUnit/schema
- `platform-tests/src/test/java/org/junit/platform/reporting/legacy/xml/XmlReportAssertions.java:29-58` — walidacja XSD
- `gradle/libs.versions.toml:17,72-73` — snapshot-tests już w katalogu

Bramki i CI:

- `gradle/plugins/backward-compatibility/src/main/kotlin/junitbuild.backward-compatibility.gradle.kts:78-92` +
  `.../roseau/RoseauDiff.kt:81-93` — bramka Roseau i (nieużywany) mechanizm accepted-changes
- `gradle/config/roseau/config.yaml` — wykluczenie `@API(INTERNAL)` z diffu
- `.github/workflows/ci.yml:25-66`, `.github/workflows/_build.yml:12,31-55` — topologia CI (3 OS)
- `gradle/plugins/common/src/main/kotlin/junitbuild.jacoco-aggregation-conventions.gradle.kts:20-33` — bramka pokrycia
  0.90 (agregat)

## Architecture Insights

1. **Ceremonia ma dwie warstwy o różnej naturze**: wewnętrzny forwarding (usuwalne przez refaktor) i publiczne lustro
   testkit/printery/docs (inherentne dla shipowania typu zdarzenia). Mierzenie „100 plików na callback" bez tego
   podziału zawyża oczekiwany zysk refaktoru.
2. **Wszystkie strukturalnie „bolesne" klasy są poza powierzchnią API** — package-private w `launcher/core`, poza
   bramką Roseau (która i tak wyklucza INTERNAL). Największa bariera zmian w tym repo (kompatybilność binarna) w ogóle
   nie dotyczy kandydata #1.
3. **Punkt przechwycenia dla polityk przekrojowych już istnieje**: każde zdarzenie przechodzi przez `notifyEach` obu
   kompozytów — to naturalna lokalizacja i dla deduplikacji (K1), i dla ewentualnej serializacji (K2). Te dwie
   opportunity są synergiczne: K1 tworzy pojedyncze miejsce, w którym K2 staje się jednowierszowym wariantem polityki.
4. **Repo ma wzorzec „zmiana zachowania = klucz konfiguracyjny domyślnie off/on + wrapper w orkiestratorze"**
   (dry-run, pruning, memory-cleanup) — każda propozycja zmiany zachowania łańcucha powinna go naśladować, bo jest
   znany reviewerom i odwracalny.
5. **Świadome zamrożenia trzymają się granic**: XSD (kontrakt zewnętrzny, nie ruszać) vs golden files (wewnętrzna
   strategia testowa z niedokończonym narzędziem — można domknąć bez naruszania kontraktów).

## Historical Context (from prior changes)

- `context/changes/reporter-analysis/research.md` — raport bazowy: trace przepływu, luki pokrycia, blast radius;
  wszystkie problemy wejściowe tego badania pochodzą stamtąd. Korekty naniesione przez niniejsze badanie: kolejność
  wrapperów (OutcomeDelaying przed StackTracePruning), istnienie zduplikowanego `notifyEach`, README-drogowskazy w
  `src/test` + wyjątek vintage-engine, elastyczność golden files (markery regex), rozstrzygnięcie mechanizmu
  accepted-changes Roseau.
- `context/map/repo-map.md` — priory potwierdzone: §2 pułapka nawigacyjna (zbadana jako K3 — świadoma), §3 runtime
  coupling (zbadany jako K4 — świadomy, z gotowym opt-outem), §4 strefa 🟠 platform-reporting.
- `context/foundation/lessons.md` — nadal nie istnieje.

## Related Research

- `context/changes/reporter-analysis/research.md` — analiza źródłowa (dług i ryzyka na ścieżce raportowania)
- `context/map/repo-map.md` + `context/map/artifact-1..3` — mapa onboardingowa repo

## Open Questions

1. **[ROZSTRZYGNIĘTE 2026-07-04, sesja planowania]** Czy generyczny mechanizm dispatchu był kiedykolwiek dyskutowany
   w projekcie upstream? **Werdykt: NO-TRACE-FOUND z jednym near-missem.** Żadne issue/PR/dyskusja nie proponuje
   zastąpienia ręcznego forwardingu mechanizmem generycznym (refleksja, dynamic proxy, codegen). Near-miss:
   w review PR #1789 (2019, safeguard wyjątków listenerów) kontrybutor zaproponował współdzielony
   `TestExecutionListenerNotifier` (dispatch przez `Consumer<TestExecutionListener>`) obejmujący rejestr, adapter i
   launcher — maintainerzy (sbrannen, marcphilipp) skierowali w stronę per-klasowych helperów („We're not going to
   change the interface"); to bezpośredni przodek dzisiejszego zduplikowanego `notifyEach`. PR #4138 (100 plików,
   `fileEntryPublished`) zmergowany z **zerem komentarzy review** — ceremonii nikt nigdy nie zważył. PR #5202 (2025)
   inwestuje w wyczerpujące testowanie ręcznego forwardingu. Konfidencja: umiarkowanie-wysoka (indeks GitHub
   niekompletny dla Discussions). *Wpływ na K1: dedup nie odwraca żadnej jawnej decyzji upstream; jedyny miękki
   sygnał to zawężenie z 2019.*
2. **[ROZSTRZYGNIĘTE 2026-07-04, sesja planowania]** Thread-safety `DocumentWriter` z `org.opentest4j.reporting`.
   **Werdykt: THREAD-SAFE w implementacji (bez udokumentowanego kontraktu).** W wersji 0.2.6 (pin w
   `gradle/libs.versions.toml:16`) `DefaultDocumentWriter.append(...)` jest `synchronized`
   (`DefaultDocumentWriter.java:107` w repo ota4j-team/open-test-reporting, tag r0.2.6), a konstrukcja elementu
   dzieje się wewnątrz locka — współbieżne callbacki nie mogą dziś skorumpować wyjścia OTR.
   `OpenTestReportGeneratingListener` nie ma własnego lockowania i polega na tym zachowaniu. Zastrzeżenia:
   (a) gwarancja jest niepisanym szczegółem implementacji API o statusie EXPERIMENTAL — przyszłe wydanie może ją
   zdjąć bez złamania czegokolwiek zadeklarowanego; (b) `close()` nie jest synchronized, ale wyścig append/close
   nie zachodzi w cyklu życia launchera. *Wpływ na K2: główna ścieżka, którą dispatcher miałby chronić, jest już
   bezpieczna — osłabia uzasadnienie strukturalne.*
3. **[U]** Zachowanie Develocity Predictive Test Selection przy masowym przenoszeniu/zmianie nazw testów
   (server-side, nieweryfikowalne z repo) — dotknęłoby ewentualnych ruchów w platform-tests.
4. **[ROZSTRZYGNIĘTE 2026-07-04, sesja planowania]** Czy nie-thread-safe listenery generują realne zgłoszenia?
   **Werdykt: ISOLATED-REPORTS — klasa defektu potwierdzona, dokładny wyścig nieraportowany.** Precedens: issue
   #1524 (2018) — niedeterministyczne NPE i znikające testy w drzewie konsoli pod równoległym wykonaniem —
   naprawiony przez uczynienie `TreeNode` thread-safe (PR #1529), ale fix objął tylko `TreePrintingListener`;
   `ArrayDeque` w `VerboseTreePrintingListener` pozostał nietknięty do dziś. Ból wokół `UniqueIdTrackingListener`
   (graalvm/native-build-tools#84) był procesowy (kolizja plików między JVM, naprawiona osobno), nie wyścigiem
   intra-JVM. Zero zgłoszeń dokładnego wyścigu — prawdopodobnie dlatego, że verbose tree rzadko łączy się z
   równoległym Jupiterem. Konfidencja: średnio-wysoka. *Wpływ na K2: wzmacnia punktowy bug-fix (istnieje precedens
   naprawy in-place #1524→#1529), osłabia dispatcher strukturalny (brak dowodu bólu ekosystemowego).*
5. **[I→U]** Skala „inherentnej" części ceremonii K1 (testkit/printery/docs) vs części usuwalnej — dokładny podział
   będzie mierzalny dopiero na diffie pierwszego kroku deduplikacji.
