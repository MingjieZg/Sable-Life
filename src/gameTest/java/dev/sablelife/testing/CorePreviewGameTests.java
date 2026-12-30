package dev.sablelife.testing;

import dev.sablelife.SableLife;
import dev.sablelife.heart.*;
import dev.sablelife.module.*;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;

import java.util.ArrayList;
import java.util.List;

@GameTestHolder("sablelife_core_ui_tests")
@PrefixGameTestTemplate(false)
public final class CorePreviewGameTests {
    @GameTest(template="combat",batch="core_wrench")
    public static void CoreWrenchRestoresCasings(GameTestHelper h) {
        var level = h.getLevel();
        var player = new MenuPlayer(level);
        var hand = InteractionHand.MAIN_HAND;
        var failures = new ArrayList<String>();
        for (var block : List.of(SableLife.HEART.get(), SableLife.SURVIVAL_LIFE_CORE.get(), SableLife.REDSTONE_CORE.get())) {
            for (var mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) for (boolean sneak : List.of(false,true)) {
                var pos = h.absolutePos(new BlockPos(3,5,3));
                level.setBlockAndUpdate(pos,block.defaultBlockState());
                var core = (HeartBlockEntity)level.getBlockEntity(pos);
                var hit = new BlockHitResult(pos.getCenter().add(0,.5,0), Direction.UP, pos, false);
                player.setGameMode(mode);
                player.setPos(pos.getX()+.5,pos.getY()+1,pos.getZ()+.5);
                player.getInventory().clearContent();
                player.setShiftKeyDown(false);
                player.setItemInHand(hand,new ItemStack(Items.IRON_BLOCK));
                player.gameMode.useItemOn(player,level,player.getMainHandItem(),hand,hit);
                h.assertTrue(core.getMaterial().is(Blocks.IRON_BLOCK),"Failed to apply material on "+block);
                player.setItemInHand(hand,com.simibubi.create.AllItems.WRENCH.asStack());
                player.setShiftKeyDown(sneak);
                for (int click=0;click<2;click++) {
                    player.gameMode.useItemOn(player,level,player.getMainHandItem(),hand,hit);
                    if (core.hasCustomMaterial() || !core.getConsumedItem().isEmpty()
                            || player.containerMenu != player.inventoryMenu || level.getBlockEntity(pos) != core
                            || player.getInventory().countItem(Items.IRON_BLOCK) != (mode==GameType.SURVIVAL?1:0)) {
                        failures.add(block+" "+mode+" sneak="+sneak+" click="+click+" material="+core.getMaterial()
                                +" menu="+player.containerMenu.getClass().getSimpleName()+" refund="+player.getInventory().countItem(Items.IRON_BLOCK));
                        player.closeContainer();
                        break;
                    }
                }
                level.removeBlock(pos,false);
            }
        }
        h.assertTrue(failures.isEmpty(),"Wrench failures "+failures);
        h.succeed();
    }

