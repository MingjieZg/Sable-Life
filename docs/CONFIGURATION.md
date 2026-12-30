# Server configuration

[简体中文](CONFIGURATION_ZH.md) · [Documentation](README.md)

Edit `sablelife-server.toml` on the server that owns the world. For single-player, use that save’s `serverconfig` directory. Stop the server, back up the existing file and edit the keys in place. Start the world again and check the module picker. An existing value wins over a new default.

## Limits and permissions

These keys belong at the top level, before any TOML table. The example shows defaults. Each projectile must fit both the world and creature budgets.

```toml
maximumModulesPerCreature = 512
maximumWirelessChannels = 256
maximumRedstoneOutputFaces = 16
maximumEntityHitboxesPerCreature = 8
maximumProjectilesPerWorld = 8192
maximumProjectilesPerCreature = 2048
particlePointsPerPlayerTick = 8192
allowEditHeartCoreUnderSurvivalMode = false
allowSurvivalHeartCoreTerrainBreaking = true
```

- `maximumModulesPerCreature` accepts 16–1024. Lowering it blocks new additions at the limit. Saved modules are retained up to 1024. If **+ Add** is grey, check the count and your editing permissions.
- Wireless channels accept 1–65535. The hitbox cap accepts 1–32. Particle points are budgeted per player per tick, independently of projectile limits.
- The first permission lets Survival players edit ordinary Heart Cores. The second permits terrain damage on Survival Heart Cores when the attack itself allows it. Neither grants operator permissions.

## Module switches

For example, to disable Energy Orb only on Survival Heart Cores, change the existing line in the following table. Do not create a second copy of the table.

```toml
[modules.survivalHeartCore]
energy_orb = false
```

Use [the core comparison](MODULE_AVAILABILITY.md) for exact keys. Disabling suspends the module and preserves its settings. After restoring the switch, an enabled module with an active trigger can start immediately. Reloading can restart counters and Move Sets. Already launched projectiles can remain in flight.

## Survival Heart Core energy

Under `[survivalTokens]`, `depositValues` lists items such as `minecraft:copper_ingot=10`. `fluidDepositValues` lists fluids. Keep the other entries when editing a list. Activation and healing default to one unit per HP each. The internal names `activationTokensPerHealth` and `healingTokensPerHealth` remain unchanged.

For Energy Orb, use `energy_orb` under `[survivalTokens.moduleMultipliers]` for the price multiplier. The switch with the same name under `[modules.survivalHeartCore]` controls availability. For a newly configured orb, count possible direct hits after piercing decay. Add the enabled explosion cost once per orb. Multiply the sum by the rate and round up.

```text
D = 10 + 5 + 2.5 = 17.5
base = (1 + speed) × D × max(1, diameter / 2)
blast = blastRadius × blastDamage if enabled, otherwise 0
cost = ceil(max(1, base + blast) × rate)
```

Here the initial damage is 10 with two extra hits at 50% retention. At speed 1, diameter 4, rate 1 and no explosion, the cost is 70 even if only one hit lands. Older orbs keep their legacy price until resized or piercing is enabled.

See [Message Display](MESSAGE_DISPLAY.md) for audience limits and [Wild Encounters](WILD_ENCOUNTERS.md) for spawning budgets.
