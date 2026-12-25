package dev.sablelife.module;

import net.minecraft.network.RegistryFriendlyByteBuf;

/** Cosmetic settings. Disabled packets keep the original wire layout. */
public record SurfaceSpread(double distance, double speed, double amount, double lift, double slowdown, boolean fade) {
    public static final SurfaceSpread OFF = new SurfaceSpread(0, 60, 100, .05, 0, true);

    public SurfaceSpread {
        distance = Math.clamp(Double.isFinite(distance) ? distance : 0, 0, 128);
        speed = Math.clamp(Double.isFinite(speed) ? speed : 60, 1, 300);
        amount = Math.clamp(Double.isFinite(amount) ? amount : 100, 0, 100);
        lift = Double.isFinite(lift) ? Math.clamp(lift, 0, 2) : .05;
        slowdown = Math.clamp(Double.isFinite(slowdown) ? slowdown : 0, 0, 100);
    }

    public static SurfaceSpread of(VirtualModule m) {
        if (m.value("surfaceSpread") == 0) return OFF;
        return new SurfaceSpread(m.value("spreadDistance"), m.value("spreadSpeed"),
                m.value("spreadAmount"), m.value("surfaceLift"), m.value("spreadSlowdown"),
                m.value("spreadFade") != 0);
    }

    public void write(RegistryFriendlyByteBuf b) {
        if (distance == 0) return;
        // Match the dashboard's two decimals without sending five doubles per particle.
        b.writeShort((int)Math.round(distance * 100)).writeShort((int)Math.round(speed * 100))
                .writeShort((int)Math.round(amount * 100)).writeByte((int)Math.round(lift * 100))
                .writeShort((int)Math.round(slowdown * 100)).writeBoolean(fade);
    }

    public static SurfaceSpread read(RegistryFriendlyByteBuf b) {
        return b.isReadable() ? new SurfaceSpread(b.readUnsignedShort()/100., b.readUnsignedShort()/100.,
                b.readUnsignedShort()/100., b.readUnsignedByte()/100., b.readUnsignedShort()/100., b.readBoolean()) : OFF;
    }
}
