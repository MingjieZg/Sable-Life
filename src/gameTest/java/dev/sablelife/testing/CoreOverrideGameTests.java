package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.CoreOverride;
import dev.sablelife.heart.CoreOverrideSettings;
import dev.sablelife.heart.CoreRelations;
import dev.sablelife.heart.FactionRegistry;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartSettingsMenu;
import dev.sablelife.item.CommandWandItem;
import dev.sablelife.item.OverrideToolItem;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.ownership.LoadedCoreIndex;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@GameTestHolder("sablelife_override_tests")
@PrefixGameTestTemplate(false)
public final class CoreOverrideGameTests {
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("sablelife_tests");
    private static final DeferredItem<CustomOverrideWeapon> CUSTOM_OVERRIDE_WEAPON = ITEMS.register("custom_override_weapon",
            () -> new CustomOverrideWeapon(new Item.Properties().stacksTo(1)));

    private static final class CustomOverrideWeapon extends OverrideToolItem {
        private CustomOverrideWeapon(Properties properties) { super(properties); }

        @Override public boolean showsDefaultOverrideHud(ItemStack stack) { return false; }
    }

    @GameTest(template = "combat", batch = "core_override_settings")
    public static void OverrideSettingsValidateAndRoundTrip(GameTestHelper test) {
        verifyArtifact(test);
        var core = place(test, SableLife.HEART.get(), 3);
        var creative = TestActors.creative(test.getLevel());
        placeNear(creative, core);
        var settings = new HeartSettingsMenu(1, creative.getInventory(), core);
        var oldSave = core.saveWithoutMetadata(test.getLevel().registryAccess());
        test.assertTrue(core.overrideSettings().equals(CoreOverrideSettings.DEFAULTS)
                && settings.snapshot().getBoolean("OverrideEditable")
                && !settings.snapshot().getBoolean("overrideEnabled")
                && !edit(test, settings, creative, CoreOverrideSettings.OUTPUT_CHANNEL, 1),
                "Fresh core enabled override or accepted its disabled output field");

        test.assertTrue(edit(test, settings, creative, "overrideEnabled", 1)
                && edit(test, settings, creative, "overrideCharge", 8)
                && edit(test, settings, creative, "overrideDuration", 120)
                && edit(test, settings, creative, "overrideCooldown", 90)
                && edit(test, settings, creative, CoreOverrideSettings.OUTPUT_CHANNEL, 65535),
                "Creative settings transaction rejected");
        test.assertTrue(!edit(test, settings, creative, "overrideDuration", 121)
                && !edit(test, settings, creative, "overrideCharge", Double.NaN)
                && !edit(test, settings, creative, "overrideCharge", 1.5)
                && !edit(test, settings, creative, "overrideEnabled", 2)
                && !edit(test, settings, creative, CoreOverrideSettings.OUTPUT_CHANNEL, -1)
                && !edit(test, settings, creative, CoreOverrideSettings.OUTPUT_CHANNEL, 1.5)
                && !edit(test, settings, creative, CoreOverrideSettings.OUTPUT_CHANNEL, 65536),
                "Malformed or out-of-bounds settings accepted");
        var expected = new CoreOverrideSettings(true, 8, 120, 90, 65535);
        test.assertTrue(core.overrideSettings().equals(expected)
                && settings.snapshot().getInt("overrideCharge") == 8
                && settings.snapshot().getInt(CoreOverrideSettings.OUTPUT_CHANNEL) == 65535,
                "Rejected action changed settings or the UI missed the update");
        test.assertTrue(edit(test, settings, creative, CoreOverrideSettings.ENABLED, 0)
                        && !edit(test, settings, creative, CoreOverrideSettings.OUTPUT_CHANNEL, 3)
                        && core.overrideSettings().outputChannel() == 65535
                        && edit(test, settings, creative, CoreOverrideSettings.ENABLED, 1),
                "Disabling Override did not preserve the output channel");

        var copy = place(test, SableLife.HEART.get(), 6);
        placeNear(creative, copy);
        test.assertTrue(copy.pasteConfiguration(creative, core.copyConfiguration())
                && copy.overrideSettings().equals(expected), "Configuration copy lost author settings");
        var restored = new HeartBlockEntity(core.getBlockPos(), core.getBlockState());
        var saved = core.saveWithoutMetadata(test.getLevel().registryAccess());
        restored.loadWithComponents(saved, test.getLevel().registryAccess());
        test.assertTrue(restored.overrideSettings().equals(expected), "World save lost author settings");
        saved.getCompound(CoreOverrideSettings.TAG).remove("OutputChannel");
        restored.loadWithComponents(saved, test.getLevel().registryAccess());
        test.assertTrue(restored.overrideSettings().equals(new CoreOverrideSettings(true, 8, 120, 90)),
                "Prior settings gained an output channel or lost a timing");
        oldSave.remove(CoreOverrideSettings.TAG);
        restored.loadWithComponents(oldSave, test.getLevel().registryAccess());
        test.assertTrue(restored.overrideSettings().equals(CoreOverrideSettings.DEFAULTS), "An old save did not restore opt-in defaults");

        var actor = survival(test, "OverrideTester");
        placeNear(actor, core);
        test.assertTrue(!edit(test, settings, actor, "overrideEnabled", 0)
                && !edit(test, settings, actor, CoreOverrideSettings.OUTPUT_CHANNEL, 1)
                && core.overrideSettings().equals(expected), "Ordinary player altered creative author settings");
        for (var block : List.of(SableLife.SURVIVAL_LIFE_CORE.get(), SableLife.REDSTONE_CORE.get())) {
            var unsupported = place(test, block, 9);
            placeNear(creative, unsupported);
            var unsupportedMenu = new HeartSettingsMenu(1, creative.getInventory(), unsupported);
            test.assertTrue(!edit(test, unsupportedMenu, creative, "overrideEnabled", 1)
                    && CoreOverride.status(unsupported, actor).state() == CoreOverride.State.UNAVAILABLE,
                    "A non-creative core accepted override configuration or a targeting attempt");
        }
        test.succeed();
    }

