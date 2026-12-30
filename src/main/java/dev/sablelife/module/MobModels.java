package dev.sablelife.module;

import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

/** Authoring stays in VirtualModule. Only wounded pilots need a world-save entry. */
public final class MobModels {
    public static final int ID_LIMIT = 80, LIMIT = 16;
    public static final String HEALTH = "PilotHealth";
    private static final ResourceLocation PULSE = ResourceLocation.fromNamespaceAndPath("sablelife","pilot_death");
    private static final List<String> TRANSFORM = List.of("modelX","modelY","modelZ","displayRotX","displayRotY",
            "displayRotZ","modelScaleX","modelScaleY","modelScaleZ","modelYaw","modelPitch","modelSpeed");
    private static final Set<String> TRACKING = Set.of("facingSource","facingSensor","target","facingRange",
            "facingCreative","lineOfSight","modelYaw","modelPitch","modelSpeed");
    private final Map<UUID, Float> health = new HashMap<>();
    private List<VirtualModule> models;
    private boolean sent;
    private long nextSync;

    public static ResourceLocation parse(String text) {
        if (text == null || text.isBlank() || text.length() > ID_LIMIT) return null;
        var id = ResourceLocation.tryParse(text);
        return id != null && !id.getPath().isEmpty() && id.toString().length() <= ID_LIMIT ? id : null;
    }

    public static boolean available(VirtualModule m) {
        return m.value("modelKind") != ModelAppearance.MOB || resolve(m.text("modelMob")) != null;
    }

    public static EntityType<?> resolve(String name) {
        var id = parse(name);
        var type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        return type != null && type != EntityType.PLAYER && type != EntityType.ARMOR_STAND
                && type != dev.sablelife.SableLife.ENTITY_HITBOX.get()
                && DefaultAttributes.hasSupplier(type) ? type : null;
    }

    public static boolean visible(VirtualModule m, String key, boolean control) {
        if (key.startsWith("pilot") || key.startsWith("hitbox"))
            return !control && (key.equals("pilotBox") || m.value("pilotBox") == 1
                    && (!key.equals("pilotChannel") || m.value("pilotDeath") == 2));
        if (!ModelAppearance.visible(m,key)) return false;
        if (TRACKING.contains(key))
            return m.value("modelTrack") == 1 && (m.value("facingSource") != 1
                    || !key.equals("target") && !key.equals("facingRange"));
        return true;
    }

    public static Vec3 offset(VirtualModule m) {
        return new Vec3(m.value("modelX"), m.value("modelY"), m.value("modelZ"));
    }

    public float hp(VirtualModule m) {
        float maximum = (float)m.value("pilotHealth");
        return Math.min(maximum, health.getOrDefault(m.id(), maximum));
    }

    void invalidate() { models = null; nextSync = 0; }
    public void reset() { invalidate(); health.clear(); }

    public CompoundTag save() {
        var tag = new CompoundTag();
        health.forEach((id, hp) -> tag.putFloat(id.toString(), hp));
        return tag;
    }

    public void load(CompoundTag tag, HeartModules modules) {
        reset();
        for (var m : modules.all()) {
            String key = m.id().toString();
            if (!m.type().equals(VirtualModule.MOB_MODEL) || !tag.contains(key, 99)) continue;
            float value = tag.getFloat(key);
            if (Float.isFinite(value) && value >= 0) health.put(m.id(), Math.min(value, hp(m)));
        }
    }

    private List<VirtualModule> models(HeartBlockEntity core) {
        if (models == null) {
            models = core.modules().all().stream().filter(m -> m.type().equals(VirtualModule.MOB_MODEL)).toList();
            if (!health.isEmpty()) health.keySet().removeIf(id -> core.modules().find(id) == null);
        }
        return models;
    }

    private boolean active(HeartBlockEntity core, VirtualModule m) {
        return m.enabled() && hp(m) > 0 && available(m) && HeartModules.triggered(m, core);
    }

    /** Existing receivers keep priority under the server's shared hitbox cap. */
    public void appendPilots(HeartBlockEntity core, List<VirtualModule> selected, int max) {
        if (selected.size() >= max || models(core).isEmpty() || !ModuleAvailability.enabled(core,"entity_hitbox")) return;
        int count = 0;
        for (var m : models) {
            if (!active(core,m)) continue;
            if (++count > LIMIT) break;
            if (m.value("pilotBox") == 1) selected.add(m);
            if (selected.size() >= max) break;
        }
    }

