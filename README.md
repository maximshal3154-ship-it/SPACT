# SPACT / Factions War

В этом репозитории:

- [`factions-war/`](factions-war/) — исходники мода **Factions War** (Minecraft 1.21.1,
  NeoForge 21.1.268, Java 21): автономная симуляция цивилизаций только на ванильном
  контенте. Сборка: `./gradlew build` (см. [factions-war/README.md](factions-war/README.md)).
- [`dist/`](dist/) — собранный jar (`factionswar-0.1.0.jar`) для папки `mods`.
- [`factions-war/STATUS.md`](factions-war/STATUS.md) — честный статус: что реализовано
  и протестировано, что нет.

Текущий статус: ядро (Этапы 1–2 + частично Этап 6): SavedData, фракции и дипломатия,
JSON-пресеты, валюта и казна из реальных контейнеров, хроника, команды `/faction *`,
локализация en/ru. ИИ NPC, физическая добыча, строительство, армии и караваны —
следующие этапы.