    @GameTest(template = "combat", batch = "core_override_output", timeoutTicks = 50)
    public static void SuccessfulOverridePulsesOnlyTheConfiguredModuleChannel(GameTestHelper test) {
        var level = test.getLevel();
        var dormant = place(test, SableLife.HEART.get(), 3);
        var author = TestActors.creative(level);
        placeNear(author, dormant);
        configureOverrideOutput(test, dormant, author);
        var core = assemble(test, dormant);
        var wireless = core.wireless();
        var operator = survival(test, "OutputOperator");
        var friendly = survival(test, "OutputOwner");
        core.relations().ownerName(friendly.getScoreboardName());
        placeNear(operator, core);
        placeNear(friendly, core);
        activate(test, core);
        wireless.programOutputs("fixture", java.util.Map.of(0, 7, 1, 4));
        test.assertTrue(!CoreOverride.tryActivate(core, friendly) && wireless.output(0) == 7,
                "A rejected takeover changed the output");
        test.assertTrue(CoreOverride.tryActivate(core, operator) && wireless.output(0) == 15 && wireless.output(1) == 4,
                "A successful takeover did not emit on only its configured channel");
        test.runAfterDelay(10, () -> test.assertTrue(!CoreOverride.tryActivate(core, operator) && wireless.output(0) == 15,
                "Repeated takeover request replaced an active lease or its output"));
        test.runAfterDelay(19, () -> test.assertTrue(wireless.output(0) == 15,
                "The configured pulse ended before one second"));
        test.runAfterDelay(21, () -> {
            test.assertTrue(wireless.output(0) == 7 && wireless.output(1) == 4 && CoreOverride.active(core) != null,
                    "The success pulse persisted with the lease or disturbed another output");
            test.assertTrue(wireless.remove(0) && core.overrideSettings().outputChannel() == 0,
                    "Deleting the configured channel did not clear the reference");
            test.succeed();
        });
    }

    private static void configureOverrideOutput(GameTestHelper test, HeartBlockEntity core, ServerPlayer author) {
        for (int i = 0; i < 3; i++) core.wireless().channel(core.wireless().add()).set(6, 3);
        var menu = new HeartSettingsMenu(1, author.getInventory(), core);
        test.assertTrue(edit(test, menu, author, CoreOverrideSettings.ENABLED, 1)
                        && edit(test, menu, author, CoreOverrideSettings.OUTPUT_CHANNEL, 2)
                        && core.wireless().remove(0) && core.overrideSettings().outputChannel() == 1,
                "Could not configure the channel or preserve it across renumbering");
    }

    @GameTest(template = "combat", batch = "core_override_lease", timeoutTicks = 85)
    public static void HostileCoreTemporarilyChangesTargetsAndSharesCooldown(GameTestHelper test) {
        var level = test.getLevel();
        var core = place(test, SableLife.HEART.get(), 3);
        var author = TestActors.creative(level);
        placeNear(author, core);
        test.assertTrue(core.editCore(author, "overrideEnabled", 1, "")
                && core.editCore(author, "overrideDuration", 1, "")
                && core.editCore(author, "overrideCooldown", 2, ""), "Could not configure the fixture core");
        core = assemble(test, core);
        var nativeAlly = assemble(test, place(test, SableLife.HEART.get(), 7));
        var captureAlly = assemble(test, place(test, SableLife.HEART.get(), 11));
        var originalCommander = survival(test, "EmpireFleet");
        var captor = survival(test, "RebelCaptain");
        var teammate = survival(test, "RebelMember");
        var excluded = survival(test, "ExplicitFriend");
        var challenger = survival(test, "SecondPlayer");
        for (var player : List.of(originalCommander, captor, teammate, excluded, challenger)) placeNear(player, core);

        var factions = FactionRegistry.get(level.getServer());
        var empire = factions.create(originalCommander, "Empire " + core.creatureId().toString().substring(0, 8));
        var rebels = factions.create(captor, "Rebels " + core.creatureId().toString().substring(0, 8));
        test.assertTrue(empire != null && rebels != null && factions.joinPlayer(teammate, rebels), "Could not set up opposing factions");
        core.relations().ownerName("EmpireFleet");
        core.relations().exclude(excluded.getScoreboardName());
        core.relations().faction(empire);
        nativeAlly.relations().faction(empire);
        captureAlly.relations().faction(rebels);
        activate(test, core);
        activate(test, nativeAlly);
        activate(test, captureAlly);

        test.assertTrue(CoreRelations.allies(core, nativeAlly) && !CoreRelations.allies(core, captureAlly),
                "Fixture factions started with the wrong relationships");
        test.assertTrue(!CoreOverride.tryActivate(core, originalCommander)
                && !CoreOverride.tryActivate(core, excluded), "A configured owner or whitelisted player could override a friendly core");
        test.assertTrue(CoreOverride.status(core, captor).state() == CoreOverride.State.AVAILABLE
                && CoreOverride.tryActivate(core, captor), "A hostile survival player could not override a core with an organization owner");
        var lease = CoreOverride.active(core);
        test.assertTrue(lease != null && captor.getUUID().equals(lease.player()) && rebels.equals(lease.faction())
                && empire.equals(core.relations().faction()), "Override did not keep temporary and permanent factions separate");
        test.assertTrue(CoreRelations.allies(core, captureAlly) && CoreRelations.allies(captureAlly, core)
                && !CoreRelations.allies(core, nativeAlly), "Temporary allegiance did not take effect in both directions");
        test.assertTrue(!CoreRelations.targetAllowed(level, core.creatureId(), captor)
                && !CoreRelations.targetAllowed(level, core.creatureId(), teammate)
                && !CoreRelations.targetAllowed(level, core.creatureId(), excluded)
                && CoreRelations.targetAllowed(level, core.creatureId(), challenger), "Temporary friend and original whitelist filtering diverged");
        test.assertTrue(!CoreOverride.tryActivate(core, challenger) && !CoreOverride.tryActivate(core, captor),
                "An active override could be stolen or renewed");

        var capturedCore = core;
        test.runAfterDelay(4, () -> {
            captor.setItemInHand(InteractionHand.MAIN_HAND, SableLife.COMMAND_WAND.get().getDefaultInstance());
            aim(captor, capturedCore, capturedCore.getBlockPos());
            var hit = CommandWandItem.pickBlock(captor, captor.blockInteractionRange() + 1);
            test.assertTrue(hit.getBlockPos().equals(capturedCore.getBlockPos()) && captor.canInteractWithBlock(hit.getBlockPos(), 1),
                    "Wand fixture missed the freshly assembled core or could not reach it: " + hit.getBlockPos());
            test.assertTrue(CommandWandItem.handle(captor, new CommandWandItem.Input(CommandWandItem.Operation.BIND, 0)),
                    "An active captor could not bind a temporary command wand");
            test.assertTrue(!CommandWandItem.handle(captor, new CommandWandItem.Input(CommandWandItem.Operation.DESTINATION, 0))
                    && !capturedCore.canAccessEditor(captor), "A temporary binding leaked movement or core editing authority");
            aim(captor, nativeAlly, nativeAlly.getBlockPos().east());
            test.assertTrue(CommandWandItem.handle(captor, new CommandWandItem.Input(CommandWandItem.Operation.ENTITY, 0))
                    && nativeAlly.creatureId().equals(capturedCore.modules().commandTarget().weaponTarget(level)),
                    "A temporary wand could not designate a hostile assembled core");
        });
        test.runAfterDelay(22, () -> {
            test.assertTrue(CoreOverride.active(capturedCore) == null
                    && CoreRelations.allies(capturedCore, nativeAlly)
                    && !CoreRelations.allies(capturedCore, captureAlly)
                    && capturedCore.modules().commandTarget().current(level) == null
                    && !CommandWandItem.handle(captor, new CommandWandItem.Input(CommandWandItem.Operation.ENTITY, 0))
                    && CoreRelations.targetAllowed(level, capturedCore.creatureId(), captor),
                    "Lease expiry left temporary allegiance, personal protection, or command authority active");
            test.assertTrue(CoreOverride.status(capturedCore, captor).state() == CoreOverride.State.COOLDOWN
                    && CoreOverride.status(capturedCore, challenger).state() == CoreOverride.State.COOLDOWN
                    && !CoreOverride.tryActivate(capturedCore, challenger), "A second player bypassed the shared cooldown");
        });
        test.runAfterDelay(62, () -> {
            placeNear(challenger, capturedCore);
            test.assertTrue(CoreOverride.status(capturedCore, challenger).state() == CoreOverride.State.AVAILABLE
                    && CoreOverride.tryActivate(capturedCore, challenger), "Shared cooldown did not expire");
            var soloLease = CoreOverride.active(capturedCore);
            test.assertTrue(soloLease != null && soloLease.faction() == null
                    && CoreRelations.allies(capturedCore, nativeAlly)
                    && !CoreRelations.targetAllowed(level, capturedCore.creatureId(), challenger),
                    "A factionless player did not get personal protection or the core lost its faction");
            var previousIdentity = capturedCore.creatureId();
            test.assertTrue(capturedCore.resetForCreative(author) && CoreOverride.active(capturedCore) == null
                    && !previousIdentity.equals(capturedCore.creatureId()), "Releasing life left its old lease or identity active");
            activate(test, capturedCore);
            test.assertTrue(CoreOverride.status(capturedCore, challenger).state() == CoreOverride.State.COOLDOWN,
                    "Reactivating the same physical core bypassed its cooldown");
            factions.delete(captor, rebels);
            factions.delete(originalCommander, empire);
            test.succeed();
        });
    }

