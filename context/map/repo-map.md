# 🗺️ Mapa projektu — JUnit Framework (onboarding)

> Synteza trzech analiz: [Terytorium](./artifact-1-territory.md) (historia
> gita) · [Struktura](./artifact-2-structure.md) (graf importów + JPMS) · [Kontrybutorzy](./artifact-3-contributors.md) (
> autorstwo).
> **Cel:** po 15 min wiesz, gdzie rzeczy żyją, co jest niebezpieczne i od czego zacząć.
> **Okno danych:** ostatnie 12 miesięcy (`2025-07 → 2026-07`). To mapa **aktywności i struktury**, nie kompletnej
> architektury — patrz §7.

---

## 1. TL;DR

JUnit to modularny (JPMS, 16 modułów `src/main`) framework testowy Javy o czystej architekturze warstwowej: **commons →
engine → {launcher, silniki} → console/tooling**. Praca produktowa skupia się na dwóch osiach — **Jupiter** (`api` +
`engine` + `params`) i **Platform** (`engine` + `launcher` + `commons`) — z bardzo silnym, symetrycznym pokryciem
testowym. Graf importów jest **acykliczny i bez naruszeń warstw**; Platform nie wie nic o Jupiter/Vintage. Boli w trzech
miejscach: **współbieżność** (własny thread-pool i hierarchiczny magazyn stanu, historia deadlocków/race'ów), *
*dynamiczne wiązanie silników przez `ServiceLoader`** (niewidoczne w grafie importów) oraz **wysoki fan-in fundamentów
** (`platform-commons`, `platform-engine` — szeroki blast radius). Wiedza jest skoncentrowana: ~85% prac to Marc
Philipp + Sam Brannen, a współbieżność ma realny bus-factor 1–2. Dla przyszłych optymalizacji pod agentów AI kluczowe są
`launcher` i `*-engine` — i to właśnie tam statyczna analiza „widzi" najmniej (patrz §3, runtime coupling).

```mermaid
flowchart TB
    subgraph P["PLATFORM (nieświadomy silników)"]
      C["platform-commons<br/>fan-in ~13 🔴"]
      E["platform-engine<br/>fan-in 8 · SPI TestEngine"]
      L["platform-launcher<br/>hub ServiceLoader 🔴"]
      C --> E --> L
    end
    subgraph J["JUPITER"]
      JA["jupiter-api"] --> JE["jupiter-engine"]
      JP["jupiter-params"] --> JA
    end
    V["vintage-engine<br/>(adapter JUnit 4)"]
    JA --> C
    JE --> E
    V --> E
    L -.->|"ServiceLoader<br/>⚠️ runtime coupling / unknown"| JE
    L -.->|"ServiceLoader"| V
    L -.->|"ServiceLoader"| SU["suite-engine"]
    CON["console / reporting / testkit"] --> L
```

*Linie ciągłe = zależności z grafu importów. Linie przerywane = odkrywanie silników w runtime (SPI) — nie występuje w
importach, patrz §3.*

---

## 2. Teren — odpowiedzialność vs peryferia

**Głębokie moduły (duża odpowiedzialność, dużo kodu):** `jupiter-api` (24k LOC), `platform-engine` (17k),
`jupiter-engine` (13k), `platform-launcher` (11k), `platform-commons` (11k), `jupiter-params` (10k).
**Płytkie / agregatory:** `junit-jupiter`, `junit-platform-suite` (po ~1 pliku, tylko `module-info` — fasady zbierające
moduły), `junit-start` (135 LOC).

**Aktywność w czasie** (z gita): rdzeń Platform (Q3'25) → API Jupiter + docs (Q4'25) → **wielki refaktor API/silnika
Jupiter, szczyt (Q1'26)** → stabilizacja i utrzymanie CI/docs (Q2'26). Klasyczny cykl wydawniczy: rozbudowa na przełomie
roku, potem tryb utrzymania.

### ⚠️ Gdzie struktura katalogów ≠ realna aktywność

| Obserwacja                                                                                                                                            | Co to znaczy dla nowego dev                                                                                                         |
|-------------------------------------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------|
| **Testy NIE są w modułach, które testują.** Najgorętsze katalogi to `jupiter-tests` (634) i `platform-tests` (609) — osobne, zbiorcze moduły testowe. | Szukając testów `jupiter-engine`, idź do `jupiter-tests/`, nie do `junit-jupiter-engine/src/test`. To pierwsza pułapka nawigacyjna. |
| **`.github` (436) i `documentation` (325) w topie aktywności** to głównie szum: **~36% commitów to bot Renovate**.                                    | Wysoka „aktywność" ≠ praca nad produktem. Ignoruj przy szukaniu żywego kodu.                                                        |
| **Usunięte pliki wciąż dominują historię CI** (`main.yml`, `codeql.yml`, `cross-version.yml` — już nie istnieją).                                     | Historia churnu CI jest częściowo „martwa" — nie ucz się z niej struktury.                                                          |
| Agregatory (`junit-jupiter`, `junit-platform-suite`) są maleńkie, ale to **oficjalne punkty wejścia zależności** dla użytkowników.                    | Mały plik ≠ mała ważność.                                                                                                           |

---

## 3. Realne powiązania — co naprawdę zmienia się razem

**Legenda źródła sprzężenia:** 🔗 graf importów (statyczne) · 🕓 historia gita (co-change) · ⚠️ runtime/`unknown` (
niewidoczne dla analizy statycznej).

- 🔗 **Warstwy trzymają się czysto.** 0 cykli międzymodułowych, 0 importów w złym kierunku (Platform→Jupiter,
  Jupiter→Vintage). To rzetelnie zweryfikowane grafem importów.
- 🔗 **Cykle istnieją, ale tylko wewnątrz modułów** (5 SCC pakietowych: `params.*`, `launcher.core+listeners`,
  `jupiter-api.*`, `platform-engine`, `vintage-engine`). Zmiana jednego pakietu w splocie pociąga retest całego splotu.
- 🕓 **Dominujący wzorzec co-change = „klasa produkcyjna ↔ jej test"** (np. `SuiteTestDescriptor`↔`SuiteEngineTests`,
  `DiscoverySelectors`↔`DiscoverySelectorsTests`). To **ręczna, zdyscyplinowana edycja (TDD)** — normalny, oczekiwany
  koszt zmiany.
