# Artefakt 2 — Struktura i zależności (architektura statyczna)

> **Metoda:** analiza statyczna bez budowania projektu. Źródła prawdy:
> 1. **`module-info.java`** wszystkich 16 modułów JPMS (deklarowany graf `requires`/`exports`/`uses`/`provides`) — graf
     zamierzony.
> 2. **Parsowanie importów** wszystkich `.java` w `src/main/java` (graf rzeczywisty, wykrywanie naruszeń warstw i cykli
     pakietowych).
> 3. Skanowanie markerów stanu globalnego (`ServiceLoader`, `ThreadLocal`, `System.getProperty`, statyczne pola).
>
> `jdeps` jest dostępny (JDK 21), ale wymaga skompilowanych klas (brak w repo). Analiza importów daje ten sam wynik bez
> kosztownego builda i została zweryfikowana krzyżowo z deklaracjami JPMS.

---

## 1. Punkty wejścia (Entry Points)

Projekt ma trójwarstwową architekturę uruchamiania testów: **API → Engine (SPI) → Launcher → Console/embed**.

| Punkt wejścia                 | Klasa / mechanizm                                                     | Moduł                                                                         | Rola                                                                                   |
|-------------------------------|-----------------------------------------------------------------------|-------------------------------------------------------------------------------|----------------------------------------------------------------------------------------|
| **ConsoleLauncher** (CLI)     | `org.junit.platform.console.ConsoleLauncher`                          | `junit-platform-console`                                                      | Uruchamianie testów z linii poleceń (`main`).                                          |
| **ToolProvider (SPI)**        | `ConsoleLauncherToolProvider` — `provides java.util.spi.ToolProvider` | `junit-platform-console`                                                      | Uruchamianie przez `java --list-modules`/`jtool` (SPI JDK).                            |
| **Launcher (API programowy)** | `org.junit.platform.launcher.Launcher` + `LauncherFactory.create()`   | `junit-platform-launcher`                                                     | Główny programowy punkt wejścia dla IDE i narzędzi build.                              |
| **EngineTestKit**             | `org.junit.platform.testkit.engine.EngineTestKit`                     | `junit-platform-testkit`                                                      | Wejście testowe — uruchamianie silnika w izolacji (do testów samego frameworka).       |
| **JUnit (start)**             | `org.junit.start.JUnit`                                               | `junit-start`                                                                 | Agregator „wygodnego startu" (Jupiter + launcher + console).                           |
| **TestEngine (SPI)**          | `provides org.junit.platform.engine.TestEngine`                       | `junit-jupiter-engine`, `junit-vintage-engine`, `junit-platform-suite-engine` | **Rzeczywiste punkty wejścia do silników.** Launcher odkrywa je przez `ServiceLoader`. |

**Kluczowy przepływ:** `Launcher` (przez `LauncherFactory`) odkrywa dostępne `TestEngine` **dynamicznie via
ServiceLoader** (`ServiceLoaderTestEngineRegistry`), następnie deleguje discovery i execution. Silniki (
Jupiter/Vintage/Suite) nie znają launchera — komunikacja jest odwrócona przez SPI
`org.junit.platform.engine.TestEngine`. To zdrowa inwersja zależności, ale też główne źródło „magii runtime" (patrz §4).

---

## 2. Granice warstw — czy Jupiter odseparowuje się od Platform?

### Deklarowany graf modułów (z `module-info.java`)

```
                    ┌─────────────────────────┐
                    │ junit-platform-commons  │  ← fundament (fan-in ~13)
                    └────────────▲────────────┘
                                 │ requires transitive
                    ┌────────────┴────────────┐
                    │  junit-platform-engine  │  ← rdzeń SPI (fan-in 8)
                    └────────────▲────────────┘
             ┌───────────────────┼───────────────────┐
   ┌─────────┴────────┐  ┌───────┴────────┐  ┌────────┴──────────┐
   │ jupiter-engine   │  │ platform-      │  │ vintage-engine    │
   │ (provides Engine)│  │ launcher       │  │ (provides Engine) │
   └─────────▲────────┘  └───────▲────────┘  └───────────────────┘
   requires  │            uses TestEngine
   ┌─────────┴────────┐  ┌───────┴────────┐
   │ jupiter-api      │  │ console / suite│
   │ jupiter-params   │  │ reporting/testkit
   └──────────────────┘  └────────────────┘
```

### Rzeczywiste krawędzie importów (potwierdzenie)

| Kierunek (przykłady, liczba importów)       | Zgodny z warstwą? |
|---------------------------------------------|:-----------------:|
| `jupiter-engine → jupiter-api` (283)        |         ✅         |
| `platform-launcher → platform-engine` (195) |         ✅         |
| `jupiter-engine → platform-engine` (190)    |         ✅         |
| `platform-engine → platform-commons` (161)  |         ✅         |
| `jupiter-api → platform-commons` (90)       |         ✅         |
| `jupiter-params → jupiter-api` (90)         |         ✅         |
| `vintage-engine → platform-engine` (53)     |         ✅         |

