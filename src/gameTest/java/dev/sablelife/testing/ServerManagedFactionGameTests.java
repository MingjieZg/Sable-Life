package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import dev.sablelife.SableLife;
import dev.sablelife.heart.BlueprintFaction;
import dev.sablelife.heart.FactionRegistry;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartSettingsMenu;
import dev.sablelife.module.ModuleNetworking;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("sablelife_relations_tests")
@PrefixGameTestTemplate(false)
public final class ServerManagedFactionGameTests {
    private static final UUID NO_MODULE = new UUID(0, 0);

    @GameTest(template = "combat", batch = "server_faction_menu")
    public static void AdminCreatesAndAssignsFactionWithoutJoining(GameTestHelper test) {
        var core = core(test);
        var admin = player(test, core, "ServerFactionOp", true);
        var ordinaryPlayer = player(test, core, "FactionGuest", false);
        var adminMenu = new HeartSettingsMenu(1, admin.getInventory(), core);
        var guestMenu = new HeartSettingsMenu(2, ordinaryPlayer.getInventory(), core);
        var registry = FactionRegistry.get(admin.server);
        var name = "Server " + UUID.randomUUID().toString().substring(0, 8);
        test.assertTrue(adminMenu.snapshot().getBoolean("CreatesServerFaction")
                && !guestMenu.snapshot().getBoolean("CreatesServerFaction"), "Create mode disagreed with server permissions");
        test.assertTrue(send(test, adminMenu, admin, "create", name), "Admin Create request failed");
        var faction = core.relations().faction();
        try {
            var detail = registry.detail(admin, faction);
            test.assertTrue(faction != null && detail.getBoolean("ServerManaged")
                    && !detail.hasUUID("Owner") && detail.getBoolean("Manage"), "Faction was not server-owned or manageable by the operator");
            test.assertTrue(registry.overrideFaction(admin.getUUID()) == null
                    && detail.getList("Members", 10).isEmpty(), "Server faction creator became allied or a member");
            test.assertTrue(!send(test, adminMenu, admin, "create", name)
                    && faction.equals(core.relations().faction()), "Repeated Create changed the faction");
            test.assertTrue(send(test, adminMenu, admin, "leave", "")
                    && send(test, adminMenu, admin, "join", faction.toString())
                    && faction.equals(core.relations().faction())
                    && !registry.member(faction, admin.getUUID()), "Assigning a creature silently joined the operator");
            test.assertTrue(!send(test, guestMenu, ordinaryPlayer, "privacy", faction.toString())
                    && !send(test, guestMenu, ordinaryPlayer, "delete", faction.toString())
                    && registry.contains(faction), "Ordinary player managed a server faction");
            test.assertTrue(send(test, adminMenu, admin, "privacy", faction.toString())
                    && !send(test, guestMenu, ordinaryPlayer, "join", faction.toString())
                    && !send(test, guestMenu, ordinaryPlayer, "joinPlayer", faction.toString()),
                    "Private server faction allowed assignment or membership without access");
            test.assertTrue(send(test, adminMenu, admin, "joinPlayer", faction.toString())
                    && faction.equals(registry.overrideFaction(admin.getUUID()))
                    && send(test, adminMenu, admin, "leavePlayer", faction.toString())
                    && registry.overrideFaction(admin.getUUID()) == null, "Explicit Join and Leave did not control player membership");
            test.succeed();
        } finally {
            if (faction != null) registry.delete(admin, faction);
        }
    }

    @GameTest(template = "combat", batch = "server_faction_save")
    public static void ServerManagedAndLegacyPlayerFactionsRoundTrip(GameTestHelper test) {
        var core = core(test);
        var admin = player(test, core, "RegistryOp", true);
        var owner = player(test, core, "RegistryOwner", false);
        var registry = FactionRegistry.get(admin.server);
        var ownerMenu = new HeartSettingsMenu(1, owner.getInventory(), core);
        var adminMenu = new HeartSettingsMenu(2, admin.getInventory(), core);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        test.assertTrue(send(test, ownerMenu, owner, "create", "Player " + suffix), "Normal player Create request failed");
        var legacy = core.relations().faction();
        UUID server = null;
        try {
            test.assertTrue(send(test, adminMenu, admin, "create", "Server " + suffix), "Admin Create request failed");
            server = core.relations().faction();
            test.assertTrue(registry.toggle(admin, server) && registry.joinPlayer(owner, server), "Operator management or explicit player membership failed");
            var nbt = registry.save(new CompoundTag(), test.getLevel().registryAccess());
            var reloaded = FactionRegistry.load(nbt, test.getLevel().registryAccess());
            var serverDetail = reloaded.detail(admin, server);
            var legacyDetail = reloaded.detail(owner, legacy);
            test.assertTrue(serverDetail.getBoolean("ServerManaged") && !serverDetail.hasUUID("Owner")
                    && serverDetail.getBoolean("Manage") && serverDetail.getBoolean("FriendlyFire")
                    && !serverDetail.getBoolean("Member") && reloaded.member(server, owner.getUUID())
                    && !reloaded.detail(owner, server).getBoolean("Manage"), "Reload changed server ownership, permissions, membership or settings");
            test.assertTrue(legacyDetail.hasUUID("Owner") && owner.getUUID().equals(legacyDetail.getUUID("Owner"))
                    && !legacyDetail.contains("ServerManaged") && legacyDetail.getBoolean("Manage")
                    && legacyDetail.getBoolean("Member") && legacy.equals(reloaded.overrideFaction(owner.getUUID())),
                    "Reload changed the owner or role of a legacy-format player faction");
            test.assertTrue(reloaded.save(new CompoundTag(), test.getLevel().registryAccess()).equals(nbt),
                    "Re-saving migrated or discarded faction state");
            test.succeed();
        } finally {
            if (server != null) registry.delete(admin, server);
            if (legacy != null) registry.delete(owner, legacy);
        }
    }

