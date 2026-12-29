# Keybind Overview

**English** | [简体中文](README.zh-CN.md)

**[Download Keybind Overview 1.6.5](https://github.com/nobody08243/keybind-overview/releases/download/v1.6.5/keybind-overview-1.6.5.jar)** · [Latest release](https://github.com/nobody08243/keybind-overview/releases/latest) · [All releases](https://github.com/nobody08243/keybind-overview/releases)

Minecraft **1.21.11** · Fabric · Java **21+** · Client-side · MIT

<p align="center">
  <img src="docs/cover.png" alt="Keybind Overview cover" width="360">
</p>

Keybind Overview is a client-side keybinding manager for large Fabric modpacks. It groups registered keybindings by mod, supports rebinding and undo, grades conflicts instead of painting everything red, draws bindings on keyboard and three/five-button mouse diagrams, suggests free keys, and stores reusable profiles. It can also read MaLiLib hotkeys and read-only Command Keys macros.

Its smart conflict filter uses explicit, shareable **function-level coexistence catalogs**. It does not call AI or a network service, and version 1.6.5 ships with no enabled built-in coexistence groups.

> **Verification boundary:** 1.6.5 passed 109 automated tests and a clean Java 21 test-JVM build. An independent clean copy produced a byte-identical main JAR. A complete live-game visual and input pass for 1.6.5 has not been performed; older in-game results are not presented as verification of the newest interface.

## Requirements

| Component | Required version | Notes |
| --- | --- | --- |
| Minecraft | **1.21.11** | Client only |
| Fabric Loader | **0.18.0 or newer** | 0.20.1 is the version used for current builds |
| Mod Menu | A release compatible with Minecraft 1.21.11 | Required; it is the configuration entry point |
| Java | **21 or newer at runtime** | The mod targets Java 21 bytecode |
| Fabric API | Not required | No Fabric API dependency is declared |
| MaLiLib / Command Keys / Amecs | Optional | Runtime compatibility; no hard dependency |

## Installation

1. Install Fabric Loader and Mod Menu for Minecraft 1.21.11. Use Java 21 or newer.
2. Download [`keybind-overview-1.6.5.jar`](https://github.com/nobody08243/keybind-overview/releases/download/v1.6.5/keybind-overview-1.6.5.jar) and put it in your `mods` folder. The `-sources.jar` file is source code, not the installable mod.
3. Open **Mod Menu → Keybind Overview → Configure**. The screen can be opened from the title screen or in a world.

There is deliberately no built-in global hotkey for opening the screen. Mod Menu is the single entry point, so this mod does not reserve another key in your pack.

## Features

### List, search and rebinding

- Registered bindings are grouped by owning mod, with bound/total counts, collapsible groups and a full-name mod index. Long names use clipped, continuous scrolling rather than replacing the name with an abbreviation.
- **List search searches mod names.** Matching is case-insensitive and ignores spacing, hyphens and underscores when looking for a continuous substring. It does not claim pinyin, action-name or key-name search in this field.
- **Find key** is the separate binding-search action. Enable it and press a key or combination to locate the corresponding bindings.
- Filters cover all, default, modified, conflicting and potentially conflicting entries, with an additional option to hide unbound entries.
- Click a row to rebind, clear or restore its default. Conflict details and free-key suggestions are available while capturing input.
- Successful rebinding, clearing, default restoration and catalog saves can be undone. Profile loading/import uses batch undo. The Undo button is disabled when there is nothing to undo.
- Manual grouping overrides are available for entries whose automatic owner detection needs correction.

### Conflict grading

| Level | Marker | Meaning |
| --- | --- | --- |
| HARD | Red `!` | The same key or complete combination is used by bindings in different groups |
| POTENTIAL | Orange `?` | The entries share input but have different combination semantics and may not always clash |
| SOFT | Grey `~` | Duplicate input inside one mod; often intentional, but not automatically certified as safe |

Smart conflict filtering is separate from this visual grading. Only explicit enabled coexistence groups can hide a pair; a SOFT marker alone is not proof that two actions are compatible.

### Keyboard and mouse diagrams

- Full-size/104-key, TKL and 60% keyboard layouts, per-mod colours, conflict badges, free-key highlighting and a colour-blind palette.
- Every visible keyboard or mouse key has a tooltip, including unbound keys. Mod-provided action descriptions are included when available.
- Hovering a legend entry isolates that mod; clicking its colour opens the colour picker and persists the choice.
- The mouse diagram is **three-button or five-button only**. M4 is Back and M5 is Forward. The five-button layout is used after real M4/M5 input is received or an M4/M5 binding already exists.
- The mod does not enumerate every physical mouse capability. M6–M9 and vendor-specific DPI controls are not displayed.
- The keyboard view has **no mod-search input box**. Use the independent **Find key** action for binding lookup.
- Combo filters, keyboard focus navigation and configurable entrance animations remain available; low frame rates can skip animation frames.

### Language and translated action names

- The interface follows the **current Minecraft language**. Resources are provided for `en_us`, `zh_cn` and `zh_tw`.
- There is no separate in-mod language selector and no saved language preference that overrides the game.
- Action names prefer translations actually supplied by the owning mod in the current game language. If a mod supplies only English, its action names remain English; Keybind Overview does not invent a hard-coded Chinese translation library.
- Missing translations fall back to readable mod/action names or stable identifiers.

### MaLiLib and Amecs combinations

- MaLiLib hotkeys from mods such as MiniHUD, Tweakeroo, Litematica and Item Scroller can be listed, searched through their owning mod, conflict-checked and rebound. MaLiLib multi-key combinations are preserved by snapshots.
- Without Amecs, vanilla Minecraft bindings are single-key bindings and do not support modifier combinations.
- With **Amecs** installed, conflict comparison includes the complete Ctrl/Alt/Shift modifier state. Undo also restores those modifiers, so `Alt+I`, plain `I` and `Ctrl+I` are not treated as the same binding.
- Command Keys macros are visible for inspection and conflict checking but remain read-only; edit them in Command Keys itself.

### Profiles and binding snapshots

- Save named binding profiles, load them after confirmation, or remove old profiles. Loading takes a backup and supports batch undo.
- Export and import binding snapshots as JSON with `schemaVersion: 1` and stable per-binding identifiers. This **binding-snapshot schema is separate from coexistence catalog schema v2**.
- Profile and snapshot data use `config/keybindoverview/`, including `profiles/` and `exports/`; snapshot import also supports the documented hand-placed `import.json` workflow.
- Command Keys macros are exported as read-only data. MaLiLib combinations round-trip with their complete key sets.

## Smart conflict filtering and coexistence catalogs

### What filtering means

Smart conflict filtering hides repeated inputs only when their exact functions have been explicitly confirmed to coexist. It does not use AI, online lookups or a whole-mod allowlist.

- **Default:** 1.6.5 contains zero enabled built-in catalog groups. The former packaged Litematica `easyPlace` / vanilla `use` default has been removed. With no existing personal rules, nothing is hidden until you create or import and enable a group.
- **Function identity:** every member is identified by `modId` plus stable `keybindingId`, not by its display name or currently bound key.
- **Groups:** a group needs at least two distinct concrete functions. Same-mod and cross-mod groups are both supported.
- **Pairwise filtering:** every pair inside an enabled group may coexist. Conflicts with functions outside that group remain visible.
- **Missing mods:** missing function identifiers are retained but do not participate until the corresponding mod and function are available.

### Create, import and manage

Open **Mod Menu → Keybind Overview → Configure → Smart conflict filtering → Hidden → Coexistence catalogs**. The manager supports New, Edit, Enable/Disable, Import, Reload, Open folder, Export, Archive and restoration of a packaged built-in catalog when one exists.

The normal editing path is **New → Add group → Select functions**. Search the loaded functions, select two or more exact entries, save the group and then save the catalog. Filtering updates immediately.

Catalog files are UTF-8 JSON stored in:

```text
.minecraft/config/keybind-overview/coexistence/catalogs/
```

You can copy a shared JSON file into that directory and choose **Reload**, or choose **Import catalog** and enter the full path to an existing local JSON file. Nothing is downloaded by the importer. An existing catalog ID is never overwritten without confirmation.

- Exports: `config/keybind-overview/coexistence/exports/`
- Timestamped overwrite/archive backups: `config/keybind-overview/coexistence/backups/`
- Overwrites and archive operations retain backups. Undoing a newly created catalog archives it with a backup rather than silently discarding user data.
- Saving a catalog creates an undo checkpoint. Invalid files report the filename and reason; other valid catalogs continue loading.

### Minimal schema v2 example

Replace the example identifiers with values selected in the function picker. The example is disabled by default so copying it does not hide anything unintentionally.

```json
{
  "schemaVersion": 2,
  "id": "my-shared-catalog",
  "name": "My function catalog",
  "enabled": false,
  "groups": [
    {
      "id": "example-group",
      "name": "Example only",
      "functions": [
        { "modId": "example.mod.one", "keybindingId": "example:first_function" },
        { "modId": "example.mod.two", "keybindingId": "example:second_function" }
      ]
    }
  ]
}
```

See the [complete catalog format and validation rules](docs/coexistence-catalogs.md) and the [full example JSON](docs/coexistence-catalog-example.json). Exporting always writes readable schema v2 JSON that can be shared directly; recipients do not need to modify their mod JAR.

### Two different kinds of legacy data

1. **Old catalog schema v1:** files whose groups contain only `mods` arrays cannot identify concrete functions. They remain visible in the manager but are not applied by 1.6.5. **Migrate to v2** creates a new, disabled metadata copy ending in `-v2`; choose functions manually. The original file is preserved and is not silently converted or deleted.
2. **Manually created pair rules:** `config/keybindoverview/coexistence-rules.json` is a different legacy format. Its existing pair rules are still supported and merged with enabled schema v2 catalogs. The file is not removed.

## Controls and common actions

| Action | Control |
| --- | --- |
| Open the manager | **Mod Menu → Keybind Overview → Configure** |
| Rebind an entry | Left-click its row |
| Clear or restore a default | Use the actions offered while editing the selected binding |
| Find a binding by input | Choose **Find key**, then press the key or combination |
| Navigate the list | Up/Down; Home/End for the ends; Tab between groups when a row is focused |
| Inspect a diagram key | Hover it to see binding and description details |
| Change a mod colour | Click its legend colour |
| Undo the latest supported change | Click **Undo**; unavailable when no checkpoint exists |
| Cancel pending capture | Esc |

## Data locations and privacy

Keybind Overview runs locally and makes **no AI or network requests at runtime**. There are two intentionally different configuration roots:

| Data | Location |
| --- | --- |
| Main settings, profiles and binding snapshots | `config/keybindoverview/` |
| Legacy manual pair rules | `config/keybindoverview/coexistence-rules.json` |
| Schema v2 coexistence catalogs | `config/keybind-overview/coexistence/catalogs/` |
| Catalog exports | `config/keybind-overview/coexistence/exports/` |
| Catalog overwrite/archive backups | `config/keybind-overview/coexistence/backups/` |

Catalog import reads an existing local JSON file only when you provide its path. Export, backup and folder-opening actions are initiated from the manager. The README no longer claims that all file access is confined to one directory.

## Compatibility and known limitations

- MaLiLib-family hotkeys are supported through runtime detection; MaLiLib is optional.
- Command Keys macros are read-only in this manager.
- Amecs is optional. Its complete modifier state participates in conflict comparison and undo when present.
- Mods with entirely separate internal key systems, such as REI, Inventory Profiles Next, WTHIT or Jade, cannot automatically be listed as vanilla `KeyMapping` entries.
- Some entries without a useful owning-mod identifier can require a manual grouping override.
- Do not treat automated tests or a successful build as a substitute for live-game verification of every mod, input device and GUI scale.

## Verification

For the published 1.6.5 JAR:

- Java 21 test JVM: **109 tests, 0 failures, 0 errors, 0 skipped**.
- A clean `clean test build` completed successfully.
- An independent clean copy without the original build caches produced a byte-identical main JAR.
- Main JAR size: **467,872 bytes**.
- SHA-256: `F7A1CB7D9C15A12682CF892B21053AD87BF6A0B5135AC23D931DB56C27F7D244`.

Earlier versions received various in-game checks, but those historical results do not establish full 1.6.5 coverage. In particular, the latest catalog UI, translated action names, real M4/M5 hardware and the complete current interaction flow still deserve live-game validation.

## Building from source

The runtime requirement and the build JDK are different:

- **Runtime / bytecode:** Java 21.
- **Gradle launcher:** JDK 27 is the currently verified environment for Gradle 9.8.2 and the declared Loom plugin.
- **Tests:** the Gradle configuration requests a Java 21 toolchain. A Java 21 installation must be discoverable by Gradle; no personal absolute path or temporary init script is required.

From the repository root:

```shell
./gradlew clean test build
```

On Windows, use `gradlew.bat clean test build` if you are not running a Unix-like shell. The main and sources JARs are written to `build/libs/`.

## Project layout

- `src/main/java/com/keybindoverview/` — screens, search, conflicts, catalogs, snapshots and compatibility adapters
- `src/test/java/com/keybindoverview/` — automated tests
- `src/main/resources/` — `fabric.mod.json`, mixin metadata, language resources, icon and input data
- `docs/` — cover and coexistence catalog documentation

## Contributing and bug reports

Issues and focused pull requests are welcome. Please avoid unrelated formatting or generated files and run the full build before submitting code changes.

File bugs at <https://github.com/nobody08243/keybind-overview/issues>. Include:

- Minecraft, Keybind Overview, Fabric Loader, Mod Menu and relevant compatibility-mod versions
- The exact JAR filename and Java version
- Reproduction steps, expected behaviour and actual behaviour
- `logs/latest.log` or the crash report, plus a screenshot when useful

For catalog problems, also include the catalog JSON and the exact validation message after removing any private paths or unrelated personal data.

## License

MIT. See [LICENSE](LICENSE).

Not affiliated with Mojang, Microsoft, Fabric, MaLiLib, Command Keys, Amecs or Mod Menu.
