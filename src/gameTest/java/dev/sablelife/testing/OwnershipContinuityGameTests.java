package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import dev.sablelife.api.core.*;
import dev.sablelife.heart.*;
import dev.sablelife.module.VirtualModule;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.sablelife.testing.OwnershipApiGameTests.core;
import static dev.sablelife.testing.OwnershipApiGameTests.player;

/** Exercise the second validation pass from the real module and public addon entry points. */
@GameTestHolder("sablelife_owner_tests")
@PrefixGameTestTemplate(false)
public final class OwnershipContinuityGameTests {
    private static final ResourceLocation REASON = ResourceLocation.fromNamespaceAndPath("example","continuity");

    private static GameProfile profile(String name) {
        return new GameProfile(UUID.randomUUID(),name);
    }

    private static VirtualModule nearest(GameTestHelper h,HeartBlockEntity c) {
        var m = c.modules().add("change_owner");
        h.assertTrue(m != null && m.edit("trigger",0,"") && m.edit("ownerSource",0,"")
                && m.edit("ownerCooldown",0,"") && m.edit("ownerFaction",1,"")
                && m.value("ownerOnce")==1, "Cannot author a single-use transfer");
        c.relations().faction(FactionRegistry.WILDS);
        c.modules().changed();
        return m;
    }

    private static OwnershipResult request(GameTestHelper h,UUID id,ServerPlayer editor) {
        return OwnershipApi.trySetOwner(h.getLevel(),id,OwnerIdentity.EMPTY,editor,editor,false,REASON);
    }

    private static void retained(GameTestHelper h,HeartBlockEntity c,VirtualModule module) {
        h.assertTrue(!c.relations().owner().present() && !module.ownershipUsed()
                && FactionRegistry.WILDS.equals(c.relations().faction()),
                "Failed transfer changed an owner, faction or one-shot token");
    }

