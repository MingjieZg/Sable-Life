# Wild Encounter Tool

[简体中文](WILD_ENCOUNTERS_ZH.md) · [Documentation](README.md)

Use Creative mode with game master permissions. Check [Photomancy compatibility](PHOTOMANCY_COMPATIBILITY.md) first. Add a blueprint in the intended dimension, set its conditions and enable the rule. Try a test spawn in a copy of the world before saving a preset. Players do not need Creative mode for automatic encounters.

## Which saves receive the rules?

Open **Presets**. **Client Whole Saves** stores an automatic preset in `SableLife-WildLists/global.nbt` under the game instance directory. A dedicated server uses its own server directory. A joining player cannot bring a local automatic preset onto a remote server. Copy the required blueprints separately when moving presets.

At server startup the enabled preset supplies missing rules to new and existing saves. A rule is identified by dimension ID and blueprint filename. Local rules win, even when disabled. Previously handled keys are remembered so a local deletion can survive a restart. Older dimension opt-outs are respected. Unavailable entries are skipped and logged. Disabling the preset leaves imported rules in place.

Counts and cooldowns belong to each save. A limit of one can therefore produce one boss in each save. For a boss exclusive to one save, keep its rule local and leave it out of the automatic preset.

## Manual presets and commands

- **Save / Update** copies the current rules into a new or existing preset. Use 1–48 letters (A–Z, a–z), digits, underscores or hyphens. Files are named `wild-<name>.nbt` in the same folder. The file limit is 4 MiB.
- **Merge** adds missing keys. **Replace** replaces the rule list across dimensions. Existing encounters and their tracking data survive replacement. Check the confirmation carefully. If the list changes, review it again before confirming.
- `/sablelife wild export boss_set` writes a named list. `/sablelife wild import boss_set` rejects a conflicting rule with the same key and different settings. Use **Merge** to keep local values while adding other entries. Manual imports validate the list before applying it.

## Troubleshooting

Check the rule, biome, cooldown, nearby count and free space. Workbench protection checks the horizontal footprint of the entire blueprint, even high above a vanilla crafting table. Crafting tables on Sable structures do not count. These are top-level [server defaults](CONFIGURATION.md).

```toml
enableWildEncounters = true
maximumWildEncounters = 64
maximumNearbyWildEncounters = 4
wildWorkbenchProtectionRadius = 64
maximumWildBlueprintBlocks = 262144
maximumWildBlueprintParts = 128
maximumWildBlueprintBytes = 268435456
maximumWildBlueprintHorizontalSize = 256
wildPlacementScanVoxels = 4194304
maximumWildClearedBlocks = 131072
```

Turning off `enableWildEncounters` stops automatic and test spawns and pauses lifetime cleanup. It preserves tracked encounters and their rules. Active creatures can still act.