- 🕓 **`ReflectionUtils` to węzeł sprzężeń** w commons (para z `ReflectionSupport`, `ModuleUtils`, `Resource`,
  `DeclaredMethodSelector`) — potwierdza rolę wysoko-zależnego fundamentu.
- 🕓 **Rodzina adnotacji `Reads/WritesDefault{Locale,TimeZone}`** zmienia się zawsze razem (6 par) — spójny „pakiet"
  testowych utilsów, edytowany ręcznie jako całość.

### ⚠️ Najważniejsze dla agentów AI: runtime coupling, którego graf NIE widzi

> **`platform-launcher` odkrywa silniki (`TestEngine`), listenery i filtry przez `ServiceLoader` (37 użyć SPI).** W
> grafie importów **nie istnieje żadna krawędź** `launcher → jupiter-engine/vintage-engine` — bo jej nie ma w kodzie.
> Wiązanie następuje w **runtime** na podstawie zawartości classpathu.

To jest **`unknown` dla analizy statycznej, a NIE „brak powiązania"**. Praktyczne konsekwencje:

- Zachowanie `launcher` zależy od tego, jakie silniki są na ścieżce klas — nie da się tego wyczytać z importów.
- To samo dotyczy `MutableExtensionRegistry` (Jupiter ładuje rozszerzenia via SPI) i `ClasspathScanner` w commons (skan
  systemu plików/classloadera).
- **Każda automatyczna zmiana w tych obszarach wymaga testów z wykuratorowanym classpathem** — zielony graf importów
  niczego tu nie gwarantuje.

### Sprzężenie „przez regenerację / mockowanie" — status: `unknown`

Analiza obejmowała **tylko `.java` w `src/main`** i historię gita. Sprzężenia typu „zmienia się, bo jest **generowane
**" (np. baseline'y sygnatur API / raporty API, dokumentacja z Javadoc, formaty raportów XML) **nie zostały zmierzone
** — leżały poza analizowanym zbiorem (odfiltrowane docs/config). Traktuj jako `unknown`, nie jako „brak". Jeśli
zobaczysz co-change pliku źródłowego z plikiem raportu/baseline'u — to prawdopodobnie **tańsze sprzężenie „przez
regenerację"**, nie ręczna edycja, i inaczej waży koszt zmiany. Wymaga osobnej weryfikacji.

---

## 4. Strefy ryzyka

| Strefa                                                                           | Ryzyko | Dlaczego (jedna linijka)                                                                       | Źródło |
|----------------------------------------------------------------------------------|:------:|------------------------------------------------------------------------------------------------|:------:|
| `platform-engine/.../support/hierarchical`                                       |   🔴   | Własny thread-pool równoległego wykonania; historia race conditions, trudnych do reprodukcji.  | 🕓+🔗  |
| `platform-engine/.../support/store` (`NamespacedHierarchicalStore`)              |   🔴   | Współbieżny hierarchiczny magazyn stanu; historyczne **deadlocki** w `computeIfAbsent()`.      |   🕓   |
| `platform-launcher` (core + SPI)                                                 |   🔴   | Hub `ServiceLoader` (⚠️ runtime coupling) + fan-in 5 + publiczny kontrakt API dla IDE/buildów. | 🔗+⚠️  |
| `platform-commons` (`ReflectionUtils`, `ClasspathScanner`)                       |   🔴   | Najwyższy fan-in (~13 modułów) + skan classpathu → najszerszy blast radius zmiany.             | 🔗+⚠️  |
| Architektura rozszerzeń (`jupiter-api/.extension` + `jupiter-engine/.extension`) |   🟠   | Kontekst rozdzielony API↔silnik; rozszerzenia ładowane via SPI.                                | 🕓+⚠️  |
| `platform-reporting` (listenery XML/OpenTestReport)                              |   🟠   | Niski wolumen, ale krytyczny dla integracji CI; format częściowo generowany (`unknown`).       |   🕓   |

