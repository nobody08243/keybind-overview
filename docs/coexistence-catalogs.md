# Coexistence function catalogs

Catalogs are local UTF-8 JSON files. No network or AI service is used at runtime. Version 1.6.5 ships **no enabled built-in rules or catalog groups**. All conflicts remain visible until the player explicitly creates or imports function groups.

## Create or install a catalog

The easiest method is **Smart conflict filter → Hidden entries → Catalogs → New → Add group → Select functions**. Search by mod or function name and click two or more concrete functions. Cross-mod and same-mod selections are both valid. The current bound keys are not stored.

Shared `.json` files can also be copied into:

```text
.minecraft/config/keybind-overview/coexistence/catalogs/
```

Open **Smart conflict filter → Hidden entries → Catalogs → Reload**. An enabled catalog participates immediately. A disabled catalog or a group containing fewer than two distinct functions has no effect. Errors are shown with the file name and reason; other valid files continue working.

**Open folder** opens this location. **Import** also accepts a full path to a JSON file. Existing IDs are never overwritten without confirmation. Overwrites and removals create timestamped copies under `coexistence/backups/`.

## Schema version 2

```json
{
  "schemaVersion": 2,
  "id": "my-shared-catalog",
  "name": "My function catalog",
  "author": "optional author",
  "description": "optional description",
  "enabled": false,
  "groups": [
    {
      "id": "example-group",
      "name": "Example only",
      "description": "Replace these placeholders using the function picker.",
      "functions": [
        {
          "modId": "example.mod.one",
          "keybindingId": "example:first_function"
        },
        {
          "modId": "example.mod.two",
          "keybindingId": "example:second_function"
        }
      ]
    }
  ]
}
```

- `schemaVersion`, `id`, `name`, `enabled`, and `groups` are required.
- Catalog and group IDs use lowercase letters, digits, `.`, `_`, or `-`, and start with a letter or digit.
- Every function requires the owning `modId` and stable `keybindingId` shown/saved by the function picker. Display names and current keys are not identities.
- Every pair of functions in an enabled group is allowed to coexist, regardless of the currently bound key. Missing functions retain their identifiers but do not match until the corresponding mod is installed.
- Filtering is pair-based: if an outside fourth function conflicts with A/B/C, those remaining conflicts are not hidden.
- The packaged example is disabled documentation only and is not loaded as an active or built-in game catalog.
- Existing manually created pair rules in `config/keybindoverview/coexistence-rules.json` remain supported and are merged with enabled catalogs; no old file is removed. The former packaged easyPlace/use default is no longer present.

## Upgrading schema v1

Schema v1 `mods` arrays cannot identify concrete functions, so they are never applied by 1.6.5. The manager keeps the old file visible, explains the issue and offers **Migrate to v2**. This opens a new, disabled metadata copy with an ID ending in `-v2`; select functions manually and save it. Nothing is silently converted, overwritten or deleted. Archive the old file separately only if you no longer need it.

Export writes a readable, indented schema v2 JSON file under `coexistence/exports/`. Share that file directly; recipients do not need to modify the mod JAR.