### Werdykt: separacja jest **czysta**

| Reguła warstwowa                                                      |        Wynik        |
|-----------------------------------------------------------------------|:-------------------:|
| `platform.*` **nie** importuje `jupiter.*`                            |    ✅ 0 naruszeń     |
| `platform.*` **nie** importuje `vintage.*`                            |    ✅ 0 naruszeń     |
| `jupiter.*` **nie** importuje `vintage.*`                             |    ✅ 0 naruszeń     |
| Silniki (`*-engine`) **nie** importują `launcher` (odwrócone via SPI) | ✅ (Jupiter/Vintage) |

> **Wniosek:** `junit-jupiter` w pełni buduje na `junit-platform` i **nigdzie nie ma importu w niedozwolonym kierunku
** (Platform pozostaje nieświadomy Jupiter/Vintage). Jedyny wyjątek to `junit-platform-suite-engine` i
`junit-platform-testkit`, które świadomie zależą od `launcher` — to poprawne, bo są to komponenty warstwy
> launcher/tooling, nie silniki „czystego" Platform-engine.

---

## 3. Cykle zależności

### Poziom modułów: **BRAK cykli** ✅

Graf modułów jest acyklicznym DAG-iem (SCC = pojedyncze wierzchołki). To gwarantuje poprawny porządek kompilacji JPMS.

### Poziom pakietów: cykle **wyłącznie wewnątrzmodułowe** ⚠️

Wykryto 5 silnie spójnych komponentów (SCC) — wszystkie **w obrębie jednego modułu** (nie przekraczają granic modułów,
więc nie łamią JPMS, ale utrudniają refaktoryzację i testowanie pakietów w izolacji):

| Moduł               | Cykl pakietowy (SCC)                                                                                                 | Charakter                                                                           |
|---------------------|----------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------|
| `platform-engine`   | `engine` ↔ `engine.discovery` ↔ `engine.reporting`                                                                   | Typy bazowe (`TestDescriptor`, selektory, `ReportEntry`) wzajemnie się referencują. |
| `platform-launcher` | `launcher` ↔ `launcher.core` ↔ `launcher.jfr` ↔ `launcher.listeners` ↔ `.listeners.discovery` ↔ `.listeners.session` | Rdzeń launchera silnie spleciony z listenerami.                                     |
| `jupiter-api`       | `api` ↔ `api.extension` ↔ `api.io` ↔ `api.parallel`                                                                  | Adnotacje/rozszerzenia API wzajemnie się widzą.                                     |
| `jupiter-params`    | `params` ↔ `params.aggregator` ↔ `params.converter` ↔ `params.provider` ↔ `params.support`                           | Cały moduł params to jeden splot pakietów.                                          |
| `vintage-engine`    | `engine` ↔ `engine.discovery` ↔ `engine.execution`                                                                   | Discovery i execution zależne dwukierunkowo.                                        |

**Interpretacja:** cykle są „skupione" w API/rdzeniach — typowe dla dojrzałych bibliotek (wzajemne referencje typów
domenowych). Nie są patologią architektury (0 cykli międzymodułowych), ale **podnoszą koszt izolowanej modyfikacji**
pakietu `params.*` czy `launcher.core` — zmiana w jednym pakiecie SCC może wymuszać rekompilację/re-test całego splotu.

---

## 4. Ryzyka testowalności w izolacji (kontekst zmian pod agentów AI)

**Dobra wiadomość:** projekt jest wyjątkowo zdyscyplinowany co do stanu globalnego — **~0 mutowalnych, niefinalnych pól
statycznych** w modułach rdzenia; cały wykryty `ThreadLocal` to pola `private final` (stan per-wątek, nie globalny
singleton). Główne ryzyko izolacji to **dynamiczne wiązanie przez SPI/ServiceLoader, skanowanie classpath i konfiguracja
przez System properties** — czyli zależności od *środowiska runtime*, nie od stanu mutowalnego.

### Ranking ryzyka modułów

