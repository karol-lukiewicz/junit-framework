# Artefakt 1 — Terytorium projektu (historia zmian i aktywne obszary)

> **Zakres analizy:** commity z ostatnich 12 miesięcy (`2025-07-04` → `2026-07-04`)
> **Liczba commitów w oknie:** **1189**
> **Metoda:** `git log --name-only` → agregacja per plik / moduł / kwartał, wykrywanie współzmian w obrębie commitu.

## Metodologia i filtrowanie szumu

Zgodnie z wymaganiami z rankingów **odfiltrowano** następujące kategorie plików:

| Kategoria           | Wzorce                                                                                                                            |
|---------------------|-----------------------------------------------------------------------------------------------------------------------------------|
| Konfiguracja Gradle | `*.gradle`, `*.gradle.kts`, `gradlew`, `gradlew.bat`, `gradle.properties`, cały katalog `gradle/` (wrapper), `libs.versions.toml` |
| Konfiguracja Maven  | `pom.xml`                                                                                                                         |
| Dokumentacja        | `*.md`, `*.adoc`                                                                                                                  |
| Metadane IDE        | `.idea/`, `.vscode/`                                                                                                              |

**Ważny kontekst szumu:** z 1189 commitów **430 (~36%) pochodzi od bota Renovate** (aktualizacje zależności). Uderzają
one głównie w `gradle/libs.versions.toml` (odfiltrowane) oraz w pliki workflow w `.github/`. Dlatego moduł `.github`
figuruje wysoko w rankingu modułów — jest to głównie churn CI/bezpieczeństwa, a nie praca nad kodem produktu. Poniżej
rozdzielono widok „wszystkie obszary" od widoku „tylko kod źródłowy".

