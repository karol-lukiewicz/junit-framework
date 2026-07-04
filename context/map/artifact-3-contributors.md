# Artefakt 3 — Kontekst kontrybutorów (operacyjna lista wsparcia)

> **Zakres:** commity `2025-07-04` → `2026-07-04`. Foki: najgorętsze strefy z [
`artifact-1-territory.md`](./artifact-1-territory.md) + obszary uruchamiania i raportowania testów (launcher / engine /
> reporting / listener).
> **Filtrowanie:** wykluczono boty i commity automatyczne — `renovate[bot]`, `dependabot`, `github-actions`, podbicia
> wersji i formatowanie. Uwzględniono wyłącznie ludzi.
> **Cel:** nie lista commitów, lecz **mapa „do kogo iść po kontekst"** przy zmianach w danej strefie.

## Rdzeń zespołu (kandydaci do kontaktu, wg wolumenu prac)

| Kontrybutor        | Identyfikator git                            | Commity (12 mc) | Rola de facto                                                                                           |
|--------------------|----------------------------------------------|:---------------:|---------------------------------------------------------------------------------------------------------|
| **Marc Philipp**   | `mail@marcphilipp.de`                        |       539       | 🧭 **Główny maintainer / architekt** — dotyka wszystkiego, właściciel silnika wykonawczego i launchera. |
| **Sam Brannen**    | `104798+sbrannen@users.noreply.github.com`   |       110       | 🏛️ **Steward publicznego API** — extensions, params, kontrakty, nullability, dokumentacja API.         |
| **M.P. Korstanje** | `mpkorstanje@…` / `rien.korstanje@gmail.com` |       45        | 🔬 **Specjalista współbieżności i Suite engine** — naprawy deadlocków/race'ów.                          |
| Christian Stein    | `sormuras@gmail.com`                         |       12        | ⚙️ Narzędzia/commons, build/infra (`sormuras`).                                                         |
| Christoph Läubrich | `mail@laeubi-soft.de`                        |        2        | 📊 Reporting / OSGi (kontrybutor zewnętrzny).                                                           |

> **Ryzyko bus-factor:** ~85% prac produktowych to **dwie osoby** (Marc Philipp + Sam Brannen). Dla najbardziej
> złożonych stref (współbieżność) realny bus-factor = **1** (Korstanje/Philipp).

---

## 1. Top 5 stref kodu wymagających kontaktu z autorami

Ranking wg **złożoności × ryzyka** (skrzyżowanie hot-spotów z Artefaktu 1 i ryzyk z Artefaktu 2 — SPI, współbieżność,
wysoki fan-in), nie wg samej liczby zmian.

