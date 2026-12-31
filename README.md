# Command Deck

An in-game campaign editor and sandbox menu for **Starsector 0.98.5a** for managing your fleet, cargo, officers, colonies, diplomacy, and sector game state.

Press **`Ctrl + Shift + C`** in the campaign (including while docked or in an interaction dialog) to open or close Command Deck (rebindable via optional [LunaLib](https://fractalsoftworks.com/forum/index.php?topic=25658.0) settings). Press **`Esc`** to close, **`1`-`8`** to switch tabs, and **`Ctrl + F`** to focus the active tab's search bar.

## Features

- **Quick Bar & Telemetry**: Live Credits, Supplies, Fuel, Crew, Story Points, and location header, plus one-click **Resupply & Repair**, **Storage** (isolated vault or any market storage), **Home** bookmark jump, and a **Session Action Log**.
- **Player (`1`)**: Credits, Supplies, Fuel, Crew & Marines with dynamic berth coupling (and uncapped `Fill Skeleton`), Marine XP, Commander XP & Level, Skill & Story Points (with reset to normal), Commander Portrait Picker, and learned Commander Skills overview with Respec.
- **Fleet (`2`)**: Ship Spawner & Derelicts (with `Open in Codex`, fitted/empty variants, mothballed option, and batch hull stocking to Fleet or Storage), Active Fleet maintenance (repair, CR, D-Mods, S-Mods, Fleet-Wide OP Bonus), and NPC Fleet Spawner (faction, Combat FP, doctrine or override quality, fleet type, behavior).
- **Cargo (`3`)**: Commodities, Weapons, Fighter Wings, Hullmods & Blueprints (with faction filtering and batch unlock), Special Items & Storage management (isolated Command Deck Vault or station storage with migration).
- **Officers (`4`)**: Officer roster editor (personality, level, skills & elite toggles, portrait picker, respec, dismiss) and Custom Officer recruitment (`Grant XP` or `Pre-Roll Skills`).
- **Colonies (`5`)**: Sector-wide colony browser, Overview (size, stability, market refresh, remote open market, Fast Build, Destroy Colony), Conditions (true vanilla active/preview tooltips, add/remove), and Industries & Submarkets (isolated non-mutating preview tooltips, instant build, submarket toggles).
- **Sector (`6`)**: Star Systems & Jump (jump to system, hyperspace, waypoint, or exact coordinates, system/sector survey), Planet Explorer, read-only Market Finder (with explicit `Refresh All Markets` and vanilla item tooltips), and Hidden Bases locator.
- **Factions (`7`)**: Player and cross-faction relationship editor (single and batch adjustments), Commission controls, Intel-style faction tooltips, and Faction Tech Inspector (ships, wings, weapons, hullmods, industries with vanilla tooltips).
- **World (`8`)**: Persistent cheat toggles (Infinite Fuel, Infinite Supplies, Hide Fleet, Reveal Sensors), Dev Mode & DebugFlags, Debug Rule Dialogs, Kill-on-Click mode, Nearby NPC Fleets manager, and Emergency Force Dismiss Dialog.

## Requirements

Built for **Starsector 0.98.5a-RC10**:

- [LazyLib](https://fractalsoftworks.com/forum/index.php?topic=5444.0) 3.0.0+
- [StarUILib](https://github.com/Starficz/StarUILib) 1.0.0-alpha.5+
- [LunaLib](https://fractalsoftworks.com/forum/index.php?topic=25658.0) *(optional, for in-game hotkey rebinding)*

## Save Safety

Command Deck never stores UI panels, StarUI objects, or non-transient scripts in your savefile. Only primitive/string settings (persistent toggles, Home bookmark, OP bonus) and, if used, the isolated vault entity reference are persisted. Tooltip browsing and Codex previews inside Command Deck also suppress `SharedUnlockData` writes so browsing locked items never spoils `core_shared_unlocks.json`.

## Building from Source

Requires JDK 17 and `kotlinc` (Kotlin 2.1+ targeting LazyLib 3.0.0's Kotlin 2.1 runtime):

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File build.ps1 -Clean
```

## License

Dedicated to the public domain under [CC0 1.0 Universal](LICENSE). Use, modify, or redistribute freely.
