# Module availability by core

[简体中文](MODULE_AVAILABILITY_ZH.md) · [Configuration](CONFIGURATION.md)

The server's `sablelife-server.toml` controls module availability. Clients follow server snapshots.

- **Heart Core** supports 67 built-in modules, all enabled by default.
- **Survival Heart Core** supports 63. Command, Limb Loot, Arena and Blueprint Spawner are unavailable. Energy and property restrictions still apply.
- **Redstone Core** supports 33. Both this core and the Survival Heart Core default to Message Display off and all other supported module switches on.

Redstone Core Linear Movement uses collision-checked Travel; Teleport and Force Movement are locked. Its Move Set checks target requirements but ignores health conditions while retaining priority, weight, timing and repeat rules. Switches cannot grant capabilities outside a core's catalog.

## Configuration

```toml
# Ordinary Heart Core editing in Survival; independent of the Survival Heart Core.
allowEditHeartCoreUnderSurvivalMode = false

# Natural blueprint spawning master switch.
enableWildEncounters = true

[modules]
allowBlockInteractionPlacement = true

[modules.heartCore]
melee = true
health_phase = true
sound = true
message_display = true

[modules.survivalHeartCore]
melee = true
armor = true
message_display = false
disabledAddonModules = ["example:alarm"]

[modules.redstoneCore]
move_set = true
linear_movement = true
wireless_redstone = true
visual_shockwave = true
block_interaction = true
```

Ordinary Heart Core Survival editing includes loot, experience and terrain destruction. Virtual Command Block editing and ordinary Heart Core Message Display editing require Creative mode and operator permissions. Server blueprint selection also requires operator permissions.

On Survival Heart Cores and Redstone Cores, [Message Display](MESSAGE_DISPLAY.md) defaults to local delivery when enabled. Global delivery requires permission in that core’s configuration and broadcast enabled in the module.

In `[modules]`, `allowBlockInteractionPlacement` controls Block Interaction’s placement action for all three cores in World and Structure modes. It defaults to `true`. Set it to `false` to allow dye and empty-hand interactions only. Existing block stacks can be withdrawn and are skipped when the module selects dye.

Each core table has its own `disabledAddonModules` list for Java addon and Datapack module IDs. The existing `modules.disabledAddonModules` list still disables those IDs across all cores. Both lists preserve saved module settings.

Energy settings retain the internal `[survivalTokens]` table and `Token` key names for configuration compatibility. The UI calls this resource **Energy**. `depositValues` contains item fuel entries as `item_id=value`; there is no separate primary copper entry. Fluid entries use `fluidDepositValues`. Module multipliers are under `[survivalTokens.moduleMultipliers]`.

## Disabling and restoring

- `false` removes a type from Add/preset catalogs and suspends existing instances without deleting settings. Instances can be inspected and deleted; forged add/copy/edit requests are rejected.
- Restoring `true` preserves saved enable states and bindings. A permitted enabled module with an active trigger may run immediately.
- Loaded config changes clear transient runtimes on the next core tick. Persistent signals, loops, held control effects and summoned weapons stop. Allowed modules restart; in-progress Move Sets and counters restart.
- Independent projectiles already launched and vanilla effects already applied are not rolled back. Arena countdowns pause while Arena is disabled.

`enableWildEncounters = false` stops automatic/test spawning and suspends encounter lifetime cleanup while retaining rules and tracked records. It does not delete spawned objects or stop an independently active creature's AI.

Entity Pass Through also requires a compatible runtime. A dash means unsupported.

## Signal

| Module | Key | Heart | Survival | Redstone |
| --- | --- | --- | --- | --- |
| Move set | `move_set` | On | On | On |
| Health phase signal | `health_phase` | On | On | — |
| Signal logic | `signal_logic` | On | On | On |
| Target State Sensor | `target_state_sensor` | On | On | On |
| Chat Sensor | `chat_sensor` | On | On | On |
| Combat event signal | `combat_event` | On | On | — |
| Hit counter | `hit_counter` | On | On | — |
| Damage accumulation trigger | `damage_accumulation` | On | On | — |
| Pulse sequence | `sequence` | On | On | On |
| Wireless redstone | `wireless_redstone` | On | On | On |
| Virtual command block | `command` | On | — | — |
| Target sensor | `sensor` | On | On | On |
| Target alignment | `navigation` | On | On | On |
| Contact Sensor | `contact_sensor` | On | On | On |
| Velocity Sensor | `velocity_sensor` | On | On | On |
| Sound Sensor | `sound_sensor` | On | On | On |

## Weapon

| Module | Key | Heart | Survival | Redstone |
| --- | --- | --- | --- | --- |
| Summoned weapon | `summoned_weapon` | On | On | — |
| Persistent area damage | `surface_field` | On | On | — |
| Sensor Mine | `sensor_mine` | On | On | — |
| Sphere blast | `sphere_blast` | On | On | — |
| Slash | `slash` | On | On | — |
| Melee | `melee` | On | On | — |
| Flamethrower | `flame` | On | On | — |
| Arrow launcher | `arrow` | On | On | — |
| Gun | `gun` | On | On | — |
| Mortar | `mortar` | On | On | — |
| Energy Orb | `energy_orb` | On | On | — |
| Hovering homing salvo | `homing` | On | On | — |
| Laser beam | `laser` | On | On | — |
| Ground strike | `ground_strike` | On | On | — |
| Earthquake wave | `quake` | On | On | — |
| Attraction | `pull` | On | On | — |
| Movement freeze | `freeze` | On | On | — |
| Grab / restraint | `grab` | On | On | — |
| Shockwave | `pulse` | On | On | — |

## Function

| Module | Key | Heart | Survival | Redstone |
| --- | --- | --- | --- | --- |
| Arena boundary | `arena` | On | — | — |
| Part damage modifier | `armor` | On | On | — |
| Health adjustment | `health_adjustment` | On | On | — |
| Linear movement | `linear_movement` | On | On | On |
| Auto facing | `auto_facing` | On | On | On |
| Signal turning | `signal_turn` | On | On | On |
| Gyroscope | `gyroscope` | On | On | On |
| Hover anchor | `hover_anchor` | On | On | On |
| Visual Effects | `visual_shockwave` | On | On | On |
| Distortion trail | `distortion_trail` | On | On | On |
| Particle effects | `particles` | On | On | On |
| Health bar display | `health_bar` | On | On | — |
| Item display | `item_display` | On | On | On |
| Trigger sound | `trigger_sound` | On | On | On |
| Sound | `sound` | On | On | On |
| Combat BGM | `bgm` | On | On | On |
| Limb loot | `loot` | On | — | — |
| Blueprint generation | `blueprint_spawn` | On | — | — |
| Entity hitbox | `entity_hitbox` | On | On | — |
| Block Interaction | `block_interaction` | On | On | On |
| Part Break | `part_break` | On | On | — |
| Message Display | `message_display` | On | Off | Off |
| Propulsion | `propulsion` | On | On | On |
| Motion damping | `motion_damping` | On | On | On |
| Entity Pass-through | `entity_pass_through` | On | On | On |
| Light Source | `light_source` | On | On | On |
| Altitude Control | `altitude_control` | On | On | On |
| Step Assist | `step_assist` | On | On | On |
| Mob Model | `mob_model` | On | On | On |
| Change Ownership | `change_owner` | On | On | — |
| Teleport Dodge | `ender_dodge` | On | On | — |
| Relative Follow | `relative_follow` | On | On | On |
