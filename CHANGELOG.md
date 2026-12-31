# Changelog

## 0.1.0

Initial release of Command Deck for Starsector 0.98.5a-RC10 and StarUILib 1.0.0-alpha.5.

- Full 8-tab campaign workstation (`Player`, `Fleet`, `Cargo`, `Officers`, `Colonies`, `Sector`, `Factions`, `World`) with persistent telemetry header, quick-action bar, and session action log.
- True vanilla tooltips across Ships, Fleet Members, Commodities, Weapons, Fighter Wings, Hullmods, Special Items, Skills, Planetary Conditions, Colony Industries (isolated non-mutating preview), Market Finder, Faction Tech Inspector, and Intel-style Factions.
- Commander and Officer Portrait Pickers, `Open in Codex` integration, dynamic Crew/Marines berth coupling, isolated Command Deck Storage Vault, and `SharedUnlockGuard` to prevent spoiler/unlock writes while browsing.
- Save-safe XStream persistence (zero custom non-transient objects in savefiles) and 1,746 live in-game smoke assertions covering all 8 tabs and save/reload round-trips.