    @GameTest(template = "combat", batch = "core_override_item", timeoutTicks = 115)
    public static void HeldToolChargesFromBodyBlockAndStopsOnReleaseOrDamage(GameTestHelper test) {
        var level = test.getLevel();
        var author = TestActors.creative(level);
        var dormant = place(test, SableLife.HEART.get(), 3);
        placeNear(author, dormant);
        dormant.wireless().channel(dormant.wireless().add()).set(6, 3);
        test.assertTrue(dormant.editCore(author, "overrideEnabled", 1, "")
                && dormant.editCore(author, "overrideCharge", 1, "")
                && dormant.editCore(author, CoreOverrideSettings.OUTPUT_CHANNEL, 1, ""),
                "Could not configure the held tool fixture");
        var core = assemble(test, dormant);
        activate(test, core);
        var fixture = itemActor(test);
        var actor = fixture.player();
        var bodyBlock = core.getBlockPos().east();
        aim(actor, core, bodyBlock);
        actor.setItemInHand(InteractionHand.MAIN_HAND, SableLife.OVERRIDE_TOOL.get().getDefaultInstance());
        test.onEachTick(() -> {
            actor.tick();
            actor.doTick();
        });

        // Let the normal 60 invulnerable spawn ticks elapse before an actual mob hit.
        test.runAfterDelay(63, () -> {
            aim(actor, core, bodyBlock);
            var hit = CommandWandItem.pickBlock(actor, actor.blockInteractionRange());
            test.assertTrue(hit.getBlockPos().equals(bodyBlock), "Fixture ray did not strike the non-core body block");
            startHeldTool(test, actor);
            actor.releaseUsingItem();
            test.assertTrue(!actor.isUsingItem() && CoreOverride.status(core, actor).state() == CoreOverride.State.AVAILABLE
                            && core.wireless().output(0) == 0,
                    "Early release kept charging, consumed the core's cooldown or emitted an output");

            startHeldTool(test, actor);
            var attacker = EntityType.ZOMBIE.create(level);
            var priorHealth = actor.getHealth();
            test.assertTrue(actor.hurt(level.damageSources().mobAttack(attacker), 2) && actor.getHealth() < priorHealth,
                    "The damage fixture did not apply an actual mob hit");
            test.assertTrue(!actor.isUsingItem() && CoreOverride.status(core, actor).state() == CoreOverride.State.AVAILABLE
                            && core.wireless().output(0) == 0,
                    "A successful mob hit did not cancel charging, consumed the cooldown or emitted an output");

            actor.setDeltaMovement(Vec3.ZERO);
            aim(actor, core, bodyBlock);
            sendStart(test, actor);
            test.assertTrue(actor.isUsingItem(), "The normal client request did not start charging");
            // Once the tool has a lock, facing away should not select another target or end the hold.
            actor.setYRot(90);
            test.runAfterDelay(10, () -> test.assertTrue(actor.isUsingItem() && CoreOverride.active(core) == null
                            && fixture.huds().stream().anyMatch(hud -> hud.phase() == OverrideToolItem.Phase.CHARGING
                            && hud.elapsedTicks() > 0 && hud.chargeTicks() == 20),
                    "Charge fired before the configured interval or lost its original aim"));
            test.runAfterDelay(22, () -> {
                var lease = CoreOverride.active(core);
                test.assertTrue(lease != null && actor.getUUID().equals(lease.player()) && !actor.isUsingItem()
                                && core.wireless().output(0) == 15,
                        "A full held charge did not automatically override the selected core and emit its success pulse");
                fixture.channel().finishAndReleaseAll();
                test.succeed();
            });
        });
    }