    @GameTest(template = "combat", batch = "blueprint_faction_creator")
    public static void blueprintCreateAndBindUsesServerAuthority(GameTestHelper test) {
        var core = core(test);
        var admin = player(test, core, "BlueprintAdmin", true);
        var guest = player(test, core, "BlueprintGuest", false);
        var registry = FactionRegistry.get(admin.server);
        for (var actor : java.util.List.of(admin, guest)) {
            var source = new BlueprintFaction(UUID.randomUUID(), UUID.randomUUID(), "Source",
                    true, false, true, false, java.util.List.of());
            core.relations().clearBlueprintFaction();
            core.relations().blueprintFaction(source);
            var menu = new HeartSettingsMenu(3, actor.getInventory(), core);
            var action = "bp_create:" + menu.snapshot().getCompound("BlueprintFactionView").getInt("Revision");
            String name = "Imported " + UUID.randomUUID().toString().substring(0, 8);
            test.assertTrue(send(test, menu, actor, action, name), "Create and bind failed");
            var id = core.relations().faction();
            try {
                test.assertTrue(id.equals(menu.snapshot().getCompound("BlueprintFactionView").getUUID("Bound"))
                        && !send(test, menu, actor, action, name + " duplicate"), "Stale create or missing binding");
                var loaded = FactionRegistry.load(registry.save(new CompoundTag(), test.getLevel().registryAccess()),
                        test.getLevel().registryAccess());
                var row = loaded.detail(actor, id);
                test.assertTrue(id.equals(loaded.resolveBlueprintFaction(actor, source)), "Reload lost the mapping");
                if (actor == admin) {
                    test.assertTrue(row.getBoolean("ServerManaged") && !row.hasUUID("Owner")
                            && row.getString("CreatorName").isEmpty() && !row.getBoolean("Member")
                            && loaded.overrideFaction(actor.getUUID()) == null && !loaded.toggle(guest, id),
                            "Blueprint assigned the administrator as a player or allowed guest edits");
                } else {
                    test.assertTrue(!row.getBoolean("ServerManaged") && actor.getUUID().equals(row.getUUID("Owner"))
                            && row.getString("CreatorName").equals(actor.getGameProfile().getName())
                            && row.getBoolean("Member"), "Ordinary importer lost personal ownership");
                    test.assertTrue(loaded.bindBlueprintFaction(admin, source, id)
                            && actor.getUUID().equals(loaded.detail(admin, id).getUUID("Owner")),
                            "Admin binding changed ownership of an existing player faction");
                }
            } finally {
                registry.delete(actor, id);
            }
        }
        test.succeed();
    }

    private static HeartBlockEntity core(GameTestHelper test) {
        var pos = test.absolutePos(new BlockPos(2, 3, 2));
        test.getLevel().setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        return (HeartBlockEntity) test.getLevel().getBlockEntity(pos);
    }

    private static ServerPlayer player(GameTestHelper test, HeartBlockEntity core, String name, boolean admin) {
        var player = new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), name)) {
            @Override public boolean hasPermissions(int permission) { return admin && permission <= 2; }
        };
        player.setGameMode(GameType.CREATIVE);
        player.setPos(core.getBlockPos().getCenter());
        return player;
    }

    private static boolean send(GameTestHelper test, HeartSettingsMenu menu, ServerPlayer player, String action, String text) {
        var packet = new ModuleNetworking.Action(menu.containerId, 0, NO_MODULE, "core", "relation:" + action, 0, text);
        var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(bytes, packet);
            var received = ModuleNetworking.Action.CODEC.decode(bytes);
            return menu.action(player, received.key(), received.value(), received.text());
        } finally {
            bytes.release();
        }
    }
}
