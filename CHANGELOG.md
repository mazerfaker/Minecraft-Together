# Changelog

## v0.1.0-dev.2 — Dual Monitor
- Added third co-op layout, full monitor bounds per player, configurable display indices and F7 preferred layout.
- Added connected-display validation, safe restoration on disconnect, Ukrainian/English notifications and expanded pure Java tests.
- Added TLauncher compatibility target and manual acceptance criteria.
- 378 pure Java assertions passed; Fabric build, Windows runtime and TLauncher not tested.

## 0.1.0-dev.1 — Technical prototype, partial
- Original Fabric project with pinned 1.21.1 dependencies, Java 21 and Windows CI.
- Implemented viewport partition, native window management, configuration, direct local join, basic controller movement and camera rotation in source.
- Added English/Ukrainian warning text and 248 passing pure Java assertions.
- Known blockers: no dependency build, no JAR, no runtime test or CI run, no private repo created. Manual second client and LAN required. No single-window composition, full controller or automatic host layout.