    @GameTest(template = "combat", batch = "core_override_addon_weapon", timeoutTicks = 55)
    public static void AddonWeaponSharesHeldOverrideRulesWithoutDefaultHud(GameTestHelper test) {
        var level = test.getLevel();
        var author = TestActors.creative(level);
        var dormant = place(test, SableLife.HEART.get(), 3);
        placeNear(author, dormant);
        dormant.wireless().channel(dormant.wireless().add()).set(6, 3);
        test.assertTrue(dormant.editCore(author, CoreOverrideSettings.ENABLED, 1, "")
                        && dormant.editCore(author, CoreOverrideSettings.CHARGE, 1, "")
                        && dormant.editCore(author, CoreOverrideSettings.OUTPUT_CHANNEL, 1, ""),
                "Could not configure the add-on weapon fixture");
        var core = assemble(test, dormant);
        activate(test, core);
        var limb = core.getBlockPos().east();
        var fixture = itemActor(test);
        var player = fixture.player();
        var weapon = CUSTOM_OVERRIDE_WEAPON.get();
        var builtIn = SableLife.OVERRIDE_TOOL.get();
        var inventory = player.getInventory();
        test.assertTrue(!weapon.showsDefaultOverrideHud(weapon.getDefaultInstance())
                        && builtIn.showsDefaultOverrideHud(builtIn.getDefaultInstance()),
                "A custom HUD opt-out changed the built-in HUD default");
        test.onEachTick(() -> {
            player.tick();
            player.doTick();
        });

        test.runAfterDelay(5, () -> {
            aim(player, core, limb);
            inventory.selected = 0;
            inventory.setItem(0, Items.IRON_SWORD.getDefaultInstance());
            player.setItemInHand(InteractionHand.OFF_HAND, weapon.getDefaultInstance());
            sendStart(test, player);
            test.assertTrue(!player.isUsingItem() && fixture.huds().isEmpty(),
                    "Start packet enabled override with an ordinary main-hand item and add-on weapon only in offhand");

            inventory.setItem(0, weapon.getDefaultInstance());
            inventory.setItem(1, weapon.getDefaultInstance());
            pollHud(test, fixture, OverrideToolItem.Phase.AVAILABLE);
            startHeldTool(test, player);
            test.assertTrue(fixture.huds().getLast().phase() == OverrideToolItem.Phase.CHARGING,
                    "HUD opt-out incorrectly suppressed the authoritative charge snapshot");

            inventory.setItem(0, builtIn.getDefaultInstance());
            assertSwappedChargeCancelled(test, fixture, core);

            inventory.setItem(0, weapon.getDefaultInstance());
            sendStart(test, player);
            test.assertTrue(player.isUsingItem(), "Encoded request rejected the add-on weapon");
            inventory.selected = 1;
            assertSwappedChargeCancelled(test, fixture, core);

            sendStart(test, player);
            test.assertTrue(player.isUsingItem(), "Could not restart using the newly selected add-on weapon");
            inventory.selected = 2;
            assertSwappedChargeCancelled(test, fixture, core);

            inventory.selected = 1;
            sendStart(test, player);
            test.assertTrue(player.isUsingItem(), "Switch cancellation blocked a valid subsequent charge");
        });
        test.runAfterDelay(28, () -> {
            try {
                var lease = CoreOverride.active(core);
                test.assertTrue(lease != null && player.getUUID().equals(lease.player()) && !player.isUsingItem()
                                && core.wireless().output(0) == 15 && fixture.huds().getLast().phase() == OverrideToolItem.Phase.ACTIVE,
                        "Add-on weapon did not finish through the shared lease, output, and status path");
                test.succeed();
            } finally {
                fixture.channel().finishAndReleaseAll();
            }
        });
    }

    private static void assertSwappedChargeCancelled(GameTestHelper test, ItemActor fixture, HeartBlockEntity core) {
        OverrideToolItem.tick(new PlayerTickEvent.Post(fixture.player()));
        test.assertTrue(!fixture.player().isUsingItem() && fixture.huds().getLast().phase() == OverrideToolItem.Phase.HIDDEN
                        && CoreOverride.active(core) == null && core.wireless().output(0) == 0,
                "Replacing or stowing the add-on weapon retained the earlier charge");
    }

