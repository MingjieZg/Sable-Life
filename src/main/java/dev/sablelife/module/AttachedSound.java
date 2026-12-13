package dev.sablelife.module;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablelife.SableLife;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Each cue owns its attachment, including while waiting for its timeline start. */
public record AttachedSound(ModuleNetworking.ModuleSound sound, ResourceLocation dimension, Anchor anchor)
        implements CustomPacketPayload {
    public static final Type<AttachedSound> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "attached_sound"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AttachedSound> CODEC = StreamCodec.of((buf, packet) -> {
        ModuleNetworking.ModuleSound.CODEC.encode(buf, packet.sound);
        buf.writeResourceLocation(packet.dimension);
        buf.writeUUID(packet.anchor.bodyId);
        buf.writeVec3(packet.anchor.offset);
    }, buf -> new AttachedSound(ModuleNetworking.ModuleSound.CODEC.decode(buf), buf.readResourceLocation(),
            new Anchor(buf.readUUID(), buf.readVec3())));

    @Override public Type<AttachedSound> type() { return TYPE; }

    public record Anchor(UUID bodyId, Vec3 offset) {
        static Anchor capture(SubLevel body, Vec3 world) {
            if (body == null || body.isRemoved()) return null;
            Vec3 local = body.logicalPose().transformPositionInverse(world);
            return new Anchor(body.getUniqueId(), local.subtract(body.getPlot().getCenterBlock().getCenter()));
        }

        public Vec3 resolve(Level level) {
            var container = SubLevelContainer.getContainer(level);
            var body = container == null ? null : container.getSubLevel(bodyId);
            if (body == null || body.isRemoved()) return null;
            var position = body.logicalPose().transformPosition(body.getPlot().getCenterBlock().getCenter().add(offset));
            return Double.isFinite(position.lengthSqr()) ? position : null;
        }
    }
}
