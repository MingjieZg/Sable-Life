package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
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
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@GameTestHolder("sablelife_override_tests")
@PrefixGameTestTemplate(false)
public final class CoreOverrideGameTests {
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
                && !settings.snapshot().getBoolean("overrideEnabled"), "Fresh core enabled override or hid its settings");

        test.assertTrue(edit(test, settings, creative, "overrideEnabled", 1)
                && edit(test, settings, creative, "overrideCharge", 8)
                && edit(test, settings, creative, "overrideDuration", 120)
                && edit(test, settings, creative, "overrideCooldown", 90), "Creative settings transaction rejected");
        test.assertTrue(!edit(test, settings, creative, "overrideDuration", 121)
                && !edit(test, settings, creative, "overrideCharge", Double.NaN)
                && !edit(test, settings, creative, "overrideCharge", 1.5)
                && !edit(test, settings, creative, "overrideEnabled", 2), "Malformed or out-of-bounds settings accepted");
        var expected = new CoreOverrideSettings(true, 8, 120, 90);
        test.assertTrue(core.overrideSettings().equals(expected)
                && settings.snapshot().getInt("overrideCharge") == 8, "Rejected action changed settings or the UI missed the update");

        var copy = place(test, SableLife.HEART.get(), 6);
        placeNear(creative, copy);
        test.assertTrue(copy.pasteConfiguration(creative, core.copyConfiguration())
                && copy.overrideSettings().equals(expected), "Configuration copy lost author settings");
        var restored = new HeartBlockEntity(core.getBlockPos(), core.getBlockState());
        restored.loadWithComponents(core.saveWithoutMetadata(test.getLevel().registryAccess()), test.getLevel().registryAccess());
        test.assertTrue(restored.overrideSettings().equals(expected), "World save lost author settings");
        oldSave.remove(CoreOverrideSettings.TAG);
        restored.loadWithComponents(oldSave, test.getLevel().registryAccess());
        test.assertTrue(restored.overrideSettings().equals(CoreOverrideSettings.DEFAULTS), "An old save did not restore opt-in defaults");

        var actor = survival(test, "OverrideTester");
        placeNear(actor, core);
        test.assertTrue(!edit(test, settings, actor, "overrideEnabled", 0)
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
        test.assertTrue(dormant.editCore(author, "overrideEnabled", 1, "")
                && dormant.editCore(author, "overrideCharge", 1, ""), "Could not configure the held tool fixture");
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
            test.assertTrue(!actor.isUsingItem() && CoreOverride.status(core, actor).state() == CoreOverride.State.AVAILABLE,
                    "Early release kept charging or consumed the core's cooldown");

            startHeldTool(test, actor);
            var attacker = EntityType.ZOMBIE.create(level);
            var priorHealth = actor.getHealth();
            test.assertTrue(actor.hurt(level.damageSources().mobAttack(attacker), 2) && actor.getHealth() < priorHealth,
                    "The damage fixture did not apply an actual mob hit");
            test.assertTrue(!actor.isUsingItem() && CoreOverride.status(core, actor).state() == CoreOverride.State.AVAILABLE,
                    "A successful mob hit did not cancel charging or wrongly consumed the core's cooldown");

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
                test.assertTrue(lease != null && actor.getUUID().equals(lease.player()) && !actor.isUsingItem(),
                        "A full held charge did not automatically override the selected core");
                fixture.channel().finishAndReleaseAll();
                test.succeed();
            });
        });
    }

    private static HeartBlockEntity place(GameTestHelper test, Block block, int x) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(x, 7, 3));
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
        var point = SableBodyProbe.toWorld(core.getLevel(), block.getCenter());
        player.setPos(point.add(0, -player.getEyeHeight(), 3));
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
