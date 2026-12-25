# Ownership and chat events

Use the server-side types in `dev.sablelife.api.core`. The owner identifies whom a creature follows and protects. This does not give the player build, edit, loot, territory, command or faction management rights.

## Read and request

Call these methods on the server thread with a loaded core's creature UUID. They do not load chunks. Use the real, connected player who initiated the request. The server checks the editor's permissions, distance or existing authorized remote session, core state and the proposed owner's session and dimension. A temporary Override cannot authorize a transfer. Do not accept an editor UUID from a network payload.

```java
// level, creatureId, editor and candidate come from server-side context.
OwnerIdentity expected = OwnershipApi.getOwner(level, creatureId);
if (expected == null) return;             // Unloaded or off-thread
if (expected.present()) return;           // Includes unresolved legacy names
var reason = ResourceLocation.fromNamespaceAndPath("example", "rescue");
OwnershipResult result = OwnershipApi.trySetOwner(
    level, creatureId, expected, editor, candidate, false, reason);
if (!result.success()) {
    // Handle the rejection without issuing a reward.
    return;
}
```

Use `tryClearOwner(level, creatureId, expected, editor, reason)` for an explicit removal. To replace a previous owner, supply the current snapshot and explicitly allow replacement. That flag does not authorize editing. The reason is a resource ID of up to 128 characters. It never grants a permission. Do not retry against a fresh snapshot without checking the user's intent.

- `getOwner` returns null for an unavailable core. An empty identity means unowned. A nonempty name with no UUID is a legacy or offline owner. Do not treat this as an unowned core.
- A matching online player can resolve an old name when a core loads or a player joins. Once bound, a UUID takes priority over the old login name. Profile refreshes do not constitute transfers.
- Only `SUCCESS` represents a commit. `UNCHANGED`, `ALREADY_OWNED` and `STALE` do not emit a committed event. Other outcomes include `NO_PLAYER`, `DENIED`, `CANCELLED`, `UNAVAILABLE`, `INVALID`, `OVERRIDDEN`, `FACTION_DENIED`, `BUSY` and `LISTENER_FAILED`.

## Listen on the NeoForge game bus

```java
@SubscribeEvent
public static void before(OwnerChangingEvent event) {
    var change = event.change();
    if (change.previous().present() && change.source() == OwnerChange.Source.ADDON)
        event.setCanceled(true); // Example policy against addon replacements and clears.
}

@SubscribeEvent
public static void after(OwnerChangedEvent event) {
    var change = event.change();
    // A successful transfer, including change.previous(), change.next()
    // and the previous and next persistent faction IDs.
}
```

Both events carry the server level, creature UUID, owner snapshots, old and new factions, source and reason. Module ID and initiator UUID are optional. Automated selection of a nearby player does not imply the player requested the action. The cancellable event runs after initial validation. The server checks the request again before commit. Recursive requests for this core return `BUSY`. A failing pre-commit listener prevents this request. A failed post-commit notification cannot undo a transfer. Handle exceptions in listeners. Never grant rewards from pre-commit events.

`ChatSensorTriggeredEvent` is an independent notification. It exposes `dimension()`, `creatureId()`, `moduleId()`, `ruleId()`, `playerId()`, `tick()`, `eventId()`, `channel()` and `strength()`. Channel zero means no channel. It contains no chat text. A match is not proof of a transfer. Posting this event or writing to the same wireless channel grants no ownership authority.

## Factions and automation

Manual changes and public API calls retain the core's faction. Change Ownership modules can keep it (default), clear it, or inherit a single public membership when the transfer succeeds. Inheritance takes a snapshot. Later membership changes do not reassign the core. A deleted faction can no longer authorize listeners. No one joins a faction through this operation.

Inheritance fails for zero or multiple memberships, private factions and unresolved assignments. Private assignments cannot be automatically removed. A clear-owner action cannot inherit a new faction. Failure commits neither owner nor faction. A real module trigger must authorize the entire action. Chat and interaction sources use the player involved in that action.

## Try the example

Build `ownershipAddonJar` with the project wrapper, then load the resulting optional addon alongside a build supporting this API. Stand near an unowned core that you have permission to edit and run `/ownership_demo <creature-uuid>`. A successful request claims it for the command sender. Repeating the command does not transfer ownership again. See [OwnershipDemo.java](../examples/ownership-addon/src/main/java/dev/sablelife/example/OwnershipDemo.java).

To run the integration tests with the example JAR, use `gradlew.bat runGameTestServer -PgameTestNamespaces=sablelife_owner_tests -PownershipAddonTests=true -PgameTestDirectory=runs/ownership-demo` from the project root.