    @GameTest(template="combat")
    public static void TransparentCoreKeepsAllAdjacentFacesWithoutChangingCollision(GameTestHelper h){
        var pos=h.absolutePos(new BlockPos(2,5,2));var level=h.getLevel();
        for(var block:java.util.List.of(SableLife.HEART.get(),SableLife.REDSTONE_CORE.get()))for(boolean active:new boolean[]{false,true}){
            var state=block.defaultBlockState().setValue(dev.sablelife.heart.HeartBlock.ACTIVE,active);level.setBlockAndUpdate(pos,state);
            // ACTIVE toggles retain the BE: clear the previous iteration's camouflage before testing the shell.
            ((HeartBlockEntity)level.getBlockEntity(pos)).setMaterial(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            h.assertTrue(!state.canOcclude(),"Transparent core still masks adjacent faces");
            h.assertTrue(state.getCollisionShape(level,pos).bounds().equals(new net.minecraft.world.phys.AABB(0,0,0,1,1,1)),"Transparency fix changed physical collision");
            for(var side:net.minecraft.core.Direction.values()){
                var adjacent=pos.relative(side);var neighbor=net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState();level.setBlockAndUpdate(adjacent,neighbor);
                h.assertTrue(net.minecraft.world.level.block.Block.shouldRenderFace(neighbor,level,adjacent,side.getOpposite(),pos),"Neighbor face disappeared behind transparent core: "+side);
            }
            var core=(HeartBlockEntity)level.getBlockEntity(pos);core.setMaterial(net.minecraft.world.level.block.Blocks.IRON_BLOCK.defaultBlockState());h.assertTrue(core.getMaterial().is(net.minecraft.world.level.block.Blocks.IRON_BLOCK),"Camouflage no longer applies");
        }h.succeed();
    }
    @GameTest(template="combat")
    public static void ExperienceUnitsPreservePointsAndLootBackReturnsToModules(GameTestHelper h){
        var pos=h.absolutePos(new BlockPos(2,6,2));h.getLevel().setBlockAndUpdate(pos,SableLife.HEART.get().defaultBlockState());var heart=(HeartBlockEntity)h.getLevel().getBlockEntity(pos);var player=new MenuPlayer(h.getLevel());player.setPos(pos.getX()+.5,pos.getY()+1,pos.getZ()+.5);
        h.assertTrue(heart.editCore(player,"xp",1000,"")&&heart.editCore(player,"xpLevels",1,""),"Experience mode edit rejected");
        h.assertTrue(heart.deathExperience()==1000&&heart.displayedExperience()==26,"Unit switch changed exact reward");
        h.assertTrue(heart.editCore(player,"xp",5,"")&&heart.deathExperience()==55,"Level reward did not convert to orb points");
        h.assertTrue(!heart.editCore(player,"xp",101,"")&&!heart.editCore(player,"xp",5.5,""),"Invalid level amount accepted");
        var data=heart.copyConfiguration();h.assertTrue(data.getBoolean("DeathExperienceLevels")&&data.getInt("DeathExperience")==55,"Copy lost units or raw reward");
        h.assertTrue(heart.editCore(player,"xpLevels",0,"")&&heart.deathExperience()==55&&heart.displayedExperience()==55,"Switching to points changed reward");
        var module=heart.modules().add("sound");DashboardSelection.set(heart,player.getUUID(),module.id());heart.openDeathLootMenu(player);var menu=(HeartLootMenu)player.containerMenu;
        menu.clicked(53,0,net.minecraft.world.inventory.ClickType.PICKUP,player);h.assertTrue(player.containerMenu instanceof HeartDashboardMenu,"Loot Back did not open Modules");h.assertTrue(((HeartDashboardMenu)player.containerMenu).snapshot().getUUID("Selected").equals(module.id()),"Loot Back lost module selection");
        heart.health().activate();h.assertTrue(!heart.canEdit(player),"Loot fixture is not read-only");heart.openDeathLootMenu(player);((HeartLootMenu)player.containerMenu).clicked(53,0,net.minecraft.world.inventory.ClickType.PICKUP,player);h.assertTrue(player.containerMenu instanceof HeartDashboardMenu,"Read-only loot Back failed");h.succeed();
    }
    @GameTest(template="combat",batch="death_body_envelope")
    public static void DeathEffectsUseWholeBodyEnvelopeAndPersistIndependentRadius(GameTestHelper h) {
        var level=h.getLevel();var pos=h.absolutePos(new BlockPos(2,40,2));var blocks=new java.util.ArrayList<BlockPos>();
        for(int x=0;x<6;x++){var b=pos.east(x);blocks.add(b);level.setBlockAndUpdate(b,x==0?SableLife.HEART.get().defaultBlockState():net.minecraft.world.level.block.Blocks.IRON_BLOCK.defaultBlockState());}
        var body=dev.ryanhcode.sable.api.SubLevelAssemblyHelper.assembleBlocks(level,pos,blocks,
            new dev.ryanhcode.sable.companion.math.BoundingBox3i(pos.getX(),pos.getY(),pos.getZ(),pos.getX()+5,pos.getY(),pos.getZ()));
        var core=(HeartBlockEntity)level.getBlockEntity(body.getPlot().getCenterBlock());
        var death=core.deathPresentation();var geometry=death.geometry(core);
        var origin=dev.sablelife.compat.sable.SableBodyProbe.toWorld(level,core.getBlockPos().getCenter());
        h.assertTrue(geometry.center().distanceTo(origin)>2,"Off-center core was used as death origin");
        var bounds=dev.sablelife.ownership.LoadedCoreIndex.bounds(core);
        for(int x=0;x<2;x++)for(int y=0;y<2;y++)for(int z=0;z<2;z++) {
            var corner=new net.minecraft.world.phys.Vec3(x==0?bounds.minX:bounds.maxX,y==0?bounds.minY:bounds.maxY,z==0?bounds.minZ:bounds.maxZ);
            h.assertTrue(corner.distanceTo(geometry.center())<=geometry.radius()+.001,"Automatic radius excludes body corner");
        }
        h.assertTrue(death.edit("deathEffectRadius",12,"")&&death.geometry(core).radius()==12,"Custom radius rejected");
        h.assertTrue(death.value("deathRadius")==32&&core.removalPresentation().value("deathSpread")==.35,"Visual radius changed sound/removal effects");
        h.assertTrue(!death.edit("deathEffectRadius",Double.NaN,"")&&!death.edit("deathEffectRadius",-1,"")&&!death.edit("deathEffectRadius",257,""),"Invalid radius accepted");
        var loaded=new DeathPresentation();loaded.load(death.save());h.assertTrue(loaded.value("deathEffectRadius")==12,"Radius lost on reload");
        var menu=new HeartSettingsMenu(1,new MenuPlayer(level).getInventory(),core);
        h.assertTrue(menu.snapshot().getDouble("deathEffectRadius")==12,"Effect radius missing in UI snapshot");
        loaded.restoreDefaults();h.assertTrue(loaded.value("deathEffectRadius")==0,"Restore did not select automatic radius");
        core.tryActivate(new MenuPlayer(level));core.damage(100);h.assertTrue(core.health().state()==HeartState.DYING,"Lethal fixture failed");
        h.assertTrue(death.geometry(core).center().distanceTo(geometry.center())<.001,"Death changed envelope origin");h.succeed();
    }

    @GameTest(template = "combat", batch = "death_instant_y")
    public static void DeathOffsetUsesWorldHeightForPreviewAndLethalEffects(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 40, 2));
        var blocks = new ArrayList<BlockPos>();
        for (int dy = 0; dy <= 5; dy++) {
            var block = pos.above(dy);
            level.setBlockAndUpdate(block, dy == 0 ? SableLife.HEART.get().defaultBlockState()
                    : Blocks.IRON_BLOCK.defaultBlockState());
            blocks.add(block);
        }
        var body = dev.ryanhcode.sable.api.SubLevelAssemblyHelper.assembleBlocks(level, pos, blocks,
                new dev.ryanhcode.sable.companion.math.BoundingBox3i(
                        pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY() + 5, pos.getZ()));
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        var death = core.deathPresentation();
        var original = death.geometry(core);
        var point = original.center().add(0, -3.25, 0);
        var player = new MenuPlayer(level);
        player.setPos(original.center().add(2, 0, 1));
        var spectator = new MenuPlayer(level);
        spectator.setGameMode(GameType.SPECTATOR);
        spectator.setPos(player.position());
        var forbidden = new HeartSettingsMenu(1, spectator.getInventory(), core, 2);
        h.assertTrue(!forbidden.action(spectator, DeathPresentation.OFFSET_Y, -3.25, "")
                        && death.value(DeathPresentation.OFFSET_Y) == 0, "Spectator changed the death offset");

