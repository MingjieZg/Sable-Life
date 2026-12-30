# Creating a Sable Life module addon

[简体中文](MODULE_ADDON_API_ZH.md) · [Documentation](README.md) · 0.1.614

An addon is a separate NeoForge mod. Declare Sable Life as a required dependency on both sides and compile against the matching Sable Life JAR. Install the addon and Sable Life on the server and all clients. Register definitions in your mod constructor on both sides. Only the server creates and runs behavior instances.

Use `dev.sablelife.api.module` for integration. The [Marker Chime example](../examples/module-addon/src/main/java/dev/sablelife/exampleaddon/ExampleModuleAddon.java) registers a function module with a numeric volume option and one marked block face. Give each module a stable `namespace:path` ID in your own namespace and supply the name, description and option translations in your own language resources.

## Try the example

From the project root, use Java 21 to build the matching Sable Life candidate and example addon.

```powershell
.\gradlew.bat exampleAddonJar
```

`build/libs/` contains the Sable Life JAR and `sablelife-example-addon-1.0.0.jar`. The example declares Sable Life `0.1.404` as its minimum version. Use the same Sable Life build on the server and all clients. When adapting the example to your own project, declare the version range you support in your addon’s `META-INF/neoforge.mods.toml`.

1. Install both files and Sable Life’s dependencies in an isolated test profile.
2. Open an assembled structure’s core dashboard. Use **+ Add** to select **Marker Chime**. Set **Chime volume** and mark a face on the structure.
3. Set the trigger to an internal wireless channel and give that channel a signal. The core must be operational. The chime plays once at the mark when the trigger becomes active. Let the signal turn off before triggering again.
4. Save and reopen the world. The module, option, mark and trigger remain in the core. If you remove the addon, its saved row is disabled and identified by its ID. Reinstall the addon to make that row usable again.

## Try the 0.1.470 API demo

Run `.\gradlew.bat apiDemoAddonJar` with Java 21 to build the matching Sable Life JAR and `sablelife-api-demo-addon-1.0.2.jar` in `build/libs/`. Demo 1.0.2 supports Sable Life 0.1.470 and 0.1.500 or later. Replace the 1.0.1 demo when upgrading to 0.1.518. Install both JARs with Sable Life's dependencies in a test profile.

1. Assemble a regular Heart Core. Add **API Demo** from the **Signal** category. Leave the module on **Always**. It does not need a mark.
2. In **Wireless Channel**, add and enable channel 1 in **Sequence / internal** mode and keep the master switch on. The demo's **Output channel** defaults to 1. The **API Demo** page follows the built-in pages in **Core settings**.
3. Activate the core and spawn a cow in view within 12 blocks. Green particles mark the target, and sparks above the core indicate that the module read the channel as powered. The first acquisition sends strength 15 for half a second, then the module holds strength 7 while a target stays visible. Move the cow out of range to see the channel clear.
4. To compare settings, release the core, reduce **Search radius** or switch **Target type** to **Players**, and reactivate. Player targeting follows the core's eligibility rules.
5. Activate, release, override, or defeat a regular Heart Core while standing within 16 blocks to see a corresponding chat message. The demo reports these events even if that core has no demo module.

## Build your own addon

In your NeoForge 1.21.1 project, place the Sable Life JAR in `libs/` and add it to your compile classpath. Install Sable Life and its dependencies in your test profile.

```groovy
dependencies {
    compileOnly files('libs/sablelife-1.21.1-v0.1.614.jar')
}
```

Use your own mod ID and copy the Sable Life dependency entry from the [example metadata](../examples/module-addon/src/main/resources/META-INF/neoforge.mods.toml). Register your definition from your `@Mod` constructor. Include your translations under `assets/<your_mod_id>/lang/` when you build your addon JAR.

## Module lifecycle

- `ModuleDefinition` declares the module’s display category, supported core types, mark mode and numeric options. The dashboard saves and validates option values on the server. Keep IDs and option keys stable across versions.
- `NONE` needs no mark. `POINT` uses one marked face. `AREA` uses the two corners accepted by the normal marking system. `ModuleContext` exposes the marks and their transformed world-space normals, plus the current core position.
- `ModuleBehavior.onStart` runs when an operational core’s module first has a valid mark and an active trigger. `onTick` also runs that tick and continues while those conditions hold. `onStop` runs when the activation ends or the core runtime is cleared. The next activation uses a fresh instance. Store persistent player settings as options and keep temporary state in the behavior instance. Use the context within the callback.
- Server administrators can disable individual IDs globally via `modules.disabledAddonModules` or by core via [per-core switches](MODULE_AVAILABILITY.md) in `sablelife-server.toml`. The module picker and scheduler use the server’s decision. Addons inherit the core’s editing permissions and trigger modes, including Move Set action windows. Declare Survival support only when your behavior follows the server’s intended Energy and gameplay rules. Built-in Energy pricing applies to built-in skills.

