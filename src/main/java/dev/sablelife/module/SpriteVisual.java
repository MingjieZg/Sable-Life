package dev.sablelife.module;

import dev.sablelife.SableLife;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/** Independent optional payload. The original pattern indices and codec stay unchanged. */
public record SpriteVisual(ResourceLocation dimension, UUID id, ModuleAnchor anchor, String texture,
        Vec3 offset, float size, float roll, float opacity, int color, boolean bright, boolean billboard,
        int period, float range, Phase phase) implements AttachedVisual {
    public static final double DEFAULT_SIZE = .4;
    public static final String EDIT = "spriteLayout";
    public static final int EDIT_LIMIT = SpriteVisual.MAX_ID + 1 + 20;

    public record Selection(String id, double width, double height) {
        public String encoded() { return height + "|" + id; }

        public static boolean validSide(double side) { return side >= .05 && side <= 8; }

        public static Selection parse(double width, String text) {
            if (text == null || text.length() > EDIT_LIMIT || !validSide(width)) return null;
            int split = text.indexOf('|');
            if (split < 1 || split > 20) return null;
            String id = text.substring(split + 1);
            if (id.isEmpty() || !validId(id)) return null;
            try {
                double height = Double.parseDouble(text.substring(0, split));
                return validSide(height) ? new Selection(id, width, height) : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
    }

    public enum Phase { HOLD, CLOSE, PREVIEW }
    public static final int PATTERN = 10, MAX_ID = 80, LEASE = 65, PREVIEW_TICKS = 100;
    public static final String DOT = "sablelife:energy_dot";
    public static final List<String> BUILTINS = List.of(DOT, "sablelife:light_ring", "sablelife:starburst", "sablelife:symbol_bolt");
    public static final int CUSTOM = BUILTINS.size();
    private static final Pattern SAFE = Pattern.compile("[a-z0-9_-]+:[a-z0-9_-]+(?:/[a-z0-9_-]+)*");
    public static final Type<SpriteVisual> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"attached_sprite"));
    public static final StreamCodec<RegistryFriendlyByteBuf,SpriteVisual> CODEC = StreamCodec.of((b,p) -> {
        b.writeResourceLocation(p.dimension); b.writeUUID(p.id); b.writeUUID(p.anchor.bodyId());
        b.writeBlockPos(p.anchor.offset()); b.writeEnum(p.anchor.face()); b.writeUtf(p.texture, MAX_ID);
        b.writeDouble(p.offset.x); b.writeDouble(p.offset.y); b.writeDouble(p.offset.z);
        b.writeFloat(p.size); b.writeFloat(p.roll); b.writeFloat(p.opacity); b.writeInt(p.color);
        b.writeBoolean(p.bright); b.writeBoolean(p.billboard); b.writeVarInt(p.period); b.writeFloat(p.range); b.writeEnum(p.phase);
    }, b -> new SpriteVisual(b.readResourceLocation(), b.readUUID(),
            new ModuleAnchor(b.readUUID(), b.readBlockPos(), b.readEnum(Direction.class)), b.readUtf(MAX_ID),
            new Vec3(b.readDouble(),b.readDouble(),b.readDouble()), b.readFloat(),b.readFloat(),b.readFloat(),b.readInt(),
            b.readBoolean(),b.readBoolean(),b.readVarInt(),b.readFloat(),b.readEnum(Phase.class)));

    public static boolean builtin(String id) { return BUILTINS.contains(id); }

    public static boolean validId(String id) {
        return id != null && id.length() <= MAX_ID && (id.isEmpty() || SAFE.matcher(id).matches());
    }

    public boolean valid() {
        var pos = anchor.offset();
        return validId(texture) && !texture.isEmpty() && Math.abs((long)pos.getX()) <= 4096
                && Math.abs((long)pos.getY()) <= 4096 && Math.abs((long)pos.getZ()) <= 4096
                && Math.abs(offset.x) <= 8 && Math.abs(offset.y) <= 8 && Math.abs(offset.z) <= 8
                && size >= .05F && size <= 8 && Math.abs(roll) <= 180 && opacity >= 0 && opacity <= 1
                && color >= 0 && color <= 0xffffff && period >= 0 && period <= 200 && range >= 1 && range <= 256;
    }

    // Keep the square packet for peers without the optional rectangle channel.
    public record Rectangle(SpriteVisual sprite, float height) implements CustomPacketPayload {
        public static final Type<Rectangle> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "sprite_rect"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Rectangle> CODEC = StreamCodec.of((buf, p) -> {
            SpriteVisual.CODEC.encode(buf, p.sprite);
            buf.writeFloat(p.height);
        }, buf -> new Rectangle(SpriteVisual.CODEC.decode(buf), buf.readFloat()));

        @Override public Type<Rectangle> type() { return TYPE; }
    }

    public static String selectedTexture(VirtualModule m) {
        int choice = (int)m.value("spriteTexture");
        return choice == CUSTOM ? m.text("spriteId") : BUILTINS.get(choice);
    }

    public static SpriteVisual create(ResourceLocation dimension, UUID id, VirtualModule m, Phase phase) {
        String texture = selectedTexture(m);
        var rgb = ModuleColors.vector(m, "visualColor");
        int color = Math.round(rgb.x*255)<<16 | Math.round(rgb.y*255)<<8 | Math.round(rgb.z*255);
        return new SpriteVisual(dimension, id, m.anchors().getFirst(), texture.isEmpty() ? DOT : texture,
                new Vec3(m.value("spriteX"),m.value("spriteY"),m.value("spriteZ")),
                (float)m.value("spriteSize"), (float)m.value("spriteRoll"), (float)m.value("spriteOpacity"), color,
                m.value("spriteBright")==1, m.value("spriteFacing")==1,
                m.value("spriteAnimation")==1 ? (int)m.value("spritePeriod") : 0, (float)m.value("shockRange"), phase);
    }

    public Vec3 localPoint(dev.ryanhcode.sable.sublevel.SubLevel body) {
        return ModuleHealthBar.localPoint(anchor, body, .025).add(offset);
    }

    public SpriteVisual close() {
        return new SpriteVisual(dimension,id,anchor,texture,offset,size,roll,opacity,color,bright,billboard,period,range,Phase.CLOSE);
    }

    @Override public Type<SpriteVisual> type() { return TYPE; }
}