        var flashes = new ArrayList<Vec3>();
        var sounds = new ArrayList<Vec3>();
        player.connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND),
                player, CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet) {
                if (packet instanceof ClientboundLevelParticlesPacket particles && particles.getParticle() == ParticleTypes.FLASH) {
                    flashes.add(new Vec3(particles.getX(), particles.getY(), particles.getZ()));
                } else if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof ModuleNetworking.ModuleSound sound && !sound.stop()
                        && sound.sound().equals("minecraft:entity.firework_rocket.blast")) {
                    sounds.add(sound.position());
                }
            }
        };
        level.players().add(player);
        try {
            core.openSettings(player, 2);
            var menu = (HeartSettingsMenu) player.containerMenu;
            var request = new ModuleNetworking.Action(menu.containerId, 0, core.creatureId(),
                    "core", DeathPresentation.OFFSET_Y, -3.25, "");
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            try {
                ModuleNetworking.Action.CODEC.encode(buffer, request);
                var decoded = ModuleNetworking.Action.CODEC.decode(buffer);
                h.assertTrue(decoded.equals(request) && !buffer.isReadable()
                                && menu.action(player, decoded.key(), decoded.value(), decoded.text()),
                        "The signed fractional offset did not survive the normal core edit codec");
            } finally {
                buffer.release();
            }
            h.assertTrue(menu.snapshot().getDouble(DeathPresentation.OFFSET_Y) == -3.25
                            && death.geometry(core).center().equals(point)
                            && death.geometry(core).radius() == original.radius(),
                    "Offset did not shift only the world Y coordinate or populate the screen snapshot");
            h.assertTrue(!menu.action(player, "vanishOffsetY", -8, "")
                            && core.removalPresentation().value(DeathPresentation.OFFSET_Y) == 0,
                    "The separate delayed presentation accepted a Y offset");
            h.assertTrue(menu.action(player, "deathPreview", 0, "") && core.health().state() == HeartState.DORMANT
                            && flashes.equals(List.of(point)) && sounds.equals(List.of(point)),
                    "Preview must send exactly one flash and sound from the shifted origin without killing the core");

            core.tryActivate(player);
            h.assertTrue(core.health().state() == HeartState.ALIVE, "Offset fixture could not activate the tall body");
            var lethalPoint = dev.sablelife.ownership.LoadedCoreIndex.bounds(core).getCenter().add(0, -3.25, 0);
            flashes.clear();
            sounds.clear();
            h.assertTrue(core.damage(core.health().current()) && core.health().state() == HeartState.DYING,
                    "Lethal hit did not enter the dying state");
            h.assertTrue(flashes.equals(List.of(lethalPoint)) && sounds.equals(List.of(lethalPoint)),
                    "Actual death expected " + lethalPoint + ", got flashes " + flashes + " and sounds " + sounds);
        } finally {
            level.players().remove(player);
        }
        h.succeed();
    }

    @GameTest(template = "combat", batch = "death_instant_y")
    public static void DeathOffsetKeepsLegacyDefaultAndSurvivesCopyAndReload(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 6, 2));
        level.setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        var core = (HeartBlockEntity) level.getBlockEntity(pos);
        var player = new MenuPlayer(level);
        player.setPos(pos.getCenter());
        var menu = new HeartSettingsMenu(1, player.getInventory(), core, 2);
        String key = DeathPresentation.OFFSET_Y;
        double limit = DeathPresentation.MAX_ABS_OFFSET_Y;
        var legacy = core.saveWithFullMetadata(level.registryAccess());
        legacy.getCompound("DeathPresentation").remove(key);
        h.assertTrue(menu.action(player, "deathCount", 21, "")
                        && menu.action(player, key, -limit, "")
                        && menu.action(player, key, limit, "")
                        && !menu.action(player, key, Math.nextUp(limit), "")
                        && !menu.action(player, key, Math.nextDown(-limit), "")
                        && !menu.action(player, key, Double.NaN, "")
                        && !menu.action(player, key, 10, "unexpected"),
                "Y offset range or edit validation changed");
        h.assertTrue(core.deathPresentation().value(key) == limit, "A rejected edit changed the saved offset");

        h.assertTrue(menu.action(player, key, -6.375, ""), "Valid offset was rejected");
        var saved = core.saveWithFullMetadata(level.registryAccess());
        var copied = core.copyConfiguration();
        core.loadWithComponents(legacy, level.registryAccess());
        h.assertTrue(core.deathPresentation().value(key) == 0, "Legacy data had a nonzero offset");
        core.loadWithComponents(saved, level.registryAccess());
        h.assertTrue(core.deathPresentation().value(key) == -6.375
                        && core.deathPresentation().value("deathCount") == 21,
                "Reload lost the signed fractional offset or another saved setting");
        h.assertTrue(core.editCore(player, "deathRestore", 0, "") && core.deathPresentation().value(key) == 0,
                "Restore did not reset Y offset");
        h.assertTrue(core.pasteConfiguration(player, copied) && core.deathPresentation().value(key) == -6.375,
                "The existing configuration copy did not retain the Y offset");
        h.succeed();
    }
    /** Menu-capable fake actor avoids unrelated login events from third-party mods. */
    static final class MenuPlayer extends net.neoforged.neoforge.common.util.FakePlayer {
        private int nextMenu;
        MenuPlayer(net.minecraft.server.level.ServerLevel level){super(level,new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"CorePreviewAuthor"));setGameMode(net.minecraft.world.level.GameType.CREATIVE);}
        @Override public java.util.OptionalInt openMenu(net.minecraft.world.MenuProvider provider,java.util.function.Consumer<net.minecraft.network.RegistryFriendlyByteBuf> writer){
            closeContainer();containerMenu=provider.createMenu(++nextMenu,getInventory(),this);return java.util.OptionalInt.of(nextMenu);
        }
    }
    @GameTest(template="combat")
    public static void LongEditorKeysRoundTripWithoutDisconnectEncoding(GameTestHelper h){
        var buffer=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),h.getLevel().registryAccess());
        try{
            for(String key:java.util.List.of("soundEditor:deathTailSound","soundEditor:vanishTailSound","soundEditor:vanishSound")){
                var request=new ModuleNetworking.Action(1,0,java.util.UUID.randomUUID(),"core",key,0,"");ModuleNetworking.Action.CODEC.encode(buffer,request);
                h.assertTrue(ModuleNetworking.Action.CODEC.decode(buffer).equals(request),"Editor key failed codec round trip: "+key);
            }
        }finally{buffer.release();}h.succeed();
    }
    @GameTest(template="combat")
    public static void RestoreAffectsOnlyCurrentPresentationAndDiscardsLegacySecondary(GameTestHelper h){
        var pos=h.absolutePos(new BlockPos(2,6,2));h.getLevel().setBlockAndUpdate(pos,SableLife.HEART.get().defaultBlockState());var heart=(HeartBlockEntity)h.getLevel().getBlockEntity(pos);
        var player=new MenuPlayer(h.getLevel());player.setPos(pos.getX()+.5,pos.getY()+1,pos.getZ()+.5);heart.configure(123,77);
        heart.editCore(player,"deathCount",2,"");heart.editCore(player,"deathPattern",3,"");heart.editCore(player,"vanishCount",12,"");
        var mix=dev.sablelife.sound.SoundTimeline.legacy("deathSound","minecraft:block.note_block.bass",2,.8,12);heart.deathPresentation().soundTimeline("deathSound",mix);
        h.assertTrue(heart.editCore(player,"deathRestore",0,""),"Death restore rejected");
        var death=heart.deathPresentation();h.assertTrue(death.value("deathCount")==80&&death.value("deathPattern")==0&&death.particleSelection().particles().contains("minecraft:firework")&&death.particleSelection().particles().contains("minecraft:flash"),"Death defaults were not restored");
        h.assertTrue(death.soundTimeline("deathSound").rows().size()==1&&death.soundTimeline("deathSound").rows().getFirst().sound().equals("minecraft:entity.firework_rocket.blast"),"Custom primary mix survived restore");
        h.assertTrue(heart.removalPresentation().value("deathCount")==12&&heart.health().maximum()==123&&heart.health().deathDelay()==77,"Restore changed other stage or health/delay");
        h.assertTrue(heart.editCore(player,"vanishRestore",0,"")&&heart.removalPresentation().value("deathCount")==6&&heart.removalPresentation().particleSelection().particles().contains("minecraft:poof")&&heart.removalPresentation().soundTimeline("deathSound").rows().isEmpty(),"Vanish defaults did not restore");
        var old=death.save();old.putString("deathTailSound","minecraft:entity.firework_rocket.twinkle");old.getCompound("SoundTimelines").put("deathTailSound",mix.save());var loaded=new DeathPresentation();loaded.load(old);
        h.assertTrue(loaded.text("deathTailSound").isEmpty()&&!loaded.save().getCompound("SoundTimelines").contains("deathTailSound")&&loaded.soundTimeline("deathTailSound").rows().isEmpty(),"Legacy secondary remained enabled");
        h.assertTrue(!dev.sablelife.sound.SoundTimelineMenu.open(player,heart,null,"deathTailSound","death"),"Removed secondary editor still opens");h.succeed();
    }
    @GameTest(template="combat")
    public static void CosmeticDeathRocketSettings(GameTestHelper h) {
        var level=h.getLevel();
        var pos=h.absolutePos(new BlockPos(2,6,2));
        level.setBlockAndUpdate(pos,SableLife.HEART.get().defaultBlockState());
        var core=(HeartBlockEntity)level.getBlockEntity(pos);
        var player=new MenuPlayer(level);
        player.setPos(pos.getCenter());
        var effect=core.deathPresentation();
        var old=effect.save();
        h.assertTrue(effect.value("deathFirework")==0 && !core.editCore(player,"vanishFirework",1,""),"Wrong stage");
        for(double bad:new double[]{-1,129,Double.NaN,.25})
            h.assertFalse(core.editCore(player,"deathRocketHeight",bad,""),"Invalid launch height");
        h.assertFalse(core.editCore(player,"deathRocketShape",5,""),"Unknown shape");
        for(var key:DeathPresentation.ROCKET_KEYS) {
            int value=key.equals("deathRocketHeight")?128:key.equals("deathRocketShape")?4:1;
            h.assertTrue(core.editCore(player,key,value,""),"Rejected "+key);
        }
        var origin=pos.getCenter();
        h.assertTrue(effect.firework(origin).height()==128 && effect.firework(origin).origin().equals(origin),"Launch path");
        h.assertFalse(core.editCore(player,DeathPresentation.LAUNCH,2,""),"Invalid launch option");
        h.assertTrue(core.editCore(player,DeathPresentation.LAUNCH,0,""),"Disable launch");
        var instant=effect.firework(origin);
        h.assertTrue(instant.height()==0 && instant.origin().equals(origin.add(0,128,0)) && instant.trail()
                && instant.flicker() && instant.shape()==4,"Instant burst changed height or shape");
        var copy=core.copyConfiguration();
        h.assertTrue(core.editCore(player,"deathRestore",0,"") && effect.value("deathFirework")==0,"Restore");
        h.assertTrue(core.pasteConfiguration(player,copy) && effect.value("deathRocketHeight")==128 && effect.value("deathFirework")==1 && effect.value(DeathPresentation.LAUNCH)==0,"Copy lost rocket");
        var restored=new DeathPresentation();
        restored.load(effect.save());
        for(var key:DeathPresentation.ROCKET_KEYS) h.assertTrue(restored.value(key)==effect.value(key),"Reload lost "+key);
        restored.load(old);
        h.assertTrue(restored.value("deathFirework")==0 && restored.value("deathRocketHeight")==12 && restored.value(DeathPresentation.LAUNCH)==1,"Legacy preset");
        var buf=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),level.registryAccess());
        try {
            for(int shape=0;shape<5;shape++) for(int height:new int[]{0,128}) {
                var packet=new dev.sablelife.heart.DeathFirework(pos.getCenter(),height,shape,true,false);
                var codec=dev.sablelife.heart.DeathFirework.CODEC;
                codec.encode(buf,packet);
                h.assertTrue(buf.readableBytes()==28 && packet.equals(codec.decode(buf)),"Rocket payload");
            }
        } finally {buf.release();}
        h.succeed();
    }

    @GameTest(template="combat")
    public static void DeathPatternParticleRoundTrip(GameTestHelper h) {
        var pos=h.absolutePos(new BlockPos(2,6,2));
        var level=h.getLevel();
        var player=new MenuPlayer(level);
        player.setPos(pos.getX()+.5,pos.getY()+1,pos.getZ()+.5);
        for (var block:java.util.List.of(SableLife.HEART.get(),SableLife.SURVIVAL_LIFE_CORE.get(),SableLife.REDSTONE_CORE.get())) {
            level.setBlockAndUpdate(pos,block.defaultBlockState());
            var heart=(HeartBlockEntity)level.getBlockEntity(pos);
            for (int page:new int[]{2,3}) {
                heart.openSettings(player,page);
                var menu=(HeartSettingsMenu)player.containerMenu;
                boolean opened=menu.clickMenuButton(player,page==2?HeartSettingsMenu.DEATH_PATTERN_PARTICLES:HeartSettingsMenu.VANISH_PATTERN_PARTICLES);
                if (heart.isControlCore() || page==3 && heart.isSurvivalCore()) {
                    h.assertFalse(opened,"Unexpected particle picker access");
                    continue;
                }
                h.assertTrue(opened,"Particle picker unavailable");
                var picker=(dev.sablelife.module.EffectSelectionMenu)player.containerMenu;
                var selection=(page==2?heart.deathPresentation():heart.removalPresentation()).particleSelection();
                var id=selection.id();
                h.assertTrue(picker.action(player,id,"add",0,"minecraft:dust")
                        && picker.action(player,id,"size",2,"minecraft:dust")
                        && picker.action(player,id,"duration",3,"minecraft:dust")
                        && picker.action(player,id,"color",page,"minecraft:dust"),"Parameter edit rejected");
                h.assertTrue(picker.clickMenuButton(player,0),"Cannot return to pattern");
                menu=(HeartSettingsMenu)player.containerMenu;
                var data=menu.snapshot();
                h.assertTrue(data.getBoolean("ReturnToPattern") && data.getInt("InitialPage")==page,"Wrong return page");
                var rows=data.getList(page==2?"deathEntries":"vanishEntries",10);
                var dust=rows.getCompound(rows.size()-1);
                h.assertTrue(dust.getInt("Color")==page && dust.getInt("Ticks")==60 && dust.getFloat("Size")==2,"Selection data lost");
                h.assertTrue(menu.clickMenuButton(player,page==2?4:5),"Direct selector unavailable");
                player.containerMenu.clickMenuButton(player,0);
                h.assertFalse(((HeartSettingsMenu)player.containerMenu).snapshot().getBoolean("ReturnToPattern"),"Direct picker returned to preview");
            }
            player.closeContainer();
        }
        h.succeed();
    }

    @GameTest(template="combat")
    public static void PreviewClosesEditorAndReopensAtTheSavedCorePage(GameTestHelper h){
        var pos=h.absolutePos(new BlockPos(2,6,2));h.getLevel().setBlockAndUpdate(pos,SableLife.HEART.get().defaultBlockState());
        var heart=(HeartBlockEntity)h.getLevel().getBlockEntity(pos);var player=new MenuPlayer(h.getLevel());player.setPos(pos.getX()+.5,pos.getY()+1,pos.getZ()+.5);
        for(int page:new int[]{2,3}) {
            heart.openSettings(player,page);h.assertTrue(player.containerMenu instanceof HeartSettingsMenu,"Core editor did not open");
            var menu=(HeartSettingsMenu)player.containerMenu;var before=heart.health().state();float hp=heart.health().current();
            h.assertTrue(menu.action(player,page==2?"deathPreview":"vanishPreview",0,""),"Preview request rejected");
            h.assertTrue(player.containerMenu==player.inventoryMenu,"Preview left the editor open");
            h.assertTrue(heart.health().state()==before&&heart.health().current()==hp,"Preview changed life state/HP");
            heart.openLastEditor(player);h.assertTrue(player.containerMenu instanceof HeartSettingsMenu&&((HeartSettingsMenu)player.containerMenu).snapshot().getInt("InitialPage")==page,"Reopen lost effect page");
        }
        var menu=(HeartSettingsMenu)player.containerMenu;h.assertTrue(menu.action(player,"viewPage",4,""),"Page navigation failed");
        h.assertTrue(!menu.action(player,"viewPage",Double.NaN,"")&&!menu.action(player,"viewPage",10,""),"Invalid page accepted");
        player.closeContainer();heart.openLastEditor(player);h.assertTrue(((HeartSettingsMenu)player.containerMenu).snapshot().getInt("InitialPage")==4,"Normal close lost settings page");
        heart.openDashboard(player);h.assertTrue(CoreEditorPosition.get(heart,player.getUUID()).section()==CoreEditorPosition.Section.MODULES,"Explicit Modules navigation ignored");
        heart.openSettings(player);h.assertTrue(((HeartSettingsMenu)player.containerMenu).snapshot().getInt("InitialPage")==4,"Switching sections erased last settings page");
        h.assertTrue(CoreEditorPosition.get(heart,java.util.UUID.randomUUID()).section()==CoreEditorPosition.Section.MODULES,"Viewer navigation leaked");
        h.succeed();
    }
}