## Verify the candidate

Use the project’s prepared NeoForge runtime with Java 21 and Python. Each script invocation makes a fresh isolated run directory and retains its logs.

```powershell
.\gradlew.bat exampleAddonJar gameTestClasses prepareGameTestServerRun prepareCoreModuleAuditClientRun
python scripts/test-module-addon.py
python scripts/test-module-addon.py --singleplayer
python scripts/test-module-addon.py --network
```

The default scenario saves an assembled structure and restarts the same world with the addon removed, then installed again. The client scenarios use the module picker, numeric editor, trigger selector and marking interaction. The multiplayer scenario runs an English author and a Simplified Chinese observer against the same dedicated server.

## Core Settings pages

Register a page with `CoreSettingsRegistry` from your addon's mod constructor on both sides. Use a Sable Life build that includes this API on the server and clients.

```java
import dev.sablelife.api.core.CoreSetting;
import dev.sablelife.api.core.CoreSettingsPage;
import dev.sablelife.api.core.CoreSettingsRegistry;
import dev.sablelife.api.module.ModuleDefinition.Core;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.common.Mod;

import java.util.List;
import java.util.Set;

@Mod("exampleaddon")
public final class ExampleAddon {
    private static final ResourceLocation PAGE =
            ResourceLocation.fromNamespaceAndPath("exampleaddon", "assistance");

    public ExampleAddon() {
        CoreSettingsRegistry.register(new CoreSettingsPage(
                PAGE, "core.exampleaddon.assistance", Set.of(Core.HEART, Core.SURVIVAL),
                List.of(
                        CoreSetting.toggle("enabled", "core.exampleaddon.enabled", true),
                        CoreSetting.integer("delay", "core.exampleaddon.delay", 0, 60, 5, 1),
                        CoreSetting.decimal("range", "core.exampleaddon.range", 0, 32, 4.5, 0.25)
                )));
    }
}
```

- Use a stable page ID in your namespace, up to 64 characters including the namespace. Field keys must start with a lowercase letter and contain up to 58 lowercase letters, digits or underscores. Supply the page title and field names in your addon's language files.
- Select `Core.HEART`, `Core.SURVIVAL`, or `Core.REDSTONE` for each supported core type. The screen sorts matching pages by ID and appends them after the built-in pages. The first addon page is page 8 for a Heart Core, page 4 for a Survival Heart Core and page 2 for a Redstone Core.
- Integer and decimal settings take a minimum, maximum, default and mouse wheel step in the units shown to players. Toggle settings use true or false defaults. The server applies the same access and edit rules as built-in Core Settings and validates each value.
- On the server, call `CoreSettingsRegistry.value(core, PAGE, "range")` with the Heart Core block entity to read the current value. Toggles read as `0` or `1`. The default applies if the field has no valid saved value. An unknown page, unknown field or unsupported core type raises `IllegalArgumentException`.
- Each core stores its settings by page and field IDs. The UI page number can change as addons are installed or removed. Saved values for a missing addon remain in the core and are available again after reinstallation.

### Choices and descriptions

Use `CoreSetting.choice` for a localized picker. Each option has a stable ID and a translation key. The core stores the selected ID, so reordering the list keeps the same selection. If an option temporarily disappears, the default is displayed and the saved ID is kept until the player selects another option.

```java
var behavior = CoreSetting.choice("behavior", "core.exampleaddon.behavior", "guard", List.of(
        new CoreSetting.Choice("guard", "core.exampleaddon.behavior.guard"),
        new CoreSetting.Choice("retreat", "core.exampleaddon.behavior.retreat")
)).withDescription("core.exampleaddon.behavior.help");
```

`withDescription` adds a localized tooltip to any field type. Use `context.coreChoice(PAGE, "behavior")` in a module callback, or `CoreSettingsRegistry.choice(core, PAGE, "behavior")` on the server. Both return the selected option ID.

### Read settings from a module

In a `ModuleBehavior` callback, call `context.coreSetting(PAGE, "range")`. It reads the module's actual core, including on an assembled Sable body, and follows the same default and validation rules as `CoreSettingsRegistry.value`. Core-wide settings and the module's own `context.option(key)` values can be used together.

## Move Set conditions

Java addons can register conditions that appear as switches on extra pages of the Conditions editor. Each move saves its enabled conditions by resource ID. Register during addon initialization on both physical sides. Supply translation keys for the label and tooltip, and specify which core types offer the condition.