    @GameTest(template = "combat", batch = "core_override_hud_range", timeoutTicks = 45)
    public static void HeldHudSeesDistantBodyWithoutExtendingChargeRange(GameTestHelper test) {
        verifyArtifact(test);
        var level = test.getLevel();
        var author = TestActors.creative(level);
        // Keep the world-space sight line above the GameTest terrain, even beyond the fixture's plot.
        var dormant = place(test, SableLife.HEART.get(), test.absolutePos(new BlockPos(3, 42, 3)));
        placeNear(author, dormant);
        test.assertTrue(dormant.editCore(author, CoreOverrideSettings.ENABLED, 1, "")
                && dormant.editCore(author, CoreOverrideSettings.CHARGE, 3, "")
                && dormant.editCore(author, CoreOverrideSettings.DURATION, 18, ""), "Could not configure HUD range fixture");
        var core = assemble(test, dormant);
        activate(test, core);
        var bodyBlock = core.getBlockPos().east();
        var body = dev.ryanhcode.sable.Sable.HELPER.getContaining(level, bodyBlock);
        var fixture = itemActor(test);
        var actor = fixture.player();
        var tool = SableLife.OVERRIDE_TOOL.get().getDefaultInstance();
        actor.setItemInHand(InteractionHand.MAIN_HAND, tool);
        var initialPoint = SableBodyProbe.toWorld(level, bodyBlock.getCenter());
        for (int distance = 0; distance <= 72; distance += 8) {
            level.getChunkAt(BlockPos.containing(initialPoint.add(0, 0, distance)));
        }

        test.runAfterDelay(5, () -> {
            var point = SableBodyProbe.toWorld(level, bodyBlock.getCenter());
            var wall = BlockPos.containing(point.add(0, 0, 20));
            var previous = level.getBlockState(wall);
            try {
                aim(actor, core, bodyBlock, 40);
                var distant = pollHud(test, fixture, OverrideToolItem.Phase.AVAILABLE);
                test.assertTrue(distant.body().equals(body.getUniqueId()) && distant.seconds() == 18 && distant.chargeTicks() == 60,
                        "Distant HUD did not report the targeted body and authorized settings");

                var result = actor.gameMode.useItem(actor, level, tool, InteractionHand.MAIN_HAND);
                test.assertTrue(!result.consumesAction() && !actor.isUsingItem(), "Distant preview also extended direct item-use range");
                sendStart(test, actor);
                test.assertTrue(!actor.isUsingItem() && CoreOverride.active(core) == null,
                        "Distant preview let an encoded start request begin or apply an override");

                level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
                pollHud(test, fixture, OverrideToolItem.Phase.HIDDEN);
                level.setBlockAndUpdate(wall, previous);
                pollHud(test, fixture, OverrideToolItem.Phase.AVAILABLE);

                aim(actor, core, bodyBlock, 70);
                pollHud(test, fixture, OverrideToolItem.Phase.HIDDEN);
                aim(actor, core, bodyBlock, 40);
                pollHud(test, fixture, OverrideToolItem.Phase.AVAILABLE);

                actor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                actor.setItemInHand(InteractionHand.OFF_HAND, tool);
                pollHud(test, fixture, OverrideToolItem.Phase.HIDDEN);
                sendStart(test, actor);
                test.assertTrue(!actor.isUsingItem(), "An offhand tool let the encoded request start charging");
                actor.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                actor.setItemInHand(InteractionHand.MAIN_HAND, tool);
                pollHud(test, fixture, OverrideToolItem.Phase.AVAILABLE);
                actor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                pollHud(test, fixture, OverrideToolItem.Phase.HIDDEN);

                actor.setItemInHand(InteractionHand.MAIN_HAND, tool);
                aim(actor, core, bodyBlock);
                var near = pollHud(test, fixture, OverrideToolItem.Phase.AVAILABLE);
                test.assertTrue(near.equals(distant), "An identical core reported different conditions inside normal reach");
                sendStart(test, actor);
                test.assertTrue(actor.isUsingItem() && fixture.huds().getLast().phase() == OverrideToolItem.Phase.CHARGING,
                        "Approaching normal reach did not restore charging");
                actor.releaseUsingItem();
                test.assertTrue(!actor.isUsingItem() && CoreOverride.active(core) == null,
                        "Releasing the short charge changed the core's lease");
                test.succeed();
            } finally {
                level.setBlockAndUpdate(wall, previous);
                fixture.channel().finishAndReleaseAll();
            }
        });
    }

