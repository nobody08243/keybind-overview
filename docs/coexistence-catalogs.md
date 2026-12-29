# Coexistence catalogs

Catalogs are local UTF-8 JSON files. No network or AI service is used at runtime.

## Install a shared catalog

Copy a valid `.json` file into:

```text
.minecraft/config/keybind-overview/coexistence/catalogs/
```

Open **Coexistence → Catalogs → Reload**. An enabled catalog participates immediately. A disabled catalog or a group containing fewer than two distinct mod IDs has no effect. Errors are shown with the file name and reason; other valid files continue working.

Use **Open folder** in the catalog manager to open this location. **Import** also accepts a full path to a JSON file. Existing IDs are never overwritten without confirmation. Overwrites and removals create timestamped copies under `coexistence/backups/`.

## Format

```json
{
  "schemaVersion": 1,
  "id": "my-shared-catalog",
  "name": "My reviewed catalog",
  "author": "optional author",
  "description": "optional description",
  "enabled": false,
  "groups": [
    {
      "id": "example-group",
      "name": "Example only",
      "description": "Replace these placeholders after actual compatibility review.",
      "mods": ["example.mod.one", "example.mod.two"]
    }
  ]
}
```

- `schemaVersion`, `id`, `name`, `enabled`, and `groups` are required.
- Catalog and group IDs use lowercase letters, digits, `.`, `_`, or `-`, and start with a letter or digit.
- Mod IDs are trimmed, lowercased, and deduplicated. Blank entries are ignored.
- Every enabled group marks cross-mod binding pairs between its listed mods as allowed to coexist. It does not hide duplicate bindings within the same mod.
- The packaged example is disabled and uses placeholder IDs. It is not a verified compatibility claim.
- Editing a packaged catalog writes a personal override in the directory above. The packaged resource remains unchanged. **Restore** archives that override.
- Existing pair-level rules in `config/keybindoverview/coexistence-rules.json` remain supported and are merged with enabled catalogs; no old file is removed.

Export writes a readable, indented JSON file under `coexistence/exports/`. Share that file directly; recipients do not need to modify the mod JAR.