Wszystkie pliki w rankingach zweryfikowano pod kątem **fizycznego istnienia** w repozytorium (kolumna „Status").

---

## 1. TOP 10 — najczęściej modyfikowane katalogi / moduły

Licznik = liczba wystąpień plików danego modułu w commitach (po odfiltrowaniu szumu).

| #  | Moduł / katalog           | Zmiany | Charakter                                                                |
|----|---------------------------|-------:|--------------------------------------------------------------------------|
| 1  | `jupiter-tests`           |    634 | Testy silnika Jupiter (największy zbiór testów integracyjnych)           |
| 2  | `platform-tests`          |    609 | Testy warstwy Platform                                                   |
| 3  | `.github`                 |    436 | ⚙️ Infrastruktura CI / workflow (w dużej mierze churn Renovate/security) |
| 4  | `junit-jupiter-api`       |    403 | Publiczne API Jupiter                                                    |
| 5  | `documentation`           |    325 | 📄 Tooling dokumentacji (antora/npm — `.adoc` już odfiltrowane)          |
| 6  | `junit-platform-engine`   |    275 | Rdzeń silnika Platform                                                   |
| 7  | `junit-jupiter-engine`    |    274 | Silnik wykonawczy Jupiter                                                |
| 8  | `junit-jupiter-params`    |    216 | Testy parametryzowane                                                    |
| 9  | `junit-platform-launcher` |    213 | Launcher / orkiestracja wykonania                                        |
| 10 | `junit-platform-commons`  |    201 | Wspólne narzędzia (refleksja itp.)                                       |

*(Dalej: `junit-vintage-engine` 157, `platform-tooling-support-tests` 153, `junit-platform-console` 125.)*

**Wniosek:** ciężar prac produktowych spoczywa na osi **Jupiter (api + engine + params)** oraz **Platform (engine +
launcher + commons)**, z bardzo silnym pokryciem testowym (`jupiter-tests`, `platform-tests` to dwa najgorętsze
katalogi). Moduły `.github` i `documentation` to głównie utrzymanie/infrastruktura.

---

## 2. TOP 10 — najczęściej zmieniane pliki

### 2a. Widok pełny (wszystkie pliki po odfiltrowaniu)

Ranking zdominowany przez pliki workflow CI — to bezpośredni efekt bota Renovate i utrzymania pipeline'ów.

| #  | Zmiany |   Status   | Plik                                                              |
|----|-------:|:----------:|-------------------------------------------------------------------|
| 1  |     59 |     ✅      | `.github/workflows/ossf-scorecard.yml`                            |
| 2  |     56 |     ✅      | `.github/workflows/release.yml`                                   |
| 3  |     52 | ❌ usunięty | `.github/workflows/main.yml`                                      |
| 4  |     51 | ❌ usunięty | `.github/workflows/codeql.yml`                                    |
| 5  |     37 |     ✅      | `.github/actions/run-gradle/action.yml`                           |
| 6  |     28 | ❌ usunięty | `.github/workflows/cross-version.yml`                             |
| 7  |     27 |     ✅      | `.github/workflows/gradle-dependency-submission.yml`              |
| 8  |     17 |     ✅      | `platform-tooling-support-tests/.../ArchUnitTests.java`           |
| 9  |     15 |     ✅      | `jupiter-tests/.../params/ParameterizedTestIntegrationTests.java` |
| 10 |     15 |     ✅      | `junit-platform-commons/.../util/ReflectionUtils.java`            |

> **Weryfikacja istnienia:** pliki `main.yml`, `codeql.yml`, `cross-version.yml` (a także `zizmor-analysis.yml`) **nie
istnieją już** w repozytorium — zostały usunięte/przemianowane w ramach reorganizacji pipeline'ów CI. Potwierdza to, że
> historia churnu CI jest częściowo „martwa".

### 2b. Widok „tylko kod źródłowy" (`.java` / `.kt`, bez `.github` i `documentation`) — właściwe terytorium

To jest realna mapa gorących punktów kodu:

| #  | Zmiany | Status | Plik                                                                                                    |
|----|-------:|:------:|---------------------------------------------------------------------------------------------------------|
| 1  |     17 |   ✅    | `platform-tooling-support-tests/src/archUnit/java/platform/tooling/support/tests/ArchUnitTests.java`    |
| 2  |     15 |   ✅    | `jupiter-tests/src/test/java/org/junit/jupiter/params/ParameterizedTestIntegrationTests.java`           |
| 3  |     15 |   ✅    | `junit-platform-commons/src/main/java/org/junit/platform/commons/util/ReflectionUtils.java`             |
| 4  |     11 |   ✅    | `platform-tests/src/test/java/org/junit/platform/suite/engine/SuiteEngineTests.java`                    |
| 5  |     11 |   ✅    | `junit-jupiter-params/src/main/java/org/junit/jupiter/params/ParameterizedInvocationNameFormatter.java` |
| 6  |     11 |   ✅    | `platform-tests/src/test/java/org/junit/platform/engine/discovery/DiscoverySelectorsTests.java`         |
| 7  |     10 |   ✅    | `platform-tests/src/test/java/org/junit/platform/launcher/core/DefaultLauncherTests.java`               |
| 8  |     10 |   ✅    | `junit-jupiter-engine/src/main/java/org/junit/jupiter/engine/config/DefaultJupiterConfiguration.java`   |
| 9  |     10 |   ✅    | `platform-tests/src/test/java/org/junit/platform/commons/util/ReflectionUtilsTests.java`                |
| 10 |     10 |   ✅    | `junit-jupiter-api/src/main/java/org/junit/jupiter/api/extension/MediaType.java`                        |

*(Tuż za podium: `ExtensionContext.java` 10, `EngineExecutionOrchestrator.java` 9, `NamespacedHierarchicalStore.java`
9.)*

**Wniosek:** najgorętszy plik kodu to `ArchUnitTests.java` (strażnik reguł architektonicznych — zmieniany przy każdej
większej modyfikacji struktury) oraz `ReflectionUtils.java` (centralne narzędzie refleksji, punkt zależności dla wielu
modułów). Reszta to pary „klasa produkcyjna ↔ jej test integracyjny" (params, discovery, launcher).

---

## 3. Podział aktywności na kwartały — jak zmieniał się focus

Liczby = zmiany plików kodu w danym module w kwartale (po odfiltrowaniu szumu). Kwartały brzegowe (2025-Q2, 2026-Q3) są
częściowe.

| Kwartał               | Commity* | Dominujące obszary                                                                                                                    | Interpretacja focusu                                                                                                                                                                                       |
|-----------------------|---------:|---------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **2025-Q3** (lip–wrz) |      404 | `platform-tests` (159), `jupiter-tests` (133), **`junit-platform-engine` (107)**, `junit-platform-commons` (95)                       | Praca skupiona na **rdzeniu Platform** — silnik i wspólne narzędzia. Duża aktywność testowa po obu stronach.                                                                                               |
| **2025-Q4** (paź–gru) |      314 | `platform-tests` (141), `jupiter-tests` (140), `junit-jupiter-api` (69), **`documentation` (62)**                                     | Przesunięcie w stronę **API Jupiter** i wyraźny wzrost prac nad **dokumentacją** (stabilizacja/opis funkcji).                                                                                              |
| **2026-Q1** (sty–mar) |      235 | **`jupiter-tests` (334)**, `platform-tests` (278), **`junit-jupiter-api` (224)**, `documentation` (171), `junit-jupiter-engine` (137) | **Szczyt intensywności zmian kodu.** Mimo mniejszej liczby commitów — ogromny wolumen plików na commit: duży refaktor/rozbudowa **API i silnika Jupiter** wraz z masowym pokryciem testami i dokumentacją. |
| **2026-Q2** (kwi–cze) |      222 | **`.github` (121)**, `documentation` (52), `junit-jupiter-engine` (33), `platform-tests` (28)                                         | **Faza utrzymaniowa / stabilizacyjna** — dominuje churn CI i dokumentacja; prace produktowe wyhamowały.                                                                                                    |
| 2026-Q3 (lip, częśc.) |        9 | `.github` (5), `junit-jupiter-api` (4)                                                                                                | Początek kwartału — głównie utrzymanie.                                                                                                                                                                    |

\* liczba commitów dotykających kodu w oknie.

**Narracja zmiany focusu:**
`Rdzeń Platform (Q3'25)` → `API Jupiter + dokumentacja (Q4'25)` →
`wielki refaktor API/silnika Jupiter, szczyt aktywności (Q1'26)` → `stabilizacja i utrzymanie CI/docs (Q2'26)`.

Wyraźnie widać **cykl wydawniczy**: intensywna rozbudowa funkcji na przełomie roku, a następnie przejście w tryb
utrzymania i przygotowania do wydania (churn `release.yml`, `ossf-scorecard.yml`, dokumentacja).

---

## 4. Współzmiany (Co-change) — pliki zmieniane razem

Analiza par/trójek plików `.java`/`.kt` w obrębie tego samego commitu. Pominięto commity masowe (>20 plików, np.
formatowanie/renamy) oraz szum, aby uwypuklić realne sprzężenia logiczne. W tym repozytorium liczby bezwzględne są
niskie (dużo commitów to pojedyncze zmiany Renovate), ale wzorce są czytelne.

### 4a. Najsilniejsze pary

| Wyst. | Status | Para plików (sprzężenie)                                                                                                          |
|------:|:------:|-----------------------------------------------------------------------------------------------------------------------------------|
|     4 |   ✅    | `SuiteTestDescriptor.java` ↔ `SuiteEngineTests.java` — *kod produkcyjny ↔ test (suite engine)*                                    |
|     4 |   ✅    | `AbstractExtensionContext.java` ↔ `ExtensionContextTests.java` — *kod ↔ test (extension context)*                                 |
|     3 |   ✅    | `ParameterizedInvocationNameFormatter.java` ↔ `ParameterizedTestIntegrationTests.java` — *params: formatter ↔ testy integracyjne* |
|     3 |   ✅    | `SystemPropertiesExtension.java` ↔ `SystemPropertiesExtensionTests.java` — *kod ↔ test*                                           |
|     3 |   ✅    | `SuiteLauncher.java` ↔ `SuiteEngineTests.java` — *launcher suite ↔ test*                                                          |
|     3 |   ✅    | `DiscoverySelectors.java` ↔ `DiscoverySelectorsTests.java` — *kod ↔ test*                                                         |
|     3 |   ✅    | `ReflectionSupport.java` ↔ `ReflectionUtils.java` — *fasada ↔ implementacja*                                                      |
|     3 |   ✅    | `ModuleUtils.java` ↔ `ReflectionUtils.java` — *sprzężone narzędzia commons*                                                       |

**Klaster „Reads/Writes Default" (test utilities, `junit-jupiter-api/.../util/`)** — 6 par po 3 wystąpienia, wszystkie
zmieniane wspólnie:
`ReadsDefaultLocale` · `ReadsDefaultTimeZone` · `WritesDefaultLocale` · `WritesDefaultTimeZone`.
Tworzą **spójną rodzinę adnotacji** — modyfikacja jednej niemal zawsze pociąga pozostałe (kandydat do wspólnego
utrzymania / potencjalnej konsolidacji).

### 4b. Najsilniejsze trójki

| Wyst. | Status | Trójka plików                                                                                                                                               |
|------:|:------:|-------------------------------------------------------------------------------------------------------------------------------------------------------------|
|     2 |   ✅    | `LauncherConstants.java` + `EngineExecutionOrchestrator.java` + `MemoryCleanupListener.java` — *launcher: konfiguracja + orkiestracja + sprzątanie pamięci* |
|     2 |   ✅    | `SuiteLauncher.java` + `SuiteTestDescriptor.java` + `SuiteEngineTests.java` — *pełen wertykalny „plaster" suite engine*                                     |
|     2 |   ✅    | `Events.java` + `Execution.java` + `Executions.java` — *rodzina API testkit (zmieniane atomowo)*                                                            |
|     2 |   ✅    | `module-info.java` + `AssertTimeoutPreemptively.java` + `SeparateThreadTimeoutInvocation.java` — *zmiana timeout dotyka też deskryptora modułu*             |
|     2 |   ✅    | `DeclaredMethodSelector.java` + `ReflectionUtils.java` + `TestMethodOverridingTests.java` — *discovery ↔ refleksja ↔ test*                                  |
|     2 |   ✅    | `Resource.java` + `ModuleUtils.java` + `ReflectionUtils.java` — *klaster commons wokół refleksji/zasobów*                                                   |

**Wnioski o sprzężeniach:**

- Dominujący wzorzec to zdrowe **„kod produkcyjny ↔ jego test"** — zmiany są dyscyplinowane testowo.
- **`ReflectionUtils.java` to węzeł sprzężeń** w `junit-platform-commons` (pojawia się w wielu parach/trójkach z
  `ReflectionSupport`, `ModuleUtils`, `Resource`, `DeclaredMethodSelector`) — potwierdza jego rolę centralnego,
  wysoko-zależnego komponentu.
- **Klaster suite engine** (`SuiteLauncher` + `SuiteTestDescriptor` + `SuiteEngineTests`) oraz **klaster testkit** (
  `Events`/`Execution`/`Executions`) zmieniają się jako spójne całości — naturalne granice modularne.

---

## Podsumowanie terytorium

- **Serce projektu:** oś **Jupiter** (`api` + `engine` + `params`) i **Platform** (`engine` + `launcher` + `commons`), z
  wyjątkowo silnym, symetrycznym pokryciem testowym (`jupiter-tests`, `platform-tests`).
- **Węzły krytyczne (hot + wysoko sprzężone):** `ReflectionUtils.java` (commons), `ArchUnitTests.java` (strażnik
  architektury), rodzina `Suite*` oraz `Extension*Context`.
- **Rytm prac:** rozbudowa rdzenia → rozwój API → wielki refaktor Jupiter (Q1'26) → stabilizacja/utrzymanie.
- **Szum:** ~36% commitów to Renovate; realny churn CI koncentruje się w `.github/workflows/*` (część plików już
  usunięta), a `gradle/libs.versions.toml` (odfiltrowany) jest głównym celem aktualizacji zależności.