    @GameTest(template = "combat", batch = "core_override_hud_edges", timeoutTicks = 55)
    public static void HeldHudKeepsVisibleEdgesAndGapsWithoutRelaxingChargeAim(GameTestHelper test) {
        verifyArtifact(test);
        var level = test.getLevel();
        var author = TestActors.creative(level);
        // Keep the 64-block gap ray above assembled bodies left in adjacent test cells.
        var pos = test.absolutePos(new BlockPos(3, 142, 3));
        var dormant = place(test, SableLife.HEART.get(), pos);
        level.setBlockAndUpdate(pos.east(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(pos.east(2).below(), Blocks.STONE.defaultBlockState());
        var supports = List.of(pos.east(2), pos.above(), pos.above().east(), pos.above().east(2));
        for (var block : supports) level.setBlockAndUpdate(block, Blocks.IRON_BLOCK.defaultBlockState());
        placeNear(author, dormant);
        test.assertTrue(dormant.editCore(author, CoreOverrideSettings.ENABLED, 1, ""), "Could not configure HUD edge fixture");
        var pieces = new ArrayList<>(supports);
        pieces.add(pos);
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, pieces,
                new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 2, pos.getY() + 1, pos.getZ()));
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        activate(test, core);

        var gap = core.getBlockPos().east();
        var fixture = itemActor(test);
        var actor = fixture.player();
        var tool = SableLife.OVERRIDE_TOOL.get().getDefaultInstance();
        actor.setItemInHand(InteractionHand.MAIN_HAND, tool);
        var initialPoint = SableBodyProbe.toWorld(level, gap.getCenter());
        for (int distance = 0; distance <= 48; distance += 8) {
            level.getChunkAt(BlockPos.containing(initialPoint.add(0, 0, distance)));
        }

        test.runAfterDelay(5, () -> {
            var aboveLip = SableBodyProbe.toWorld(level, gap.getCenter()).add(0, 1.75, 0);
            aimAt(actor, aboveLip, 40);
            test.assertTrue(CommandWandItem.pickLoadedBlock(actor, OverrideToolItem.PREVIEW_RANGE).getType() == HitResult.Type.MISS,
                    "Above-lip reticle directly hit a block; the fixture did not exercise tolerant acquisition");
            var hud = pollHud(test, fixture, OverrideToolItem.Phase.AVAILABLE);
            test.assertTrue(hud.body().equals(body.getUniqueId()), "Tolerant acquisition selected another body");
        });
        test.runAfterDelay(10, () -> {
            var rightSide = gap.east();
            aim(actor, core, rightSide, 40);
            test.assertTrue(CommandWandItem.pickLoadedBlock(actor, OverrideToolItem.PREVIEW_RANGE).getBlockPos().equals(rightSide),
                    "The solid reticle sample did not hit the side of the fixture");
            assertSameVisibleHud(test, fixture);
        });
        test.runAfterDelay(15, () -> {
            aim(actor, core, gap, 3);
            test.assertTrue(actor.blockInteractionRange() >= 3
                            && CommandWandItem.pickBlock(actor, actor.blockInteractionRange()).getType() == HitResult.Type.MISS,
                    "The gap fixture did not miss the structure from inside normal charge range");
            assertSameVisibleHud(test, fixture);
            var result = actor.gameMode.useItem(actor, level, tool, InteractionHand.MAIN_HAND);
            test.assertTrue(!result.consumesAction() && !actor.isUsingItem(), "Gap tolerance bypassed direct item charge aim");
            sendStart(test, actor);
            test.assertTrue(!actor.isUsingItem() && CoreOverride.active(core) == null,
                    "Gap tolerance bypassed strict aim for the encoded charge request");
        });
        test.runAfterDelay(20, () -> {
            placeNear(author, core);
            test.assertTrue(core.editCore(author, CoreOverrideSettings.DURATION, 23, ""),
                    "Could not edit duration while the operator's view stayed fixed");
            test.assertTrue(pollHud(test, fixture, OverrideToolItem.Phase.AVAILABLE).seconds() == 23,
                    "A stationary gap view did not receive the changed status");
        });
        test.runAfterDelay(25, () -> assertSameVisibleHud(test, fixture));
        test.runAfterDelay(30, () -> {
            actor.setYRot(0);
            actor.setYHeadRot(0);
            pollHud(test, fixture, OverrideToolItem.Phase.HIDDEN);
        });
        test.runAfterDelay(35, () -> {
            aim(actor, core, gap, 3);
            var direct = CommandWandItem.pickLoadedBlock(actor, OverrideToolItem.PREVIEW_RANGE);
            test.assertTrue(direct.getType() == HitResult.Type.MISS, "Gap ray hit " + direct.getBlockPos()
                    + " at " + SableBodyProbe.toWorld(level, direct.getLocation()) + " from " + actor.getEyePosition()
                    + ", expected body " + body.getUniqueId());
            test.assertTrue(pollHud(test, fixture, OverrideToolItem.Phase.AVAILABLE).seconds() == 23,
                    "Reacquisition reverted the updated status");
        });
        test.runAfterDelay(40, () -> {
            try {
                SubLevelContainer.getContainer(level).removeSubLevel(body, SubLevelRemovalReason.REMOVED);
                test.assertTrue(body.isRemoved(), "Could not remove the target body");
                pollHud(test, fixture, OverrideToolItem.Phase.HIDDEN);
                test.succeed();
            } finally {
                fixture.channel().finishAndReleaseAll();
            }
        });
    }

    @GameTest(template = "combat", batch = "core_override_hud_joint")
    public static void HeldHudKeepsCoreIdentityAcrossNativeLinkedParts(GameTestHelper test) throws ReflectiveOperationException {
        verifyArtifact(test);
        if (!ModList.get().isLoaded("simulated")) {
            test.succeed();
            return;
        }
        var level = test.getLevel();
        var author = TestActors.creative(level);
        var origin = test.absolutePos(new BlockPos(4, 40, 4));
        var joint = origin.east();
        var tip = joint.above();
        var dormant = place(test, SableLife.HEART.get(), origin);
        var bearing = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("simulated", "swivel_bearing"));
        level.setBlockAndUpdate(joint, bearing.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        level.setBlockAndUpdate(tip, Blocks.IRON_BLOCK.defaultBlockState());
        placeNear(author, dormant);
        test.assertTrue(dormant.editCore(author, CoreOverrideSettings.ENABLED, 1, ""), "Could not enable override for the connected core");
        var body = SubLevelAssemblyHelper.assembleBlocks(level, origin, List.of(origin, joint, tip),
                new BoundingBox3i(origin.getX(), origin.getY(), origin.getZ(), tip.getX(), tip.getY(), tip.getZ()));
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        var controller = level.getBlockEntity(core.getBlockPos().east());
        controller.getClass().getMethod("assemble").invoke(controller);
        var arm = ((BlockEntitySubLevelActor) controller).sable$getConnectionDependencies().iterator().next();
        test.assertTrue(SubLevelHelper.getConnectedChain(body).contains(arm), "Native bearing did not connect the child body");
        var center = arm.getPlot().getCenterBlock();
        var armBlock = level.getBlockState(center).is(Blocks.IRON_BLOCK) ? center : center.above();
        test.assertTrue(level.getBlockState(armBlock).is(Blocks.IRON_BLOCK), "Native bearing did not assemble the arm block");
        activate(test, core);

        var fixture = itemActor(test);
        var actor = fixture.player();
        actor.setItemInHand(InteractionHand.MAIN_HAND, SableLife.OVERRIDE_TOOL.get().getDefaultInstance());
        test.runAfterDelay(5, () -> {
            var armPoint = arm.logicalPose().transformPosition(armBlock.getCenter());
            actor.setPos(armPoint.add(0, 8 - actor.getEyeHeight(), 0));
            actor.setXRot(90);
            level.getChunkAt(BlockPos.containing(armPoint));
            var picked = CommandWandItem.pickLoadedBlock(actor, OverrideToolItem.PREVIEW_RANGE);
            test.assertTrue(picked.getType() == HitResult.Type.BLOCK && picked.getBlockPos().equals(armBlock),
                    "Initial reticle expected child " + armBlock + " at " + armPoint + " but picked "
                            + picked.getType() + " " + picked.getBlockPos());
            var hud = pollHud(test, fixture, OverrideToolItem.Phase.AVAILABLE);
            test.assertTrue(hud.body().equals(body.getUniqueId()), "A child hit sent the child UUID instead of the core UUID");
        });
        test.runAfterDelay(10, () -> {
            try {
                aim(actor, core, core.getBlockPos(), 8);
                level.getChunkAt(actor.blockPosition());
                test.assertTrue(CommandWandItem.pickLoadedBlock(actor, OverrideToolItem.PREVIEW_RANGE).getBlockPos().equals(core.getBlockPos()),
                        "Second reticle did not hit the core body");
                assertSameVisibleHud(test, fixture);
                test.succeed();
            } finally {
                fixture.channel().finishAndReleaseAll();
            }
        });
    }