    /** Called once per settled receiver hit after shared immunity and duplicate filtering. */
    public float hurt(HeartBlockEntity core, VirtualModule m, float damage, DamageSource source) {
        if (!(core.getLevel() instanceof ServerLevel) || core.isControlCore()
                || core.health().state() != HeartState.ALIVE || !m.type().equals(VirtualModule.MOB_MODEL)
                || m.value("pilotBox") != 1 || !active(core,m) || damage <= 0 || !Float.isFinite(damage)) return 0;
        float before = hp(m);
        float after = (float)Math.max(0, before - damage * m.value("pilotMultiplier"));
        if (after == before) return 0;
        health.put(m.id(), after);
        if (m.value("pilotBar")==1) nextSync=0;
        core.setChanged();
        if (after == 0) {
            nextSync = 0;
            if (m.value("pilotDeath") == 1) core.pilotDeath(source);
            else if (m.value("pilotDeath") == 2)
                core.wireless().queueModulePulse(PULSE, (int)m.value("pilotChannel"), 15, 4);
        }
        return before - after;
    }

    private static CompoundTag row(HeartBlockEntity core, VirtualModule m, boolean track) {
        var row = new CompoundTag();
        var anchor = m.anchors().getFirst();
        row.putUUID("Id",m.id());
        row.put("Anchor",anchor.save());
        ModelAppearance.write(m,row);
        if (!core.isControlCore() && m.value("pilotBox")==1 && m.value("pilotBar")==1) {
            float max=(float)m.value("pilotHealth");
            row.putFloat("PilotFraction",track ? core.modules().mobModels.hp(m)/max : 1);
        }
        row.putBoolean("Seated",m.value("modelSeated") == 1);
        for (var key : TRANSFORM) row.putFloat(key,(float)m.value(key));


        if (track && m.value("modelTrack") == 1 && core.getLevel() instanceof ServerLevel level) {
            var body = anchor.body(core);
            var origin = body.logicalPose().transformPosition(anchor.position(body).getCenter().add(offset(m)));
            var target = ModuleAutoFacing.selectTarget(level,core,m,origin);
            if (target != null) {
                var point = target.getEyePosition();
                row.putDouble("AimX",point.x);
                row.putDouble("AimY",point.y);
                row.putDouble("AimZ",point.z);
            }
        }
        return row;
    }

    public void tick(HeartBlockEntity core) {
        if (!(core.getLevel() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (models(core).isEmpty() && !sent || now < nextSync) return;
        nextSync = now + 5;
        if (level.players().isEmpty()) return;
        var center = SableBodyProbe.toWorld(level,core.getBlockPos().getCenter());
        var viewers = level.players().stream().filter(p ->
                SableBodyProbe.toWorld(level,p.position()).distanceToSqr(center) < 128 * 128).toList();
        if (viewers.isEmpty()) return;
        var rows = new ListTag();
        boolean tracking = false;
        for (var m : models) {
            if (!active(core,m)) continue;
            tracking |= m.value("modelTrack") == 1;
            rows.add(row(core,m,true));
            if (rows.size() == LIMIT) break;
        }
        if (!tracking) nextSync = now + 10;
        if (rows.isEmpty() && !sent) return;
        sent = !rows.isEmpty();
        var data = new CompoundTag();
        data.put("MobModels",rows);
        var packet = new ItemDisplayPacket(core.getBlockPos(),core.creatureId(),data);
        viewers.forEach(player -> PacketDistributor.sendToPlayer(player,packet));
    }

    static void preview(ServerPlayer player, HeartBlockEntity core, VirtualModule m) {
        if (m.anchors().size() != 1 || !m.anchors().getFirst().status(core).equals("valid")) return;
        if (!available(m)) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("dashboard.sablelife.model_missing",m.text("modelMob")),true);
            return;
        }
        var data = new CompoundTag();
        data.put("MobPreview",row(core,m,false));
        PacketDistributor.sendToPlayer(player,new ItemDisplayPacket(core.getBlockPos(),core.creatureId(),data));
        if (!core.isControlCore() && m.value("pilotBox") == 1)
            dev.sablelife.combat.EntityHitboxes.preview(player,core,m);
    }
}
