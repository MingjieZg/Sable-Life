package dev.sablelife.testing;

import com.mojang.datafixers.util.Either;
import dev.sablelife.module.ModuleColors;
import dev.sablelife.module.ModuleDistortionTrail;
import dev.sablelife.module.ModuleFields;
import dev.sablelife.module.ModulePreset;
import dev.sablelife.module.VirtualModule;
import dev.sablelife.module.WingtipTrailPacket;
import dev.sablelife.module.WingtipTrailSyncPacket;
import dev.sablelife.module.WingtipTrailTintPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder("sablelife_control_tests")
@PrefixGameTestTemplate(false)
public final class WingtipTrailSyncGameTests {
    @GameTest(template = "combat", batch = "trail_wingtip_sync_codec")
    public static void WingtipSyncCodecChecksTheClockAndLocalMark(GameTestHelper h) {
        var emitter = UUID.randomUUID();
        var body = UUID.randomUUID();
        var segment = new WingtipTrailPacket(h.getLevel().dimension().location(), emitter,
                new Vec3(0, 32, 0), new Vec3(4, 32, 0), .08f, 160, .65f, 64);
        var point = new Vec3(6_400_000.5, 60, 6_400_000.55);
        var stamped = new WingtipTrailSyncPacket(segment, body, point, 129, 130);
        var roundTrip = roundTrip(h, stamped);
        h.assertTrue(roundTrip.valid() && roundTrip.equals(stamped), "Clocked wingtip segment changed on the wire");

        var invalid = List.of(
                new WingtipTrailSyncPacket(segment, body, point, -1, 0),
                new WingtipTrailSyncPacket(segment, body, point, 130, 129),
                new WingtipTrailSyncPacket(segment, body, point, 129, 131),
                new WingtipTrailSyncPacket(segment, body, new Vec3(30_000_001, 0, 0), 129, 130),
                new WingtipTrailSyncPacket(segment, body, new Vec3(Double.NaN, 0, 0), 129, 130));
        h.assertTrue(invalid.stream().map(packet -> roundTrip(h, packet)).noneMatch(WingtipTrailSyncPacket::valid),
                "Invalid frame span or local coordinates survived wire validation");
        h.succeed();
    }

    private static WingtipTrailSyncPacket roundTrip(GameTestHelper h, WingtipTrailSyncPacket packet) {
        return roundTrip(h, WingtipTrailSyncPacket.CODEC, packet);
    }

    @GameTest(template = "combat", batch = "trail_wingtip_tint")
    public static void TintCodecPreservesColorForBothSegmentShapes(GameTestHelper h) {
        var segment = new WingtipTrailPacket(h.getLevel().dimension().location(), UUID.randomUUID(),
                new Vec3(0, 32, 0), new Vec3(4, 32, 0), .08f, 160, .65f, 64);
        var synced = new WingtipTrailSyncPacket(segment, UUID.randomUUID(), new Vec3(1, 2, 3), 19, 20);
        for (int rgb : new int[]{0, 0x1234AB, WingtipTrailPacket.DEFAULT_RGB}) {
            var plain = segment.withRgb(rgb);
            var stamped = synced.withRgb(rgb);
            var plainTint = new WingtipTrailTintPacket(Either.left(plain));
            var syncTint = new WingtipTrailTintPacket(Either.right(stamped));
            h.assertTrue(plain.valid() && stamped.valid()
                            && roundTrip(h, WingtipTrailTintPacket.CODEC, plainTint).equals(plainTint)
                            && roundTrip(h, WingtipTrailTintPacket.CODEC, syncTint).equals(syncTint),
                    "A tinted payload lost RGB or segment data");
            h.assertTrue(roundTrip(h, WingtipTrailPacket.CODEC, plain).equals(segment)
                            && roundTrip(h, WingtipTrailSyncPacket.CODEC, stamped).equals(synced),
                    "A legacy wingtip packet did not preserve its original white format");
        }
        h.assertTrue(!segment.withRgb(-1).valid() && !synced.withRgb(0x1000000).valid(),
                "Invalid 24-bit colors passed validation");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "trail_wingtip_tint")
    public static void LegacySettingsDefaultToWhiteAndCustomColorSurvivesReload(GameTestHelper h) {
        String key = ModuleFields.WINGTIP_TRAIL_COLOR;
        var module = new VirtualModule("distortion_trail");
        module.edit("trailStyle", 1, "");
        var old = module.save();
        var settings = old.getCompound("Settings");
        settings.remove(key);
        for (String suffix : List.of("Red", "Green", "Blue", "Rgb", "RgbSet")) settings.remove(key + suffix);
        var loaded = VirtualModule.load(old);
        var white = ModuleColors.vector(loaded, key);
        h.assertTrue(white.x == 1 && white.y == 1 && white.z == 1 && ModuleDistortionTrail.visible(loaded, key),
                "A saved wingtip without color settings did not load as white");
        h.assertTrue(loaded.edit(key + "Rgb", 1, "0,255,133") && !loaded.edit(key + "Rgb", 1, "0,256,133"),
                "RGB editing failed to validate the complete set of components");
        var restored = VirtualModule.load(loaded.save());
        var preset = ModulePreset.create(loaded.save());
        h.assertTrue(restored.value(key + "Rgb") == 1 && restored.value(key + "Red") == 0
                        && restored.value(key + "Green") == 255 && restored.value(key + "Blue") == 133
                        && preset.value(key + "Blue") == 133,
                "RGB did not survive saving, or an invalid write changed a component");
        restored.edit("trailStyle", 0, "");
        h.assertTrue(!ModuleDistortionTrail.visible(restored, key), "Refraction displayed a wingtip color control");
        restored.edit("trailStyle", 1, "");
        h.assertTrue(restored.value(key + "Blue") == 133, "Changing styles reset a saved color");
        h.succeed();
    }

    private static <T> T roundTrip(GameTestHelper h, StreamCodec<RegistryFriendlyByteBuf, T> codec, T packet) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            codec.encode(buffer, packet);
            T decoded = codec.decode(buffer);
            h.assertTrue(!buffer.isReadable(), "Wingtip decoder did not consume the full payload");
            return decoded;
        } finally {
            buffer.release();
        }
    }
}
