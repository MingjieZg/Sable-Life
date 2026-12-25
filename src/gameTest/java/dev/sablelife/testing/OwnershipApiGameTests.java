package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.api.core.*;
import dev.sablelife.attack.ModuleDamage;
import dev.sablelife.combat.OwnerPlayers;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.*;
import dev.sablelife.ownership.LoadedCoreIndex;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@GameTestHolder("sablelife_owner_tests")
@PrefixGameTestTemplate(false)
public final class OwnershipApiGameTests {
    private static final ResourceLocation REASON = ResourceLocation.fromNamespaceAndPath("example", "transfer");

    static HeartBlockEntity core(GameTestHelper h, int y) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, y, 4));
        level.setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(pos.east(), Blocks.IRON_BLOCK.defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos, pos.east()),
                new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX()+1, pos.getY(), pos.getZ()));
        var heart = (HeartBlockEntity)level.getBlockEntity(body.getPlot().getCenterBlock());
        heart.tryActivate(TestActors.creative(level));
        LoadedCoreIndex.observe(heart);
        h.assertTrue(heart.operational(), "Test body did not activate");
        return heart;
    }

    static void player(GameTestHelper h, HeartBlockEntity core, GameProfile profile,
                               Consumer<ServerPlayer> action) {
        var level = h.getLevel();
        var server = level.getServer();
        var players = server.getPlayerList();
        var player = new ServerPlayer(server, level, profile, ClientInformation.createDefault()) {
            @Override protected int getPermissionLevel() { return 0; }
        };
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        try {
            players.placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
            player.setGameMode(GameType.SURVIVAL);
            player.setPos(SableBodyProbe.toWorld(level, core.getBlockPos().getCenter()).add(0, 0, -2));
            action.accept(player);
        } finally {
            if (players.getPlayer(profile.getId()) == player) players.remove(player);
            channel.finishAndReleaseAll();
        }
    }

    @GameTest(template="combat", batch="owner_api_requests")
    public static void protectionPermissionsCancelAndReentry(GameTestHelper h) {
        var core = core(h, 40);
        var id = core.creatureId();
        var level = h.getLevel();
        player(h, core, new GameProfile(UUID.randomUUID(), "OwnerEditor"), actor ->
                player(h, core, new GameProfile(UUID.randomUUID(), "OwnerNew"), candidate -> {
            var empty = OwnershipApi.getOwner(level, id);
            h.assertTrue(OwnerIdentity.EMPTY.equals(empty) && OwnershipApi.getOwner(level, UUID.randomUUID()) == null,
                    "Missing core and unowned core were conflated");
            h.assertTrue(OwnershipApi.trySetOwner(level,id,empty,actor,candidate,true,REASON) == OwnershipResult.DENIED,
                    "Ordinary player gained editor authority");
            actor.setGameMode(GameType.CREATIVE);
            var near = actor.position();
            actor.setPos(near.add(40, 0, 0));
            h.assertTrue(OwnershipApi.trySetOwner(level,id,empty,actor,candidate,true,REASON) == OwnershipResult.DENIED,
                    "Remote edit accepted");
            actor.setPos(near);
            int[] counts = {0,0};
            Consumer<OwnerChangingEvent> before = event -> {
                if (!event.change().creatureId().equals(id)) return;
                int attempt = ++counts[0];
                if (attempt == 1) event.setCanceled(true);
                if (attempt == 2) candidate.setGameMode(GameType.SPECTATOR);
                h.assertTrue(OwnershipApi.tryClearOwner(level,id,empty,actor,REASON) == OwnershipResult.BUSY,
                        "Recursive write accepted during pre-event");
            };
            Consumer<OwnerChangedEvent> after = event -> {
                if (!event.change().creatureId().equals(id)) return;
                counts[1]++;
                var current = OwnershipApi.getOwner(level, id);
                h.assertTrue(current.equals(event.change().next()) && event.change().initiator().equals(actor.getUUID())
                        && event.change().source() == OwnerChange.Source.ADDON
                        && event.change().reason().equals(REASON), "Incorrect committed event");
                h.assertTrue(OwnershipApi.tryClearOwner(level,id,current,actor,REASON) == OwnershipResult.BUSY,
                        "Recursive write accepted during post-event");
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL,false,OwnerChangingEvent.class,before);
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL,false,OwnerChangedEvent.class,after);
            try {
                h.assertTrue(OwnershipApi.trySetOwner(level,id,empty,actor,candidate,false,REASON) == OwnershipResult.CANCELLED
                        && !core.relations().owner().present() && counts[1] == 0, "Cancelled change committed");
                h.assertTrue(OwnershipApi.trySetOwner(level,id,empty,actor,candidate,false,REASON) == OwnershipResult.NO_PLAYER
                        && !core.relations().owner().present() && counts[1] == 0, "Candidate was not rechecked");
                candidate.setGameMode(GameType.SURVIVAL);
                h.assertTrue(OwnershipApi.trySetOwner(level,id,empty,actor,candidate,false,REASON).success(),
                        "Valid change rejected");
                var current = OwnershipApi.getOwner(level,id);
                h.assertTrue(candidate.getUUID().equals(current.uuid()) && core.relations().isOwner(candidate)
                        && !core.canAccessEditor(candidate), "Follow relation transferred edit rights");
                h.assertTrue(OwnershipApi.trySetOwner(level,id,empty,actor,actor,true,REASON) == OwnershipResult.STALE
                        && OwnershipApi.trySetOwner(level,id,current,actor,actor,false,REASON) == OwnershipResult.ALREADY_OWNED
                        && OwnershipApi.trySetOwner(level,id,current,actor,candidate,false,REASON) == OwnershipResult.UNCHANGED
                        && counts[0] == 3 && counts[1] == 1, "Stale or repeated transfer emitted an event");
                h.assertTrue(OwnershipApi.tryClearOwner(level,id,current,actor,REASON).success()
                        && counts[1] == 2 && !core.relations().owner().present(), "Clear did not commit exactly once");
            } finally {
                NeoForge.EVENT_BUS.unregister(before);
                NeoForge.EVENT_BUS.unregister(after);
            }
            if (Boolean.getBoolean("sablelife.expectOwnershipAddon")) {
                var dispatcher = level.getServer().getCommands().getDispatcher();
                try {
                    var command = "ownership_demo " + id;
                    h.assertTrue(dispatcher.execute(command, candidate.createCommandSourceStack()) == 0,
                            "Demo bypassed edit permission");
                    h.assertTrue(dispatcher.execute(command, actor.createCommandSourceStack()) == 1
                            && core.relations().isOwner(actor)
                            && dispatcher.execute(command, actor.createCommandSourceStack()) == 0,
                            "Demo transfer or repeated request failed");
                    System.out.println("OWNERSHIP_ADDON_PASS denied, assigned, duplicate rejected");
                } catch (com.mojang.brigadier.exceptions.CommandSyntaxException badAddon) {
                    throw new AssertionError("Demo not loaded", badAddon);
                }
            }
        }));
        h.succeed();
    }

    @GameTest(template="combat", batch="owner_api_legacy")
    public static void legacyNameRebindAndProjectileProtection(GameTestHelper h) {
        var core = core(h, 40);
        var level = h.getLevel();
        var id = UUID.randomUUID();
        var legacy = new CompoundTag();
        legacy.putString("OwnerName", "  OwnerLegacy  ");
        core.relations().load(legacy);
        h.assertTrue(core.relations().owner().present() && !core.relations().owner().resolved(), "Guessed UUID");
        var arrow = new Arrow(EntityType.ARROW,level);
        player(h, core, new GameProfile(id, "OwnerLegacy"), player -> {
            h.assertTrue(id.equals(core.relations().ownerUuid()) && core.relations().isOwner(player), "No legacy binding");
            ModuleDamage.nameProjectile(arrow, core);
        });
        var saved = core.saveWithoutMetadata(level.registryAccess());
        core.loadWithComponents(saved,level.registryAccess());
        LoadedCoreIndex.observe(core);
        h.assertTrue(id.equals(core.relations().ownerUuid()), "UUID missing after reload");
        player(h, core, new GameProfile(id, "OwnerRename"), player -> {
            h.assertTrue(core.relations().isOwner(player) && core.relations().ownerName().equals("OwnerRename")
                    && OwnerPlayers.protectedFromProjectile(player,arrow), "Name change broke protection");
        });
        player(h, core, new GameProfile(UUID.randomUUID(), "OwnerLegacy"), impostor -> {
            h.assertTrue(!core.relations().isOwner(impostor) && !OwnerPlayers.protectedFromProjectile(impostor,arrow),
                    "A recycled name inherited old rights");
        });
        var restored = new CoreRelations();
        restored.load(core.relations().save());
        h.assertTrue(id.equals(restored.ownerUuid()) && restored.ownerName().equals("OwnerRename"),
                "Second save lost renamed identity");
        h.assertTrue(restored.ownerName("ownerrename") && id.equals(restored.ownerUuid()),
                "Case-only legacy edit unbound the UUID");
        legacy.putString("OwnerName", "Legacy custom owner");
        restored.load(legacy);
        h.assertTrue(restored.save().getString("OwnerName").equals("Legacy custom owner")
                && !restored.owner().resolved(), "Unresolved custom name was discarded or guessed");
        h.succeed();
    }

    @GameTest(template="combat", batch="owner_api_damage")
    public static void actualDamageOwnerAndFactionSnapshot(GameTestHelper h) {
        var level = h.getLevel();
        var registry = FactionRegistry.get(level.getServer());
        var core = core(h, 40);
        player(h, core, new GameProfile(UUID.randomUUID(), "DamageNear"), near ->
                player(h, core, new GameProfile(UUID.randomUUID(), "DamageArcher"), archer -> {
            archer.setPos(near.position().add(0, 0, -3));
            String suffix = UUID.randomUUID().toString().substring(0,8);
            UUID group = registry.create(near, "Team"+suffix);
            h.assertTrue(group != null && registry.joinPlayer(archer,group), "Cannot create shared test faction");
            UUID other = null;
            try {
                var m = core.modules().add("change_owner");
                h.assertTrue(m.edit("ownerSource",2,"") && m.edit("ownerFaction",2,"")
                        && m.edit("trigger",1,""), "Cannot configure damage ownership");
                core.relations().faction(FactionRegistry.WILDS);
                core.modules().changed();
                var arrow = new Arrow(EntityType.ARROW,level);
                arrow.setOwner(archer);
                h.assertTrue(core.modules().damageBoxes.bodyDamage(core, arrow, core.getBlockPos(),5,false,false,true),
                        "Body projectile damage did not apply before first tick");
                core.modules().tick(core);
                h.assertTrue(!core.relations().targetDamagePriority() && !core.relations().owner().present(),
                        "Authoring damage ownership changed priority or assigned a premature owner");
                var creatureArrow = new Arrow(EntityType.ARROW,level);
                creatureArrow.setOwner(near);
                creatureArrow.getPersistentData().putUUID("SableLifeAttackOwner", UUID.randomUUID());
                h.assertTrue(core.damageFromHit(null,6,near,level.damageSources().playerAttack(near),null)
                        && core.damageFromHit(null,5,near,level.damageSources().arrow(creatureArrow,near),null)
                        && core.damageFromHit(null,4,archer,level.damageSources().playerAttack(archer),null),
                        "Test damage not applied");
                h.assertTrue(core.recentDamage(archer.getUUID(),level.getGameTime()) == 0
                        && m.edit("trigger",0,""), "Ownership tracking altered hostile priority");
                var commits = new java.util.ArrayList<OwnerChange>();
                Consumer<OwnerChangedEvent> listener = e -> {
                    if (core.creatureId().equals(e.change().creatureId())) commits.add(e.change());
                };
                NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL,false,OwnerChangedEvent.class,listener);
                try {
                    core.modules().tick(core);
                    core.modules().tick(core);
                } finally {
                    NeoForge.EVENT_BUS.unregister(listener);
                }
                h.assertTrue(commits.size() == 1 && commits.getFirst().source() == OwnerChange.Source.DAMAGE
                        && commits.getFirst().initiator() == null && m.id().equals(commits.getFirst().moduleId())
                        && group.equals(commits.getFirst().nextFaction()) && m.ownershipUsed()
                        && core.relations().isOwner(archer) && !core.relations().isOwner(near)
                        && OwnershipService.allied(core,archer,false), "Damage signal picked wrong player or repeated");
                h.assertTrue(registry.removeMember(archer,group,archer.getUUID())
                        && !OwnershipService.allied(core,archer,true) && group.equals(core.relations().faction()),
                        "Leaving membership modified snapshot");
                other = registry.create(archer,"Squad"+suffix);
                h.assertTrue(other != null && !OwnershipService.allied(core,archer,true)
                        && registry.requestAlliance(archer, other, group)
                        && registry.acceptAlliance(near, group, other)
                        && OwnershipService.allied(core,archer,true)
                        && !OwnershipService.allied(core,archer,false)
                        && registry.endAlliance(archer, other, group)
                        && !OwnershipService.allied(core,archer,true)
                        && group.equals(core.relations().faction()) && core.relations().isOwner(archer),
                        "Membership and bilateral alliance permissions were conflated");
            } finally {
                if (other != null) registry.delete(archer,other);
                registry.delete(near,group);
            }
        }));
        h.succeed();
    }

    @GameTest(template="combat", batch="owner_api_ambiguous")
    public static void multipleMembershipsAndExplicitRemoval(GameTestHelper h) {
        var registry = FactionRegistry.get(h.getLevel().getServer());
        var core = core(h, 40);
        player(h, core, new GameProfile(UUID.randomUUID(), "OwnerTwo"), actor ->
                player(h, core, new GameProfile(UUID.randomUUID(), "OwnerOther"), other -> {
            String suffix = UUID.randomUUID().toString().substring(0,8);
            UUID a = registry.create(actor, "First"+suffix);
            UUID b = registry.create(other, "Second"+suffix);
            h.assertTrue(a != null && b != null && registry.joinPlayer(actor,b), "Cannot create ambiguous memberships");
            try {
                other.setPos(other.position().add(0,0,-20));
                core.relations().faction(a);
                var m = core.modules().add("change_owner");
                h.assertTrue(m.edit("trigger",0,"") && m.edit("ownerFaction",2,""), "Cannot set inheritance");
                core.modules().changed();
                core.modules().tick(core);
                h.assertTrue(!m.ownershipUsed() && !core.relations().owner().present() && a.equals(core.relations().faction()),
                        "Picked a faction from multiple memberships");
                var clear = core.modules().add("change_owner");
                h.assertTrue(clear.edit("trigger",0,"") && clear.edit("ownerFaction",1,""), "Cannot set faction removal");
                core.modules().changed();
                core.modules().tick(core);
                h.assertTrue(clear.ownershipUsed() && core.relations().isOwner(actor) && core.relations().faction()==null
                        && registry.member(a, actor.getUUID()) && registry.member(b, actor.getUUID()),
                        "Faction removal modified player memberships or failed to assign owner");
            } finally {
                registry.delete(actor,a);
                registry.delete(other,b);
            }
        }));
        h.succeed();
    }

    @GameTest(template="combat", batch="owner_api_factions")
    public static void atomicFactionInheritance(GameTestHelper h) {
        var registry = FactionRegistry.get(h.getLevel().getServer());
        var core = core(h, 40);
        player(h, core, new GameProfile(UUID.randomUUID(),"OwnerFaction"), player -> {
            var faction = registry.create(player, "Test"+UUID.randomUUID().toString().substring(0,8));
            h.assertTrue(faction != null, "Cannot create test faction");
            try {
                var module = core.modules().add("change_owner");
                h.assertTrue(module.edit("ownerFaction",2,"") && module.edit("trigger",0,""),"Cannot set inheritance");
                core.modules().changed();
                core.relations().faction(FactionRegistry.WILDS);
                h.assertTrue(OwnershipService.tryModule(core,module,player,false,false,2,"nearest") == OwnershipResult.DENIED,
                        "Forged module authorization accepted");
                h.assertTrue(registry.privacy(player, faction), "Cannot make test faction private");
                core.modules().tick(core);
                h.assertTrue(!core.relations().owner().present() && FactionRegistry.WILDS.equals(core.relations().faction()),
                        "A disallowed private faction caused a partial change");
                h.assertTrue(registry.privacy(player, faction), "Cannot reopen test faction");
                var second = core(h, 60);
                player.setPos(SableBodyProbe.toWorld(h.getLevel(), second.getBlockPos().getCenter()).add(0,0,-2));
                var invite = second.modules().add("change_owner");
                h.assertTrue(invite.edit("ownerFaction",2,"") && invite.edit("trigger",0,""),"Cannot set inheritance");
                second.modules().changed();
                second.relations().faction(FactionRegistry.WILDS);
                second.modules().tick(second);
                h.assertTrue(second.relations().isOwner(player) && faction.equals(second.relations().faction())
                        && OwnershipService.allied(second,player,false), "Public faction did not transfer with owner");
                h.assertTrue(registry.delete(player, faction) && !OwnershipService.allied(second,player,true)
                        && second.relations().isOwner(player), "Deleted faction retained authorization");
            } finally {
                if (registry.contains(faction)) registry.delete(player,faction);
            }
        });
        h.succeed();
    }
}