---

## 5. Kogo zapytać (per strefa)

| Strefa                                                | 🥇 Pierwszy kontakt                              | 🥈 Backup                  |
|-------------------------------------------------------|--------------------------------------------------|----------------------------|
| Współbieżność / thread-pool / kolejność               | **M.P. Korstanje** *(specjalista race/deadlock)* | Marc Philipp               |
| `NamespacedHierarchicalStore` / deadlocki             | **M.P. Korstanje**                               | Marc Philipp / Sam Brannen |
| Wnętrze `Launcher` / SPI silników / reporting         | **Marc Philipp** *(architekt silnika)*           | Sam Brannen (API)          |
| Publiczne API rozszerzeń / `ExtensionContext`/`Store` | **Sam Brannen** *(steward API)*                  | Marc Philipp               |
| `ReflectionUtils` / commons util                      | **Marc Philipp**                                 | Christian Stein            |
| Params                                                | **Sam Brannen**                                  | Marc Philipp               |

> ⚠️ **Bus-factor:** ~85% prac to Marc Philipp + Sam Brannen; współbieżność realnie 1–2 osoby. Zmiany w strefach 🔴
> zawsze wymagają ludzkiego review (race'y bywają niedeterministyczne — zielone testy nie wystarczą).

---

## 6. Pierwszy dzień — 5–8 plików/modułów do przeczytania

Kolejność „od szerokiego obrazu do gorących punktów":

1. **`settings.gradle.kts`** + dowolny **`module-info.java`** (np. `junit-platform-launcher`) — zobacz mapę 16 modułów i
   deklarowany graf `requires`/`provides`. *Tu żyje architektura.*
2. **`org.junit.platform.launcher.Launcher` + `core/LauncherFactory`** — główny programowy punkt wejścia; jak startuje
   wykonanie testów.
3. **`core/ServiceLoaderTestEngineRegistry`** — **kluczowe dla zrozumienia runtime coupling**: jak launcher odkrywa
   silniki via `ServiceLoader` (czego nie widać w importach).
4. **`org.junit.platform.engine.TestEngine`** (SPI) — kontrakt, który spina Platform z Jupiter/Vintage; sedno inwersji
   zależności.
5. **`support/hierarchical/` (`HierarchicalTestEngine` + `WorkerThreadPoolHierarchicalTestExecutorService`)** — serce
   równoległego wykonania i strefa ryzyka #1.
6. **`support/store/NamespacedHierarchicalStore`** — model współdzielonego stanu; strefa deadlocków.
7. **`jupiter-api/.../extension/ExtensionContext`** — najważniejszy punkt rozszerzalności Jupiter.
8. **`platform-commons/.../util/ReflectionUtils`** — najgorętszy plik i fundament o najwyższym fan-in; zrozum, zanim
   cokolwiek tam ruszysz.

*Nawigacyjna wskazówka: testy do (5)–(6) są w `platform-tests/`, do (7) w `jupiter-tests/` — nie w modułach źródłowych.*

---

## 7. Ograniczenia — czego ta mapa NIE mówi

- **Okno czasowe:** tylko 12 miesięcy (`2025-07 → 2026-07`). Kod starszy, stabilny i nietknięty w tym okresie jest *
  *niedoreprezentowany** — brak zmian ≠ brak znaczenia.
- **Metoda struktury:** statyczna analiza importów `.java` + deklaracje JPMS. **Nie budowano projektu** (`jdeps`
  dostępny, ale bez skompilowanych klas). Refleksja i **`ServiceLoader` są niewidoczne** — realne wiązanie
  silników/rozszerzeń oznaczono jako ⚠️ `unknown/runtime`.
- **Zakres plików:** analizowano `src/main/*.java`. **Poza mapą:** Kotlin (`kotlin.stdlib`/`coroutines` w commons),
  build Gradle/Kotlin DSL, dokumentacja Antora, konfiguracja CI. Sprzężenia „przez regenerację" (baseline'y API,
  generowane raporty) = **`unknown`, nie zmierzone**.
- **Kontrybutorzy:** wolumen ≠ jakość ani ekskluzywna wiedza; to sygnał „kto ostatnio dotykał", nie formalne własności
  kodu. Boty i commity automatyczne odfiltrowano.
- **Co-change:** pokazuje korelację edycji, nie przyczynowość; niskie liczby bezwzględne (dużo commitów
  jednoplikowych) — traktuj jako wskazówki, nie dowody.
