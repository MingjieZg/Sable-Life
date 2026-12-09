# Creating a Sable Life module addon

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

## Build your own addon

In your NeoForge 1.21.1 project, place the Sable Life JAR in `libs/` and add it to your compile classpath. Install Sable Life and its dependencies in your test profile.

```groovy
dependencies {
    compileOnly files('libs/sablelife-neoforge-1.21.1-v0.1.404.jar')
}
```

Use your own mod ID and copy the Sable Life dependency entry from the [example metadata](../examples/module-addon/src/main/resources/META-INF/neoforge.mods.toml). Register your definition from your `@Mod` constructor. Include your translations under `assets/<your_mod_id>/lang/` when you build your addon JAR.

## Module lifecycle

- `ModuleDefinition` declares the module’s display category, supported core types, mark mode and numeric options. The dashboard saves and validates option values on the server. Keep IDs and option keys stable across versions.
- `NONE` needs no mark. `POINT` uses one marked face. `AREA` uses the two corners accepted by the normal marking system. `ModuleContext` exposes the marks and their transformed world-space normals, plus the current core position.
- `ModuleBehavior.onStart` runs when an operational core’s module first has a valid mark and an active trigger. `onTick` also runs that tick and continues while those conditions hold. `onStop` runs when the activation ends or the core runtime is cleared. The next activation uses a fresh instance. Store persistent player settings as options and keep temporary state in the behavior instance. Use the context within the callback.
- Server administrators can disable individual IDs via `modules.disabledAddonModules` in `sablelife-server.toml`. The module picker and scheduler use the server’s decision. Addons inherit the core’s editing permissions and trigger modes, including Move Set action windows. Declare Survival support only when your behavior follows the server’s intended Energy and gameplay rules. Built-in Energy pricing applies to built-in skills.

## Verify the candidate

Use the project’s prepared NeoForge runtime with Java 21 and Python. Each script invocation makes a fresh isolated run directory and retains its logs.

```powershell
.\gradlew.bat exampleAddonJar gameTestClasses prepareGameTestServerRun prepareCoreModuleAuditClientRun
python scripts/test-module-addon.py
python scripts/test-module-addon.py --singleplayer
python scripts/test-module-addon.py --network
```

The default scenario saves an assembled structure and restarts the same world with the addon removed, then installed again. The client scenarios use the module picker, numeric editor, trigger selector and marking interaction. The multiplayer scenario runs an English author and a Simplified Chinese observer against the same dedicated server.

## Heart Core Override

### Custom items with the built-in interaction

Compile against a 0.1.470 development build containing this API, and use that build on the server and clients. Register an item derived from `dev.sablelife.item.OverrideToolItem` in your addon's own namespace. The item shares the built-in tool's aiming, hold-to-charge interaction, interruption rules, feedback, temporary control and cooldown. The same core settings apply, including the success output channel.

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