    private static void rejected(GameTestHelper h,HeartBlockEntity c,int expectedChecks,
                                 Consumer<OwnerChangingEvent> intercept,Runnable operation) {
        UUID id = c.creatureId();
        int[] events = new int[2];
        Consumer<OwnerChangingEvent> before = event -> {
            if (!id.equals(event.change().creatureId())) return;
            events[0]++;
            intercept.accept(event);
        };
        Consumer<OwnerChangedEvent> after = event -> {
            if (id.equals(event.change().creatureId())) events[1]++;
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL,false,OwnerChangingEvent.class,before);
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL,false,OwnerChangedEvent.class,after);
        try {
            operation.run();
            h.assertTrue(events[0]==expectedChecks && events[1]==0,
                    "Wrong pre/post event counts: " + events[0] + "/" + events[1]);
        } finally {
            NeoForge.EVENT_BUS.unregister(before);
            NeoForge.EVENT_BUS.unregister(after);
        }
    }

    @GameTest(template="combat",batch="owner_lease")
    public static void activeOverrideRejectsModuleAndAddon(GameTestHelper h) {
        var c = core(h,40);
        var m = nearest(h,c);
        var channel = c.wireless().channel(c.wireless().add());
        channel.set(6,3);
        channel.set(0,1);
        h.assertTrue(m.edit("ownerFailure",1,""), "Missing failure channel");
        player(h,c,profile("LeaseOperator"),p->{
            p.setGameMode(GameType.CREATIVE);
            h.assertTrue(c.editCore(p,CoreOverrideSettings.ENABLED,1,"") && CoreOverride.tryActivate(c,p)
                    && CoreOverride.active(c)!=null, "No temporary override");
            rejected(h,c,0,e->{},()->{
                h.assertTrue(request(h,c.creatureId(),p)==OwnershipResult.OVERRIDDEN,
                        "Addon bypassed temporary override");
                c.modules().tick(c);
                h.assertTrue(c.wireless().output(0)==15, "Module never reported the blocked transfer");
                retained(h,c,m);
            });
            h.assertTrue(CoreOverride.active(c)!=null && c.editCore(p,CoreOverrideSettings.ENABLED,0,"")
                    && request(h,c.creatureId(),p)==OwnershipResult.SUCCESS && c.relations().isOwner(p),
                    "Ownership did not recover after ending override");
        });
        h.succeed();
    }

    @GameTest(template="combat",batch="owner_cancel_retry")
    public static void cancelledModuleCanRetryAfterNewEdge(GameTestHelper h) {
        var c = core(h,40);
        var m = nearest(h,c);
        var actor = profile("OwnerRetry");
        player(h,c,actor,p->{
            rejected(h,c,1,e->e.setCanceled(true),()->{
                c.modules().tick(c);
                c.modules().tick(c);
                retained(h,c,m);
            });
            h.assertTrue(m.edit("enabled",0,""),"Cannot disarm transfer");
            c.modules().changed();
            c.modules().tick(c);
        });
        h.runAfterDelay(2,()->{
            player(h,c,actor,p->{
                h.assertTrue(m.edit("enabled",1,""),"Cannot rearm transfer");
                c.modules().changed();
                c.modules().tick(c);
                h.assertTrue(c.relations().isOwner(p) && m.ownershipUsed() && c.relations().faction()==null,
                        "A canceled transfer consumed the only use");
            });
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="owner_logout")
    public static void logoutDuringModuleTransferRejectsStalePlayer(GameTestHelper h) {
        var c = core(h,40);
        var m = nearest(h,c);
        player(h,c,profile("OwnerLogout"),p->{
            var users = h.getLevel().getServer().getPlayerList();
            rejected(h,c,1,e->users.remove(p),()->{
                c.modules().tick(c);
                h.assertTrue(users.getPlayer(p.getUUID())==null, "Player never left");
                retained(h,c,m);
            });
        });
        h.succeed();
    }

    @GameTest(template="combat",batch="owner_dimension")
    public static void teleportDuringAddonRequestRejectsCrossDimensionCandidate(GameTestHelper h) {
        var c = core(h,40);
        var m = nearest(h,c);
        var level = h.getLevel();
        var nether = level.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        h.assertTrue(nether!=null && nether!=level,"Missing dimension for ownership transfer test");
        player(h,c,profile("OwnerPortal"),editor->player(h,c,profile("OwnerTraveler"),candidate->{
            editor.setGameMode(GameType.CREATIVE);
            rejected(h,c,1,e->candidate.teleportTo(nether,6,100,5,0,0),()->{
                var result = OwnershipApi.trySetOwner(level,c.creatureId(),OwnerIdentity.EMPTY,
                        editor,candidate,false,REASON);
                h.assertTrue(candidate.level()==nether && result==OwnershipResult.NO_PLAYER,
                        "A player in another dimension retained the pending grant");
                retained(h,c,m);
            });
        }));
        h.succeed();
    }

    @GameTest(template="combat",batch="owner_rights")
    public static void revokedEditorOrSpeakerEligibilityCannotCommit(GameTestHelper h) {
        var c = core(h,40);
        var m = nearest(h,c);
        player(h,c,profile("OwnerRights"),p->{
            p.setGameMode(GameType.CREATIVE);
            rejected(h,c,1,e->p.setGameMode(GameType.SURVIVAL),()->{
                h.assertTrue(request(h,c.creatureId(),p)==OwnershipResult.DENIED,
                        "Revoked editor still completed an addon request");
                retained(h,c,m);
            });
            rejected(h,c,1,e->p.setGameMode(GameType.SPECTATOR),()->{
                c.modules().tick(c);
                retained(h,c,m);
            });
        });
        h.succeed();
    }

    @GameTest(template="combat",batch="owner_death")
    public static void deathDuringModuleTransferClosesBothEntryPoints(GameTestHelper h) {
        var c = core(h,40);
        var m = nearest(h,c);
        player(h,c,profile("OwnerDeath"),p->{
            p.setGameMode(GameType.CREATIVE);
            rejected(h,c,1,e->c.forceDeath(),()->{
                c.modules().tick(c);
                h.assertTrue(c.health().state()==HeartState.DYING && !request(h,c.creatureId(),p).success(),
                        "Dying core accepted a transfer");
                retained(h,c,m);
                // Finish the server health countdown without advancing the world cleanup queue.
                for (int i=0;i<=c.health().deathDelay() && c.health().state()==HeartState.DYING;i++) c.health().tick();
                h.assertTrue(c.health().state()==HeartState.DEAD && !request(h,c.creatureId(),p).success(),
                        "Dead core accepted a transfer");
                retained(h,c,m);
            });
        });
        h.succeed();
    }

    @GameTest(template="combat",batch="owner_release")
    public static void releasedCreatureCannotWriteToItsReplacement(GameTestHelper h) {
        var c = core(h,40);
        var m = nearest(h,c);
        UUID original = c.creatureId();
        player(h,c,profile("OwnerRelease"),p->{
            p.setGameMode(GameType.CREATIVE);
            rejected(h,c,1,e->c.resetForCreative(p),()->{
                h.assertTrue(request(h,original,p)==OwnershipResult.UNAVAILABLE && !original.equals(c.creatureId())
                        && OwnershipApi.getOwner(h.getLevel(),original)==null
                        && request(h,original,p)==OwnershipResult.UNAVAILABLE,
                        "Released identity survived or wrote to the new core");
                retained(h,c,m);
            });
        });
        h.succeed();
    }
}
