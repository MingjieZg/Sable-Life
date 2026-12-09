package dev.sablelife.client;

import com.mojang.math.Transformation;
import dev.sablelife.SableLife;
import dev.sablelife.mixin.RespawnDisplayAccess;
import dev.sablelife.module.MineItemPreviewPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.UUID;

/** Uses vanilla item display geometry as a short-lived overlay for the previewing player. */
@EventBusSubscriber(modid = SableLife.MOD_ID, value = Dist.CLIENT)
public final class MineItemPreviewClient {
    private static final int VISIBLE_TICKS = 6;
    private static final int RETAINED_TICKS = 120;
    private static final double RENDER_RANGE_SQUARED = 256 * 256;

    private record Preview(ClientLevel world, UUID module, Display.ItemDisplay model, float scale, Quaternionf rotation,
                           List<Vec3> positions, long visibleThrough, long retainThrough) {}

    private static @Nullable Preview preview;

    private MineItemPreviewClient() {}

    public static void receive(MineItemPreviewPacket packet) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(packet.dimension())) return;
        long now = level.getGameTime();
        var existing = preview;
        Display.ItemDisplay model;
        if (packet.item() != null) {
            model = createModel(level, packet.item());
        } else if (existing != null && existing.world == level && existing.module.equals(packet.module())
                && now <= existing.retainThrough) {
            model = existing.model;
        } else {
            preview = null;
            return;
        }
        if (model == null) {
            preview = null;
            return;
        }
        if (existing == null || existing.model != model || existing.scale != packet.scale()
                || !existing.rotation.equals(packet.rotation())) {
            var transform = new Transformation(new Vector3f(), packet.rotation(),
                    new Vector3f(packet.scale()), new Quaternionf());
            ((RespawnDisplayAccess) (Object) model).sablelife$transform(transform);
            model.tick();
        }
        var renderState = model.itemRenderState();
        preview = renderState == null || renderState.itemStack().isEmpty() ? null
                : new Preview(level, packet.module(), model, packet.scale(), packet.rotation(),
                        packet.positions(), now + VISIBLE_TICKS, now + RETAINED_TICKS);
    }

    private static @Nullable Display.ItemDisplay createModel(ClientLevel level, CompoundTag item) {
        var tag = new CompoundTag();
        tag.put("item", item);
        tag.putString("item_display", "fixed");
        var model = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level);
        try {
            model.load(tag);
            return model;
        } catch (RuntimeException invalidItem) {
            return null;
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var level = Minecraft.getInstance().level;
        var current = preview;
        if (current != null && (level != current.world || level.getGameTime() > current.retainThrough)) preview = null;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        var current = preview;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || current == null) return;
        var client = Minecraft.getInstance();
        var level = client.level;
        if (level != current.world || level.getGameTime() > current.visibleThrough) return;
        var camera = event.getCamera().getPosition();
        var buffers = client.renderBuffers().bufferSource();
        for (var point : current.positions) {
            var offset = point.subtract(camera);
            if (offset.lengthSqr() > RENDER_RANGE_SQUARED) continue;
            client.getEntityRenderDispatcher().render(current.model, offset.x, offset.y, offset.z, 0F, 1F,
                    event.getPoseStack(), buffers, LightTexture.FULL_BRIGHT);
        }
    }
}