    @GameTest(template = "combat", batch = "core_override_denial")
    public static void HeldHudExplainsOwnerAndFactionDenials(GameTestHelper test) {
        var level = test.getLevel();
        var author = TestActors.creative(level);
        var dormant = place(test, SableLife.HEART.get(), test.absolutePos(new BlockPos(3, 42, 3)));
        placeNear(author, dormant);
        test.assertTrue(dormant.editCore(author, CoreOverrideSettings.ENABLED, 1, ""), "Could not enable override");
        var core = assemble(test, dormant);
        activate(test, core);

        var fixture = itemActor(test);
        var actor = fixture.player();
        actor.setItemInHand(InteractionHand.MAIN_HAND, SableLife.OVERRIDE_TOOL.get().getDefaultInstance());
        test.runAfterDelay(5, () -> {
            try {
                aimAtBody(test, actor, core);
                core.relations().ownerName(actor.getGameProfile().getName());
                assertDenied(test, fixture, CoreOverride.BlockReason.OWNER);
                test.assertTrue(!CoreOverride.tryActivate(core, actor), "The owner could override through the API");

                core.relations().ownerName("");
                var factions = FactionRegistry.get(level.getServer());
                var faction = factions.create(actor, "HUD " + core.creatureId().toString().substring(0, 8));
                test.assertTrue(faction != null, "Could not create the shared faction");
                core.relations().faction(faction);
                assertDenied(test, fixture, CoreOverride.BlockReason.SAME_FACTION);
                sendStart(test, actor);
                test.assertTrue(!actor.isUsingItem() && CoreOverride.active(core) == null,
                        "Holding Use bypassed the shared faction restriction");

                core.relations().faction(null);
                core.relations().exclude(actor.getGameProfile().getName());
                assertDenied(test, fixture, CoreOverride.BlockReason.WHITELIST);
                test.succeed();
            } finally {
                fixture.channel().finishAndReleaseAll();
            }
        });
    }

    @GameTest(template = "combat", batch = "core_override_protected_charge")
    public static void ProtectedTriggerCancelsChargeAndShowsReason(GameTestHelper test) {
        var level = test.getLevel();
        var author = TestActors.creative(level);
        var dormant = place(test, SableLife.HEART.get(), test.absolutePos(new BlockPos(3, 42, 3)));
        placeNear(author, dormant);
        dormant.wireless().channel(dormant.wireless().add()).set(6, 3);
        test.assertTrue(dormant.editCore(author, CoreOverrideSettings.ENABLED, 1, ""), "Could not enable override");
        var core = assemble(test, dormant);
        var guard = core.modules().add("hover_anchor");
        guard.anchors(List.of(dev.sablelife.module.ModuleAnchor.create(core, core.getBlockPos(), Direction.UP)));
        guard.edit("trigger", 2, "");
        guard.edit("channel", 1, "");
        placeNear(author, core);
        test.assertTrue(core.editCore(author, CoreOverrideSettings.PROTECT_MODULE, 1, guard.id().toString()),
                "Could not configure the protected module");
        activate(test, core);

        var fixture = itemActor(test);
        var actor = fixture.player();
        actor.setItemInHand(InteractionHand.MAIN_HAND, SableLife.OVERRIDE_TOOL.get().getDefaultInstance());
        test.runAfterDelay(5, () -> {
            try {
                aimAtBody(test, actor, core);
                startHeldTool(test, actor);
                core.wireless().programOutputs("override_guard_test", Map.of(0, 15));
                test.assertTrue(core.overrideProtectionActive() && !CoreOverride.tryActivate(core, actor),
                        "A powered protected module did not deny the server-side override");
                var tool = (OverrideToolItem) actor.getMainHandItem().getItem();
                tool.onUseTick(level, actor, actor.getMainHandItem(), actor.getUseItemRemainingTicks());
                test.assertTrue(!actor.isUsingItem() && CoreOverride.active(core) == null,
                        "Triggering the protected module did not cancel the held charge");
                test.assertTrue(fixture.huds().getLast().phase() == OverrideToolItem.Phase.UNAVAILABLE
                                && fixture.huds().getLast().name().equals(CoreOverride.BlockReason.MODULE_ACTIVE.code()),
                        "The cancelled charge did not send the protection reason");

                core.wireless().programOutputs("override_guard_test", Map.of());
                pollHud(test, fixture, OverrideToolItem.Phase.AVAILABLE);
                test.assertTrue(CoreOverride.tryActivate(core, actor), "Protection remained active after the channel switched off");
                core.wireless().programOutputs("override_guard_test", Map.of(0, 15));
                test.assertTrue(core.overrideProtectionActive() && CoreOverride.status(core, actor).state() == CoreOverride.State.ACTIVE,
                        "Protection masked an already active override");
                test.succeed();
            } finally {
                fixture.channel().finishAndReleaseAll();
            }
        });
    }