| #     | Strefa                                                                                     | Dlaczego wymaga kontaktu                                                                                                                                                                                        | Sygnał z historii                                                                                                                                |
|-------|--------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------|
| **1** | **`platform-engine/.../support/hierarchical`** — równoległe wykonanie testów               | Serce współbieżności frameworka. Własna implementacja poolu wątków (`WorkerThreadPoolHierarchicalTestExecutorService`), zasoby wyłączne, kolejność. Błędy = race conditions trudne do reprodukcji.              | Reimplementacja parallel execution bez `ForkJoinPool` (#5060); *„Fix race condition in WorkerThreadPool…"* (#5437).                              |
| **2** | **`platform-engine/.../support/store`** — `NamespacedHierarchicalStore`                    | Współdzielony, hierarchiczny magazyn stanu z dostępem współbieżnym (`computeIfAbsent`). Historycznie źródło **deadlocków**. Niski wolumen zmian (9), ale wysoka trudność.                                       | *„Fix deadlock in `NamespacedHierarchicalStore.computeIfAbsent()`"* (#5348, dwukrotnie).                                                         |
| **3** | **`platform-launcher`** (core + listeners)                                                 | Hub SPI/`ServiceLoader` (37 użyć — Artefakt 2, ryzyko A1), fan-in 5, publiczny kontrakt API. Zmiany rezonują na IDE i narzędzia build.                                                                          | 39 commitów ludzi; restrukturyzacja `ConsoleLauncher` pod cykle pakietów (#4926); praca nad `LauncherFactory`/`LauncherExecutionRequestBuilder`. |
| **4** | **Architektura rozszerzeń** — `jupiter-api/.../extension` + `jupiter-engine/.../extension` | Najważniejszy punkt rozszerzalności (`ExtensionContext`, `Store`, `MutableExtensionRegistry`, ładowanie via `ServiceLoader`). Rozdzielona odpowiedzialność API↔silnik = kontekst rozproszony między dwie osoby. | `jupiter-api.extension`: 27 commitów (Sam 14); `jupiter-engine.extension`: 20 (Marc 13).                                                         |
| **5** | **`platform-commons/.../util`** — `ReflectionUtils` i pokrewne                             | **Najwyższy fan-in w projekcie (~13 modułów, Artefakt 2/A3)** + najgorętszy plik kodu (Artefakt 1). Refleksja i skanowanie classpath — najszerszy „blast radius" każdej zmiany.                                 | 32 commity ludzi (Marc 18); `ReflectionUtils.java` = 15 zmian (top-3 pliki).                                                                     |

*(Strefa poboczna do obserwacji: **`platform-reporting`** — listenery raportujące, XML legacy/OpenTestReport. Niski
wolumen (10), ale krytyczna dla integracji CI; kontekst: Marc Philipp, wsparcie Christoph Läubrich.)*

---

## 2. Kluczowi programiści przypisani do stref

| Strefa                                     | 🥇 Pierwszy kontakt                         | 🥈 Wsparcie / drugie zdanie                                            | Kontekst rozproszenia                                  |
|--------------------------------------------|---------------------------------------------|------------------------------------------------------------------------|--------------------------------------------------------|
| **1. Równoległe wykonanie (hierarchical)** | **Marc Philipp** (10) — autor implementacji | **M.P. Korstanje** (5) — naprawy race'ów                               | Wiedza skupiona w 2 osobach; wąskie gardło.            |
| **2. NamespacedHierarchicalStore (store)** | **M.P. Korstanje** — autor fixów deadlocków | **Sam Brannen** (3) / **Marc Philipp** (3)                             | Bardzo mały krąg — realnie 1–2 osoby.                  |
| **3. Launcher (core+listeners)**           | **Marc Philipp** (15)                       | **Sam Brannen** (12, strona API) · **M.P. Korstanje** (7)              | Podział: Marc = wnętrze, Sam = kontrakt API.           |
| **4. Architektura rozszerzeń**             | **Sam Brannen** (API, 14)                   | **Marc Philipp** (implementacja silnika, 13)                           | **Świadomie pytać obu** — API i egzekucja rozdzielone. |
| **5. Commons util / ReflectionUtils**      | **Marc Philipp** (18)                       | **Sam Brannen** (4) · **M.P. Korstanje** (4) · **Christian Stein** (2) | Najszerszy zespół, ale i tak Marc dominuje.            |
| Reporting (poboczna)                       | **Marc Philipp** (6)                        | **Sam Brannen** (2) · **Christoph Läubrich** (OSGi/open-report)        | —                                                      |
| Params (hot z Art. 1)                      | **Sam Brannen** (19)                        | **Marc Philipp** (18)                                                  | Duet równorzędny.                                      |

---

## 3. Klasyfikacja tematyczna — kto się w czym specjalizuje

### 🔬 M.P. Korstanje — **Trudne bugi współbieżności + Suite engine**

Wyraźnie wyspecjalizowany „gaśnica" od zakleszczeń i wyścigów. Do niego przy wszystkim, co dotyka wątków, locków i pooli
wykonawczych.

- *Fix **deadlock** in `NamespacedHierarchicalStore.computeIfAbsent()`* (#5348)
- *Fix **race condition** in `WorkerThreadPoolHierarchicalTestExecutorService`* (#5437)
- *Remove dead code from `WorkerThreadPoolHierarchicalTestExecutorService`* (#5443)
- Poboczne: Suite engine (`@Suite`, `SuiteEngineTests`), `SystemPropertiesExtension`, discovery issues, immutable
  collections.

> **➡️ Kontakt przy:** deadlock, race condition, thread pool, kolejność równoległego wykonania, izolacja properties.

### 🏛️ Sam Brannen — **Architektura rozszerzeń i kontrakty publicznego API**

Strażnik kształtu API: rozszerzenia, params, preconditions, nullability, `ExtensionContext.Store`, Launcher API (
surface), Javadoc.

- Praca nad `ExtensionContext.Store` (tagi `@API/@since/@deprecated`), `TestInstantiationAwareExtension`,
  `@ClassTemplate`, `ParameterDeclarations`.
- `PreconditionAssertions`, nullability `ParameterResolutionException`, `TestReporter` preconditions.
- Launcher **API**: `LauncherDiscoveryRequestBuilder`, undeprecacja `execute()`, przykłady w User Guide.

> **➡️ Kontakt przy:** projektowanie/łamanie API rozszerzeń, kontrakty params, nullability, decyzje o deprecacji,
> semantyka `Store`.

### 🧭 Marc Philipp — **Silnik wykonawczy, Launcher, reporting — architekt całości**

Najszersza wiedza; właściciel wnętrza silnika i mechaniki uruchamiania. Do niego przy zmianach przekrojowych i
architektonicznych.

- **Równoległość:** *Implement parallel test execution without using `ForkJoinPool`* (#5060), podpowiedzi thread-dump
  przy timeoutach (#5673).
- **Launcher:** restrukturyzacja `ConsoleLauncher` (cykle pakietów, #4926), `LauncherFactory`, izolacja ClassLoadera (
  #5672).
- **Reporting:** legacy XML reports (#5524, #5441), discovery issues (#5103, #5049).
- **ExtensionContext/Store hierarchy**, `PreemptiveTimeoutUtils`, `ReflectionUtils`.

> **➡️ Kontakt przy:** architektura silnika, model parallel execution, launcher wewnętrznie, cykle pakietów, reporting,
> każda zmiana przekrojowa.

### ⚙️ Wsparcie uzupełniające

| Osoba                            | Domena                            | Kiedy pytać                                                        |
|----------------------------------|-----------------------------------|--------------------------------------------------------------------|
| **Christian Stein** (`sormuras`) | Commons/util, build, JPMS/tooling | Kwestie modularności, narzędzia, `ReflectionUtils` niskopoziomowo. |
| **Christoph Läubrich**           | Reporting / OSGi / OpenTestReport | Integracje OSGi, format open-report.                               |

---

## Operacyjna ściągawka — „Zmieniam X → piszę do Y"

| Zamierzam ruszyć…                                        | Pierwszy kontakt   | Backup             |
|----------------------------------------------------------|--------------------|--------------------|
| Równoległe wykonanie / thread pool / kolejność           | **M.P. Korstanje** | Marc Philipp       |
| Deadlock / race / `NamespacedHierarchicalStore`          | **M.P. Korstanje** | Marc Philipp       |
| Wnętrze `Launcher` / `LauncherFactory` / SPI silników    | **Marc Philipp**   | Sam Brannen (API)  |
| Publiczne API rozszerzeń / `ExtensionContext` / `Store`  | **Sam Brannen**    | Marc Philipp       |
| Silnik Jupiter (egzekucja, rejestr rozszerzeń)           | **Marc Philipp**   | Sam Brannen        |
| `ReflectionUtils` / commons util (szeroki blast radius!) | **Marc Philipp**   | Christian Stein    |
| Params (dostawcy/konwertery/formatery)                   | **Sam Brannen**    | Marc Philipp       |
| Reporting / XML / listenery raportujące                  | **Marc Philipp**   | Christoph Läubrich |

> **⚠️ Uwaga dla zmian pod agentów AI:** strefy #1 i #2 (współbieżność) mają realny bus-factor 1–2 i **nie mają
szerokiego pokrycia wiedzą w zespole** — każda automatyczna zmiana tam wymaga ludzkiego review od Korstanje/Philippa,
> niezależnie od zielonych testów (race'y bywają niedeterministyczne).