```java
import dev.sablelife.api.core.CoreStatusApi;
import dev.sablelife.api.module.ModuleDefinition.Core;
import dev.sablelife.api.moveset.MoveSetConditionRegistry;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

MoveSetConditionRegistry.register(new MoveSetConditionRegistry.Definition(
    ResourceLocation.fromNamespaceAndPath("example", "low_health"),
    "condition.example.low_health",
    "condition.example.low_health.help",
    Set.of(Core.HEART, Core.SURVIVAL),
    context -> {
        var core = CoreStatusApi.read(context.level(), context.creatureId());
        return core != null && core.health() <= core.maxHealth() * 0.3;
    }
));
```

The predicate runs on the logical server thread when the move is considered for selection or interruption. Return `true` when the condition passes. Keep the predicate fast and free of side effects, since it can be checked repeatedly while another move is running. The context includes the creature, Move Set and move IDs. All enabled conditions must pass. An addon condition can be the only reaction condition on a Priority move and use the existing interruption rules. A move can additionally require a target.

Each move can enable up to 16 addon conditions. Use a stable, namespaced ID of at most 64 characters. A condition starts off on new and existing moves. If the addon is missing, a move with that condition enabled remains ineligible and keeps its saved ID. Restoring the addon makes it available again, and the editor lets players turn off unavailable conditions. The **Ignore all** mode bypasses both built-in and addon conditions. **Ignore target and HP phase** still evaluates addon conditions, including on moves without a target.

## Core status and target queries

Use `CoreStatusApi.read(level, creatureId)` on the server thread, or `context.coreStatus()` during a module callback. The snapshot provides the core type, lifecycle state, health, maximum health, operational status, world position and effective faction. Redstone Cores report the `CONTROL` state and zero health. Unavailable cores return `null`.

- `CoreTargetApi.alliedCores(level, firstId, secondId)` checks the effective factions of two loaded cores, including override factions.
- `canTargetCore(level, coreId, targetCoreId)` and `canTargetEntity(level, coreId, entityId)` check shared target eligibility for an already known target. Range, visibility and attack-specific filters still apply at the point of use.
- `sensorTarget(level, coreId, sensorModuleId)` and `context.sensorTarget(sensorModuleId)` read a selection sampled by an existing Target Sensor in the current tick. A sensor configured for distance output, sight memory or used as a tracking source maintains this selection. The result includes its target ID, world-space aim point and visibility flag. Plain binary detection can run without retaining a target, and these calls do not start a new search.

### Search for targets

This query uses the core. To configure a sensor’s separate order or a signal override in game, see [Target selection](TARGETING.md).

Call `CoreTargetApi.search(level, coreId, query)` on the server thread. For example, `new CoreTargetApi.Query(24, CoreTargetApi.TargetType.ALL, 8, true)` requests up to eight eligible targets in a 24-block radius with line of sight.

- Choose `PLAYERS`, `MOBS`, `LIFE_CORES` or `ALL`. The search uses the core's existing whitelist, faction, target priority and retaliation rules. Returned targets contain their ID, concrete type and world-space position.
- The radius must be positive and at most 64 blocks. The result limit is 1–32. A search with line of sight checks up to 64 ranked candidates and uses already loaded terrain.
- Equal queries on the same core reuse the result for that tick. A core can run four distinct queries per tick. `LIMIT_REACHED` means a new query can be retried on a later tick. `UNAVAILABLE` covers unloaded or inactive sources, calls off the server thread, and callbacks invoked during another search in the same level. `READY` can contain an empty target list.

## Internal wireless channels

Use the one-based channel number shown in the Wireless Channel panel. Configure the channel as **Sequence / internal** and enable it. These methods run on the server thread.

- `context.internalSignal(channel)` reads the current effective strength on the module's core. `CoreSignalApi.read(level, creatureId, channel)` reads it on an already loaded core by creature ID. An unavailable channel reads as zero.
- `context.setInternalSignal(channel, strength)` contributes a strength from 0 to 15 during `onStart` or `onTick`. Renew a held output in each `onTick`. The next wireless tick samples the submitted values. Output ends when the module stops, fails or stops renewing it.
- `CoreSignalApi.pulse(level, creatureId, sourceId, channel, strength, ticks)` queues a 1–15 signal for 1–12,000 ticks of the receiving core. It returns false if the core or channel cannot accept the request. Give the producer a stable ID in your addon namespace. The API looks up only loaded cores in the supplied level.
- The strongest active contribution wins. Repeated pulses from the same source on the same channel at the same strength extend their overlap without restarting the edge. Existing channel latch settings still apply.

## Core death notification

Listen for `dev.sablelife.api.core.CoreDeathEvent` on the NeoForge game bus. The event runs on the server after ordinary lethal damage, forced death or a lethal health adjustment has completed its normal core handling. It carries the dying creature's ID, server level, core type and world-space position. A Survival Heart Core's event retains the creature ID from before its return to dormancy.