| Moduł                         | Fan-in* | ServiceLoader | System props | ThreadLocal |     Ryzyko     | Uzasadnienie                                                                                                                                                                                                                                                      |
|-------------------------------|:-------:|:-------------:|:------------:|:-----------:|:--------------:|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **`junit-platform-launcher`** |    5    |    **37**     |      3       |      1      | 🔴 **Wysokie** | Hub SPI: `LauncherFactory`, `ServiceLoaderTestEngineRegistry`, `ServiceLoaderRegistry` odkrywają silniki i listenery **z classpathu**. Zachowanie zależy od tego, co jest na ścieżce klas → trudne do zdeterminowania w izolacji bez wykuratorowanego classpathu. |
| **`junit-platform-commons`**  | **~13** |      10       |      2       |      2      | 🔴 **Wysokie** | Najwyższy fan-in (fundament wszystkich). `ClasspathScanner`/`ClasspathScannerLoader` sięgają do classloadera i systemu plików. Każda zmiana rezonuje na **cały** projekt.                                                                                         |
| **`junit-jupiter-engine`**    |    1    |       5       |      0       |      0      | 🟠 **Średnie** | Duży (13k LOC), silnie zależny (api+platform-engine+commons). `MutableExtensionRegistry` ładuje rozszerzenia via `ServiceLoader` — kolejność/obecność rozszerzeń zależna od środowiska.                                                                           |
| **`junit-platform-engine`**   |  **8**  |       2       |      0       |      2      | 🟠 **Średnie** | Wysoki fan-in (rdzeń kontraktu). `DiscoverySelectorIdentifierParsers` używa SPI. Zmiana kontraktu = zmiana u 8 zależnych.                                                                                                                                         |
| **`junit-jupiter-api`**       |    3    |       4       |      14      |   (docs)    | 🟡 **Umiar.**  | Największy moduł (24k LOC), ale to głównie deklaratywne API (adnotacje/asercje). Sporo referencji do `System.getProperty` w warunkach (`@EnabledIfSystemProperty` itp.) — celowe.                                                                                 |
| `junit-platform-console`      |    —    |      tak      |      —       |      0      | 🟡 **Umiar.**  | I/O CLI + `System.out`/`err`; testowalny przez przechwytywanie strumieni.                                                                                                                                                                                         |
| `junit-jupiter-params`        |    1    |       0       |      0       |      0      | 🟢 **Niskie**  | Zero SPI/ThreadLocal/sysprop. Czysto obliczeniowy (konwersje/argumenty) — łatwy do izolacji, mimo wewn. cyklu pakietów.                                                                                                                                           |
| `junit-vintage-engine`        |    0    |       0       |      0       |      2      | 🟢 **Niskie**  | Adapter JUnit 4; izolowany, mały.                                                                                                                                                                                                                                 |

\* *Fan-in = liczba modułów, które zależą od danego modułu (im wyższy, tym szerszy „blast radius" zmiany).*

### Anomalie i konkretne punkty uwagi dla przyszłych zmian

| #  | Anomalia / ryzyko                              | Lokalizacja                                                             | Implikacja dla zmian AI                                                                                                                                                         |
|----|------------------------------------------------|-------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| A1 | **Skupisko ServiceLoader** — 37 referencji SPI | `junit-platform-launcher` (`LauncherFactory`, `ServiceLoader*Registry`) | Testy jednostkowe muszą stubować rejestry silników; nie zakładać stałego zestawu silników. Zmiany tu wymagają testów z kontrolowanym classpathem.                               |
| A2 | **Skanowanie classpath / classloader**         | `junit-platform-commons` `ClasspathScanner`, `ClasspathScannerLoader`   | Zależność od systemu plików i classloadera — niedeterministyczna w izolacji; wymaga fixture'ów zasobów.                                                                         |
| A3 | **Najwyższy fan-in = szeroki blast radius**    | `platform-commons` (~13), `platform-engine` (8)                         | Każda modyfikacja tu potencjalnie łamie downstream. Agent musi uruchamiać pełny zestaw testów, nie tylko lokalnych.                                                             |
| A4 | **Sploty pakietowe (SCC)**                     | `params.*`, `launcher.core+listeners`, `jupiter-api.*`                  | Nie da się bezpiecznie zmienić jednego pakietu bez retestu całego splotu; brak ostrych granic wewnątrz modułu.                                                                  |
| A5 | **Konfiguracja przez System properties**       | `jupiter-api` (14), `launcher`, `reporting`                             | Zachowanie zależne od globalnego środowiska JVM; testy muszą izolować/resetować właściwości (stąd narzędzia `SystemPropertiesExtension`, `Reads/WritesDefault*` z Artefaktu 1). |

---

## Podsumowanie struktury

- **Architektura jest czysto warstwowa:** `commons → engine → {launcher, jupiter-engine, vintage-engine}`, **0 naruszeń
  kierunku**, **0 cykli międzymodułowych**. Jupiter jest w pełni odseparowany od Vintage, a Platform nieświadomy obu
  silników (inwersja przez SPI `TestEngine`).
- **Cykle istnieją tylko wewnątrz modułów** (5 SCC pakietowych) — koszt refaktoryzacji, nie wada architektury.
- **Testowalność w izolacji:** stan globalny mutowalny praktycznie nie istnieje (mocny plus), ale **dynamiczne wiązanie
  SPI/ServiceLoader + skanowanie classpath + system properties** czynią `junit-platform-launcher` i
  `junit-platform-commons` najtrudniejszymi do izolacji i najbardziej ryzykownymi punktami dla automatycznych zmian (
  najwyższy fan-in × zależność od środowiska runtime).
