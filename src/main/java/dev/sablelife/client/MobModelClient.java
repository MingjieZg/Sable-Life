package dev.sablelife.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ItemDisplayPacket;
import dev.sablelife.module.MobModels;
import dev.sablelife.module.ModuleAnchor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.LivingEntity;
import dev.sablelife.module.ModelAppearance;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Quaternionf;
import java.util.*;

/** The detached renderer models and seats never join the level, tick AI or participate in picking. */
@EventBusSubscriber(modid=SableLife.MOD_ID,value=Dist.CLIENT)
public final class MobModelClient {
    private static final int CACHE_LIMIT = 256;
    private static final Map<Key, View> views = new LinkedHashMap<>();
    private static final Set<String> failed = new HashSet<>();
    private static ClientLevel world;
    private record Key(BlockPos pos, UUID owner, UUID module, boolean preview) {}

    private static void level(ClientLevel next) {
        if (world == next) return;
        PilotSkins.clear();
        views.clear();
        failed.clear();
        world = next;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { level(null); }

    @SubscribeEvent public static void hideMannequinName(net.neoforged.neoforge.client.event.RenderNameTagEvent event) {
        if (event.getEntity() instanceof PilotSkins.Mannequin)
            event.setCanRender(net.neoforged.neoforge.common.util.TriState.FALSE);
    }

    static void receive(ItemDisplayPacket packet) {
        level(Minecraft.getInstance().level);
        if (world == null) return;
        var data = packet.displays();
        if (data.contains("MobPreview")) {
            views.keySet().removeIf(Key::preview);
            update(packet, data.getCompound("MobPreview"), true);
            return;
        }
        var keep = new HashSet<Key>();
        var rows = data.getList("MobModels",10);
        for (int i = 0; i < Math.min(rows.size(), MobModels.LIMIT); i++) {
            var key = update(packet, rows.getCompound(i), false);
            if (key != null) keep.add(key);
        }
        views.keySet().removeIf(k -> !k.preview && k.pos.equals(packet.core())
                && k.owner.equals(packet.creature()) && !keep.contains(k));
    }

    private static Key update(ItemDisplayPacket packet, CompoundTag row, boolean preview) {
        var anchor = ModuleAnchor.load(row.getCompound("Anchor"));
        if (anchor == null || !row.hasUUID("Id") || MobModels.parse(row.getString("Model")) == null) return null;
        var key = new Key(packet.core(),packet.creature(),row.getUUID("Id"),preview);
        var view = views.remove(key);
        if (view == null || !view.sameModel(row))
            view = new View(row.getString("Model"),row.getBoolean("Seated"));
        view.anchor = anchor;
        view.data = row;
        view.expires = world.getGameTime() + (preview ? 9 : 24);
        while (views.size() >= CACHE_LIMIT) views.remove(views.keySet().iterator().next());
        views.put(key,view);
        return key;
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        var mc = Minecraft.getInstance();
        level(mc.level);
        if (world == null || views.isEmpty()) return;
        long now = world.getGameTime();
        views.values().removeIf(view -> view.expires <= now);
        var container = SubLevelContainer.getContainer(world);
        if (container == null) return;
        for (var entry : views.entrySet()) {
            var key = entry.getKey();
            var view = entry.getValue();
            if (failed.contains(view.name) || !(world.getBlockEntity(key.pos) instanceof HeartBlockEntity core)
                    || !core.creatureId().equals(key.owner)) continue;
            if (!key.preview && views.containsKey(new Key(key.pos,key.owner,key.module,true))) continue;
            var body = container.getSubLevel(view.anchor.bodyId());
            if (!(body instanceof ClientSubLevel sub) || sub.isRemoved() ||
                    world.getBlockState(view.anchor.position(body)).isAir()) continue;
            try {
                view.render(mc,event,sub,now);
            } catch (RuntimeException | LinkageError ex) {
                if (failed.size() < CACHE_LIMIT && failed.add(view.name))
                    LogUtils.getLogger().warn("Disabled Mob Model {} for this world",view.name,ex);
                view.expires = now;
            }
        }
    }

    private static final class View {
        final String name;
        final boolean seated;
        ModuleAnchor anchor;
        CompoundTag data;
        LivingEntity model;
        long expires;
        double lastTime = Double.NaN;
        float yaw, pitch;

        View(String name, boolean seated) {
            this.name = name;
            this.seated = seated;
        }

        private boolean sameModel(CompoundTag next) {
            return name.equals(next.getString("Model")) && seated==next.getBoolean("Seated")
                    && data.getInt("Kind")==next.getInt("Kind")
                    && data.getString("Skin").equals(next.getString("Skin"))
                    && data.getString("Variant").equals(next.getString("Variant"))
                    && data.getString("Job").equals(next.getString("Job"));
        }

        private void create() {
            int kind=data.getInt("Kind");
            if (name.equals("minecraft:player") && kind>=ModelAppearance.STEVE && kind<=ModelAppearance.SLIM) {
                model=new PilotSkins.Mannequin(world,kind,data.getString("Skin"));
            } else {
                var type = MobModels.resolve(name);
                if (type == null) throw new IllegalArgumentException("Unavailable mob type");
                if (!(type.create(world) instanceof Mob mob)) throw new IllegalArgumentException("Expected a mob");
                mob.setNoAi(true);
                MobVariants.apply(mob,data.getString("Variant"),data.getString("Job"));
                model=mob;
            }
            model.setSilent(true);
            if (seated) model.startRiding(new ArmorStand(world,0,0,0),true);
        }

        private float number(String key, float min, float max) {
            float n = data.getFloat(key);
            return Float.isFinite(n) ? Mth.clamp(n,min,max) : min;
        }

        // Humanoid riding poses bend the legs without lowering the hips to the seat.
        private float seatOffset() { return model.isPassenger() ? .5f : 0; }

        private void look(Vec3 pos, Quaternionf orientation, float scaleY, double time) {
            float desiredYaw = 0, desiredPitch = 0;
            if (data.contains("AimX")) {
                var diff = new Vec3(data.getDouble("AimX"),data.getDouble("AimY"),data.getDouble("AimZ")).subtract(pos);
                if (Double.isFinite(diff.lengthSqr())) {
                    var v = orientation.transformInverse(diff.toVector3f());
                    v.y -= (model.getEyeHeight() - seatOffset()) * scaleY;
                    float horizontal = number("modelYaw",0,90), vertical = number("modelPitch",0,90);
                    desiredYaw = Mth.clamp((float)Math.toDegrees(Math.atan2(-v.x,v.z)),-horizontal,horizontal);
                    desiredPitch = Mth.clamp((float)-Math.toDegrees(Math.atan2(v.y,Math.hypot(v.x,v.z))),-vertical,vertical);
                }
            }
            float step = number("modelSpeed",1,720) * (float)(Double.isNaN(lastTime) ? 0 : Mth.clamp(time-lastTime,0,5)) / 20;
            lastTime = time;
            yaw = Mth.approach(yaw,desiredYaw,step);
            pitch = Mth.approach(pitch,desiredPitch,step);
            model.yBodyRotO = model.yBodyRot = 0;
            model.yHeadRotO = model.yHeadRot = yaw;
            model.xRotO = pitch;
            model.setXRot(pitch);
        }

        void render(Minecraft mc, RenderLevelStageEvent event, ClientSubLevel sub, long now) {
            float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            var transform = sub.renderPose(partial);
            var local = anchor.position(sub).getCenter().add(number("modelX",-16,16),
                    number("modelY",-16,16),number("modelZ",-16,16));
            var pos = transform.transformPosition(local);
            var relative = pos.subtract(event.getCamera().getPosition());
            if (relative.lengthSqr() > 128 * 128) return;
            if (model == null) create();
            if (model instanceof PilotSkins.Mannequin player) player.refresh(now);
            var rotation = new Quaternionf(transform.orientation()).rotateXYZ(
                    number("displayRotX",-180,180)*Mth.DEG_TO_RAD,number("displayRotY",-180,180)*Mth.DEG_TO_RAD,
                    number("displayRotZ",-180,180)*Mth.DEG_TO_RAD);
            float sy = number("modelScaleY",.05f,8);
            model.setPos(pos);
            model.xo = pos.x; model.yo = pos.y; model.zo = pos.z;
            model.tickCount = (int)(now & 0x7fffff);
            look(pos,rotation,sy,(double)now+partial);
            // A third-party renderer may throw with an unbalanced stack. Never pass the world's stack.
            var pose = new PoseStack();
            var base = event.getPoseStack().last();
            pose.last().pose().set(base.pose());
            pose.last().normal().set(base.normal());
            pose.translate(relative.x,relative.y,relative.z);
            if (data.contains("PilotFraction",99) && relative.lengthSqr()<=64*64) {
                var head=rotation.transform(new org.joml.Vector3f(0,(model.getBbHeight()-seatOffset())*sy,0));
                pose.pushPose();
                pose.translate(head.x,head.y+.26f,head.z);
                pose.mulPose(event.getCamera().rotation());
                WorldHealthBarRenderer.draw(pose,mc.renderBuffers().bufferSource(),1.1f,.12f,number("PilotFraction",0,1),0);
                pose.popPose();
            }
            pose.mulPose(rotation);
            pose.scale(number("modelScaleX",.05f,8),sy,number("modelScaleZ",.05f,8));
            pose.translate(0,-seatOffset(),0);
            mc.getEntityRenderDispatcher().getRenderer(model).render(model,0,partial,pose,
                    mc.renderBuffers().bufferSource(),LevelRenderer.getLightColor(world, BlockPos.containing(pos)));
        }
    }

    private MobModelClient() {}
}
