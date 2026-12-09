package dev.sablelife.module;

import dev.sablelife.SableLife;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** One preview's selected landing points, with the item sent only when its model changes. */
public record MineItemPreviewPacket(ResourceLocation dimension, UUID module, @Nullable CompoundTag item,
                                    float scale, Quaternionf rotation, List<Vec3> positions) implements CustomPacketPayload {
    public static final int MAX_POSITIONS = 3;
    public static final int MAX_MODEL_BYTES = 128 * 1024;
    private static final int MAX_COORDINATE = 30_000_000;
    public static final Type<MineItemPreviewPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "mine_item_preview"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MineItemPreviewPacket> CODEC =
            StreamCodec.of(MineItemPreviewPacket::encode, MineItemPreviewPacket::decode);

    public MineItemPreviewPacket {
        Objects.requireNonNull(dimension);
        Objects.requireNonNull(module);
        positions = List.copyOf(positions);
        float rotationLength = rotation.lengthSquared();
        if (!(scale >= .05F && scale <= 4F) || !(rotationLength >= .99F && rotationLength <= 1.01F)
                || positions.size() > MAX_POSITIONS || positions.stream().anyMatch(point -> !validPoint(point))) {
            throw new IllegalArgumentException("Invalid mine item preview geometry");
        }
        rotation = new Quaternionf(rotation);
        if (item != null) {
            if (item.isEmpty() || item.sizeInBytes() > MAX_MODEL_BYTES) {
                throw new IllegalArgumentException("Invalid mine item preview model");
            }
            item = item.copy();
        }
    }

    private static boolean validPoint(Vec3 point) {
        return Math.abs(point.x) <= MAX_COORDINATE && Math.abs(point.y) <= MAX_COORDINATE
                && Math.abs(point.z) <= MAX_COORDINATE;
    }

    private static void encode(RegistryFriendlyByteBuf buffer, MineItemPreviewPacket packet) {
        buffer.writeResourceLocation(packet.dimension);
        buffer.writeUUID(packet.module);
        buffer.writeFloat(packet.scale);
        buffer.writeFloat(packet.rotation.x);
        buffer.writeFloat(packet.rotation.y);
        buffer.writeFloat(packet.rotation.z);
        buffer.writeFloat(packet.rotation.w);
        buffer.writeVarInt(packet.positions.size());
        for (var point : packet.positions) {
            buffer.writeDouble(point.x);
            buffer.writeDouble(point.y);
            buffer.writeDouble(point.z);
        }
        buffer.writeBoolean(packet.item != null);
        if (packet.item != null) {
            int start = buffer.writerIndex();
            buffer.writeNbt(packet.item);
            if (buffer.writerIndex() - start > MAX_MODEL_BYTES) {
                throw new EncoderException("Mine item preview model exceeds wire limit");
            }
        }
    }

    private static MineItemPreviewPacket decode(RegistryFriendlyByteBuf buffer) {
        var dimension = buffer.readResourceLocation();
        var module = buffer.readUUID();
        float scale = buffer.readFloat();
        var rotation = new Quaternionf(buffer.readFloat(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat());
        int count = buffer.readVarInt();
        if (count < 0 || count > MAX_POSITIONS) throw new DecoderException("Invalid mine item preview point count");
        var positions = new ArrayList<Vec3>(count);
        for (int index = 0; index < count; index++) {
            positions.add(new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()));
        }
        CompoundTag item = null;
        if (buffer.readBoolean()) {
            if (buffer.readableBytes() > MAX_MODEL_BYTES) {
                throw new DecoderException("Mine item preview model exceeds wire limit");
            }
            if (!(buffer.readNbt(new NbtAccounter(MAX_MODEL_BYTES, 500)) instanceof CompoundTag tag)) {
                throw new DecoderException("Invalid mine item preview model");
            }
            item = tag;
        }
        try {
            return new MineItemPreviewPacket(dimension, module, item, scale, rotation, positions);
        } catch (IllegalArgumentException invalid) {
            throw new DecoderException("Invalid mine item preview", invalid);
        }
    }

    @Override
    public Type<MineItemPreviewPacket> type() {
        return TYPE;
    }
}