For example, an addon that pairs leg core IDs with a parent core can send a pulse to its own configured parent channel when a leg dies. Set a Move Set on the parent to listen for that internal channel.

```java
import dev.sablelife.api.core.CoreDeathEvent;
import dev.sablelife.api.core.CoreSignalApi;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@EventBusSubscriber(modid = "exampleaddon")
public final class LegDeathRelay {
    private static final ResourceLocation SOURCE =
            ResourceLocation.fromNamespaceAndPath("exampleaddon", "leg_death");

    // Populate from the addon's own server-side binding system.
    private static final Map<UUID, UUID> PARENT_BY_LEG = new HashMap<>();

    @SubscribeEvent
    public static void legDied(CoreDeathEvent event) {
        UUID parent = PARENT_BY_LEG.get(event.creatureId());
        if (parent != null) {
            CoreSignalApi.pulse(event.level(), parent, SOURCE, 1, 15, 20);
        }
    }
}
```

## Other core lifecycle notifications

Subscribe on the NeoForge game bus. These events report completed server operations and include the level, creature ID, core type and world position.

| Event | When it fires | Additional data |
| --- | --- | --- |
| `CoreActivatedEvent` | A dormant core becomes active, including automatic activation | `playerId()` is the activating player's UUID if there was one |
| `CoreReleasedEvent` | A player releases a living core | `playerId()` identifies the player, and `newCreatureId()` is the dormant core's replacement ID |
| `CoreOverrideSucceededEvent` | A server-validated override becomes active | `playerId()` identifies the operator, and `expiresAt()` is the server game time when the override expires |

## Heart Core Override

### Custom items with the built-in interaction

Compile against a Sable Life build containing this API, such as 0.1.500, and use that build on the server and clients. Register an item derived from `dev.sablelife.item.OverrideToolItem` in your addon's own namespace. The item shares the built-in tool's aiming, hold-to-charge interaction, interruption rules, feedback, temporary control and cooldown. The same core settings apply, including the success output channel.

Set your own item properties, model, texture and attributes. You can also override `getUseAnimation` and unrelated item methods. Sable Life owns `use`, `getUseDuration`, `onUseTick` and `releaseUsing` so the interaction follows the same server checks for every subclass.

The built-in HUD displays automatically. Override `showsDefaultOverrideHud(ItemStack stack)` to hide it for particular stacks or for your whole item.

```java
import dev.sablelife.item.OverrideToolItem;
import net.minecraft.world.item.ItemStack;

public final class AddonOverrideTool extends OverrideToolItem {
    public AddonOverrideTool(Properties properties) {
        super(properties);
    }

    @Override
    public boolean showsDefaultOverrideHud(ItemStack stack) {
        return false;
    }
}
```

### Draw your own HUD

In a client-only render handler, use `dev.sablelife.api.client.CoreOverrideClientApi.view()` on the render thread. Check that the local player's main hand holds your item before drawing your HUD. The call returns a read-only `View` for the locally held Override tool, or `null` when the built-in visibility and aim checks have no status to display. The data remains available when your item hides the built-in HUD.

| View accessor | Meaning |
| --- | --- |
| `phase()` | Current `OverrideToolItem.Phase` to display. |
| `body()` | UUID of the Sable body used for the preview or charge. During charging this can be an attached part. |
| `seconds()` | Configured control duration for `AVAILABLE`, remaining time for `ACTIVE` or `COOLDOWN`, and 0 for other phases. |
| `chargeTicks()` | Required charge time in game ticks. |
| `elapsedTicks()` | Elapsed charge progress during `CHARGING`, with the same client interpolation as the built-in HUD. Other phases return 0. |
| `withinChargeReach()` | Range hint for presentation. Charging itself requires the server to validate a direct hit and reach. |
| `name()` | Target name during `CHARGING`, when available. Empty in other phases. |

The client API uses the same loaded-body and line-of-sight checks as the built-in HUD. The base item handles input and networking. Keep references to `CoreOverrideClientApi` in code loaded only on clients.

### Custom server-side delivery

Use `dev.sablelife.api.CoreOverrideApi.status(core, player)` on the server thread to read the state, required charge time and remaining control or cooldown. The player and target core must be in the same loaded level.

After your tool has validated its hit, reach and completed charge on the server, call `CoreOverrideApi.tryActivate(core, player)`. It returns whether a new override started. Sable Life checks the core type, its per-core setting, eligibility, any active override and the shared cooldown. The state can change between the read and the action, so use the activation result for success feedback. A successful call enters the same override state as the built-in tool.

```java
var status = CoreOverrideApi.status(core, player);
if (status.state() == CoreOverrideApi.State.AVAILABLE && serverValidatedCharge) {
    boolean started = CoreOverrideApi.tryActivate(core, player);
    // Play the addon's success feedback if started is true.
}
```
