# Coexistence rules pending source review

These candidates are deliberately **not** in the automatic built-in data. The runtime does not
fetch this list or infer semantics from it.

| Candidate | Status / evidence still needed |
| --- | --- |
| Litematica `openGuiMainMenu` + vanilla `openInventory` | No reviewed handler path proving safe coexistence when both share `E`. |
| MiniHUD `openConfigGui` / `toggleEnabled` + vanilla or Masa bindings | No fixed-commit source audit completed. |
| Tweakeroo `tweakToggle` / `openConfigGui` + vanilla or Masa bindings | No fixed-commit source audit completed. |
| MaLiLib config GUI hotkeys + mod hotkeys | No fixed-commit cross-mod handler audit completed. |
| ItemScroller, Litematica Printer, or third-party forks | Exact maintained repository, version and handler path not established. |
| Other vanilla combinations | Sharing a key alone is not evidence of coexistence; each pair needs a source-backed interaction path. |

Review rule: use an official maintained repository and a fixed commit; record file, method and
line; describe the enabling context and consumed/cancelled behaviour. If the result is uncertain,
leave the pair visible and allow an explicit user rule instead.

## Verified built-in scope

Only Litematica `easyPlaceUseKey` + vanilla `key.use` is built in. Evidence is pinned to
`sakura-ryoko/litematica@d1bd3ea91bd32c42a8dbecd0ab64385027f63d6d` (Litematica 0.26.17,
Minecraft 1.21.11): `Hotkeys.java:16` declares the binding, `KeyCallbacks.java:310-319` dispatches
it, and `WorldUtils.java:896` calls Minecraft's normal `useItemOn` path when easy-place conditions
are met. This is not a claim that every Litematica/malilib version or every Masa pair is safe.
