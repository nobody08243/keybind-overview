# Coexistence rule storage

Runtime filtering is entirely local. It never calls AI or a network service.

- Read-only built-ins: `src/main/resources/assets/keybindoverview/coexistence-rules.json`.
- User config: `.minecraft/config/keybindoverview/coexistence-rules.json`.
- Direct import: `.minecraft/config/keybindoverview/coexistence-import.json`.
- Exports: `.minecraft/config/keybindoverview/coexistence-exports/*.json`.
- Last valid config backup: `coexistence-rules.json.bak`; malformed config copies:
  `coexistence-rules.bad-<timestamp>.json`.

The current user schema is version 1:

```json
{
  "schemaVersion": 1,
  "smartFilterEnabled": false,
  "userRules": [
    {
      "firstId": "vanilla:key.use",
      "secondId": "example:some_hotkey",
      "enabled": true
    }
  ],
  "disabledBuiltInRules": ["builtin:rule-id"]
}
```

A pair is canonicalized by sorting its two stable IDs. `key.use`/`hotkey` and
`hotkey`/`key.use` therefore address the same relationship. Built-ins additionally carry a
fixed source repository, commit, file, method, line, context and version. Vanilla rule IDs use
`vanilla:<translation key>`. Malilib rule IDs use
`malilib:<mod name>/<raw category translation key>/<config name>`; the separate snapshot ID is
unchanged for compatibility. Command Keys uses `commandkeys:<index>:<label>`.

Import replaces user rules and built-in overrides, not the read-only built-in resource. Reset does
the same with empty user data and preserves the smart-filter on/off setting. Unsupported future
schemas are never overwritten by an older build.
