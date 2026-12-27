# Keybind Overview

**English** | [简体中文](README.zh-CN.md)

Minecraft **1.21.11** · Fabric · **Client mod**

Author: **nobody08243 & AI** · License: MIT

A client-side keybinding manager for large modpacks. Keybind Overview lists every
registered keybinding grouped by mod, lets you search and rebind them in place,
shows conflicts with three-level grading, draws your bindings on a keyboard/mouse
diagram, suggests free keys, and saves whole keybind setups as profiles you can
export, import and share. It also reads MaLiLib hotkeys (MiniHUD, Tweakeroo,
Litematica, Item Scroller, …) and Command Keys macros, so masa-family combos are
visible and editable too — not just vanilla `KeyMapping`s.

Open it from **Mod Menu → Keybind Overview → Configure**. There is deliberately
no hotkey of its own: the Mod Menu entry is the single entry point, so the mod
never takes a key away from your other mods.

> **Closed = zero impact.** The mod registers no tick/render/key callbacks and
> its only mixin is a field accessor for `KeyMapping.ALL`. While the screen is
> closed it runs no code, writes no files and changes no game data. This was
> verified with install/uninstall A/B runs (same seed: identical logs, options
> and save files; no config file is even created until you change a setting).

## Download

| Minecraft | Fabric Loader | Java | Download | Runtime test |
| --- | --- | --- | --- | --- |
| **1.21.11** | ≥ 0.18.0 | 21 | [`keybind-overview-1.4.2.jar`](https://github.com/nobody08243/keybind-overview/releases/download/v1.4.2-mc1.21.11/keybind-overview-1.4.2.jar) | ✅ |

## Requirements

| Component | Version | Notes |
| --- | --- | --- |
| Minecraft | 1.21.11 | client only |
| Fabric Loader | ≥ 0.18.0 | |
| Mod Menu | any for 1.21.11 | required — the only entry point |
| Fabric API | not required | the mod does not depend on it |
| Java | 21 or newer | |
| MaLiLib / Command Keys | optional | detected at runtime, no hard dependency |

## Installation

1. Install Fabric Loader and Mod Menu for Minecraft 1.21.11.
2. Put `keybind-overview-1.4.2.jar` into your `mods` folder.
3. Start the game, open **Mod Menu**, select **Keybind Overview** and click
   **Configure**. It works from the title screen and in-world.

## Features

### List view

- Every keybinding grouped by owning mod, with bound/total counts, an index bar
  for jumping between groups, and collapse/expand per group.
- Search by name, mod, key or combo: multi-word AND (`ctrl k`, `drop item`),
  partial words (`mini`, `inv`), key aliases (`ctrl`, `mouse5`, `pgup`, …),
  untranslated identifiers, and Chinese pinyin / initials (`diuqi`, `dq`).
- Filters: All / Default / Modified / Conflicts / Potential conflicts, plus
  hide-unbound.
- Press-to-find: press a key or combo and see everything bound to it.
- Click a row to rebind, unbind or restore the default; conflict details and a
  free-key suggestion are shown while capturing. Every change can be undone
  (batch undo for profile loads/imports).
- Middle-click a row to move it to another group (manual grouping override).

### Conflict grading

Conflicts are graded instead of all painted red:

| Level | Marker | Meaning |
| --- | --- | --- |
| HARD | red `!` | identical key/combo in different groups — a real clash |
| POTENTIAL | orange `?` | same key, different combo semantics — may or may not clash |
| SOFT | grey `~` | duplicate inside the same mod — usually intentional |

### Keyboard & mouse view

- 104 / TKL / 60 % layouts plus a mouse diagram (including M6–M8), each mod in
  its own colour, hover a key to see everything bound to it.
- Free-keys mode highlights unbound keys; legend hover solos one mod, click
  edits its colour (persisted). Colour-blind palette (Okabe–Ito) with
  non-colour conflict badges.
- Combo filters (single key / with Ctrl / Shift / Alt …).

### Combo capture

- MaLiLib hotkeys: hold a modifier, then press the main key — the whole combo
  is written as one binding. Tap a modifier twice to bind it alone.
- Vanilla bindings cannot hold combos; attempting one is rejected with an
  explanation instead of destroying the old binding.

### Profiles & snapshots

- Save the current setup as a named profile; load or delete profiles later.
  Loading asks for confirmation, takes an automatic backup first, and can be
  undone as one batch.
- Export/import JSON snapshots (`schemaVersion: 1`, stable per-binding ids) to
  move a setup between instances or share it. MaLiLib combos round-trip
  exactly; Command Keys macros are exported read-only.
- Files live in `config/keybindoverview/` (`profiles/`, `exports/`, and a
  hand-placed `import.json` for importing).

### Interface

- English, Simplified Chinese and Traditional Chinese UI.
- Entrance animations with an off/fast/normal setting; low frame rates skip
  them automatically. Keyboard navigation (arrows, Home/End, Tab between
  groups, letter jump).
- Corrupted config is backed up to `keybindoverview.json.bad` with a warning
  instead of being silently swallowed.

## Compatibility

- **MaLiLib family** (MiniHUD, Tweakeroo, Litematica, Item Scroller): hotkeys
  are listed, searched, conflict-checked and rebindable, including combos.
- **Command Keys**: macros are listed and conflict-checked (read-only; edit
  them in Command Keys itself).
- Mods that keep keybinds in their own internal system (e.g. REI, Inventory
  Profiles Next, WTHIT, Jade) cannot be listed; the UI shows a footer hint
  when such a mod is installed.
- Tested alongside 400-jar packs (123 groups / 1859 bindings) and with
  Controlling, Amecs, NMUK, New Visual Keybing and KWCE installed together.

## Verified behaviour

Runtime-tested in game on Minecraft 1.21.11 (Fabric Loader 0.20.1, Java 21):
list/keyboard views, search, filters, press-to-find, rebind/unbind/undo,
combo capture, profiles, snapshot import/export, English/Simplified/Traditional
Chinese, guiScale 1–4, in-world opening, and large-pack compatibility.
Closed-state zero impact and a bytecode-level security review (no network, no
file access outside `config/keybindoverview/`, no game-data changes) also pass.

## Known limitations

- Internal keybind systems of other mods (REI etc.) are hinted, not listed.
- Command Keys macros are read-only.
- Vanilla bindings cannot hold modifier combos (a Minecraft limitation).
- Esc/Backspace/Delete cannot be bound from the capture box.
- Grouping of a few mods whose key names carry no mod id may need a manual
  middle-click override.

## Building from source

Requires JDK 21. This project uses Fabric Loom (remap) with official Mojang
mappings:

```
./gradlew build
```

The jar is written to `build/libs/`.

## Project layout

- `src/main/java/com/keybindoverview/` — screens, search, snapshots, adapters
- `src/main/resources/` — `fabric.mod.json`, mixins, lang files, icon, pinyin table

## Bug reports

Found a bug? Please file a **GitHub Issue**:
<https://github.com/nobody08243/keybind-overview/issues>

Please include: Minecraft version, exact jar filename, Fabric Loader / Mod Menu
versions, steps to reproduce, expected vs. actual result, and
`logs/latest.log` or the crash report (screenshots welcome).

Not affiliated with Mojang, Microsoft, Fabric, MaLiLib, Command Keys or Mod Menu.