    private static void aimAtBody(GameTestHelper test, ServerPlayer actor, HeartBlockEntity core) {
        var block = core.getBlockPos().east();
        aim(actor, core, block);
        test.getLevel().getChunkAt(actor.blockPosition());
        var hit = CommandWandItem.pickBlock(actor, actor.blockInteractionRange());
        test.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(block),
                "Fixture ray expected " + block + " but got " + hit.getType() + " at " + hit.getBlockPos());
    }

    private static void assertDenied(GameTestHelper test, ItemActor fixture, CoreOverride.BlockReason reason) {
        var hud = pollHud(test, fixture, OverrideToolItem.Phase.UNAVAILABLE);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess());
        try {
            OverrideToolItem.Hud.CODEC.encode(buffer, hud);
            var decoded = OverrideToolItem.Hud.CODEC.decode(buffer);
            test.assertTrue(decoded.equals(hud) && buffer.readableBytes() == 0 && decoded.name().equals(reason.code()),
                    "The HUD did not receive the denial reason " + reason);
        } finally {
            buffer.release();
        }
    }

    private static void assertSameVisibleHud(GameTestHelper test, ItemActor fixture) {
        int before = fixture.huds().size();
        OverrideToolItem.tick(new PlayerTickEvent.Post(fixture.player()));
        test.assertTrue(fixture.huds().size() == before
                        && fixture.huds().getLast().phase() == OverrideToolItem.Phase.AVAILABLE,
                "The same core sent a clear or replacement after the reticle moved");
    }

    private static OverrideToolItem.Hud pollHud(GameTestHelper test, ItemActor fixture, OverrideToolItem.Phase expected) {
        var player = fixture.player();
        player.tickCount = player.tickCount + Math.floorMod(-player.tickCount, 5);
        int before = fixture.huds().size();
        OverrideToolItem.tick(new PlayerTickEvent.Post(player));
        test.assertTrue(fixture.huds().size() == before + 1, "Server did not send the expected HUD transition to " + expected);
        var hud = fixture.huds().getLast();
        test.assertTrue(hud.phase() == expected, "Expected override HUD " + expected + " but got " + hud.phase()
                + " at tick " + test.getTick() + " for " + hud.body() + " (" + hud.name() + ")");
        return hud;
    }

    private static HeartBlockEntity place(GameTestHelper test, Block block, int x) {
        return place(test, block, test.absolutePos(new BlockPos(x, 7, 3)));
    }

    private static HeartBlockEntity place(GameTestHelper test, Block block, BlockPos pos) {
        var level = test.getLevel();
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos.east().below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        level.setBlockAndUpdate(pos.east(), Blocks.IRON_BLOCK.defaultBlockState());
        return (HeartBlockEntity) level.getBlockEntity(pos);
    }

    private static HeartBlockEntity assemble(GameTestHelper test, HeartBlockEntity core) {
        var pos = core.getBlockPos();
        var bounds = new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY(), pos.getZ());
        var body = SubLevelAssemblyHelper.assembleBlocks(test.getLevel(), pos, List.of(pos, pos.east()), bounds);
        return (HeartBlockEntity) test.getLevel().getBlockEntity(body.getPlot().getCenterBlock());
    }

    private static void activate(GameTestHelper test, HeartBlockEntity core) {
        test.assertTrue(core.activateForRespawn(), "Fixture core did not activate");
        LoadedCoreIndex.observe(core);
    }

    private static ServerPlayer survival(GameTestHelper test, String name) {
        var player = FakePlayerFactory.get(test.getLevel(), new GameProfile(UUID.randomUUID(), name));
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private record ItemActor(ServerPlayer player, EmbeddedChannel channel, List<OverrideToolItem.Hud> huds) {}

    private static ItemActor itemActor(GameTestHelper test) {
        var level = test.getLevel();
        var profile = new GameProfile(UUID.randomUUID(), "OverrideToolUser");
        var player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        var received = new ArrayList<OverrideToolItem.Hud>();
        NetworkRegistry.configureMockConnection(connection);
        player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection,
                player, CommonListenerCookie.createInitial(profile, false)) {
            @Override
            public void send(Packet<?> packet) {
                if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof OverrideToolItem.Hud hud)
                    received.add(hud);
            }
        };
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        return new ItemActor(player, channel, received);
    }

    private static void aim(ServerPlayer player, HeartBlockEntity core, BlockPos block) {
        aim(player, core, block, 3);
    }

    private static void aim(ServerPlayer player, HeartBlockEntity core, BlockPos block, double distance) {
        aimAt(player, SableBodyProbe.toWorld(core.getLevel(), block.getCenter()), distance);
    }

    private static void aimAt(ServerPlayer player, Vec3 point, double distance) {
        player.setPos(point.add(0, -player.getEyeHeight(), distance));
        player.setXRot(0);
        player.setYRot(180);
        player.setYHeadRot(180);
    }

    private static void startHeldTool(GameTestHelper test, ServerPlayer player) {
        var result = player.gameMode.useItem(player, test.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
        test.assertTrue(result.consumesAction() && player.isUsingItem(), "Normal held-item use did not start charging");
    }

    private static void sendStart(GameTestHelper test, ServerPlayer player) {
        var start = new OverrideToolItem.Input(true);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess());
        try {
            OverrideToolItem.Input.CODEC.encode(buffer, start);
            var decoded = OverrideToolItem.Input.CODEC.decode(buffer);
            test.assertTrue(decoded.equals(start) && buffer.readableBytes() == 0, "Client charge request changed on the wire");
            OverrideToolItem.handle(player, decoded);
        } finally {
            buffer.release();
        }
    }

    private static void placeNear(ServerPlayer player, HeartBlockEntity core) {
        player.setPos(SableBodyProbe.toWorld(player.level(), core.getBlockPos().getCenter()).add(0, 0, 3));
    }

    private static boolean edit(GameTestHelper test, HeartSettingsMenu menu, ServerPlayer player, String key, double value) {
        var action = new ModuleNetworking.Action(menu.containerId, 0, new UUID(0, 0), "core", key, value, "");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(buffer, action);
            var decoded = ModuleNetworking.Action.CODEC.decode(buffer);
            test.assertTrue(decoded.equals(action) && buffer.readableBytes() == 0, "Override settings packet changed during codec round trip");
            return menu.action(player, decoded.key(), decoded.value(), decoded.text());
        } finally {
            buffer.release();
        }
    }

    private static void verifyArtifact(GameTestHelper test) {
        var expected = System.getProperty("sablelife.expectedReleaseJar");
        if (expected == null) return;
        for (var implementation : List.of(SableLife.class, CoreOverride.class, OverrideToolItem.class, CommandWandItem.class)) {
            var origin = implementation.getProtectionDomain().getCodeSource().getLocation();
            test.assertTrue(origin.toString().contains(expected), "Unexpected artifact for " + implementation.getSimpleName() + ": " + origin);
        }
        System.out.println("SABLELIFE_OVERRIDE_EXACT_ARTIFACT " + expected);
    }
}
