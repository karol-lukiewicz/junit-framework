---
change_id: json-reporters
title: Add two JSON reporters (summary counts + legacy-XML-equivalent) to the platform
status: preparing
created: 2026-07-04
updated: 2026-07-04
archived_at: null
---

## Notes

Intencja: dodać do JUnit dwa nowe reportery, oba emitujące JSON:

1. **Reporter minimalny (summary)** — raportuje wyłącznie liczby: testy uruchomione,
   nieudane, pominięte (ignored/skipped) i udane.
2. **Reporter pełny** — funkcjonalny odpowiednik standardowego reportera legacy XML
   (`LegacyXmlReportGeneratingListener`), ale z wyjściem w formacie JSON zamiast XML.

Etap bieżący: eksploracja — czego wymaga dodanie takich reporterów (anatomia listenera,
rejestracja, ograniczenia zależności/JSON, testy, bramki, dokumentacja). Wynik:
`research.md` tej zmiany. Decyzje projektowe (kształt JSON-a, sposób rejestracji,
ręczny writer vs biblioteka) zapadają na etapie planowania.
