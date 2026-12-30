package dev.sablelife.sound;

import dev.sablelife.module.VirtualModule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/** Immutable snapshot shared by successive launches from one configured module. */
public record ProjectileAudio(List<SoundTimeline.Row> flight, List<SoundTimeline.Row> flyby,
                              float distance, float minimumSpeed) {
    public static final double MIN_FLYBY_TRAVEL = 4.0;
    public static final ProjectileAudio EMPTY = new ProjectileAudio(List.of(), List.of(), 4, 10);
    public boolean silent() { return flight.isEmpty() && flyby.isEmpty(); }
    public static ProjectileAudio from(VirtualModule module) {
        if (module.type().equals("slash")) {
            // Ignore legacy flyby layers without touching the saved release or flight sounds.
            var flight = enabled(module.soundTimeline("slashFlightSound"));
            return flight.isEmpty() ? EMPTY : new ProjectileAudio(flight, List.of(), EMPTY.distance(), EMPTY.minimumSpeed());
        }
        String key = "flightSound";
        if (!module.hasSoundTimeline(key) && module.text(key).isEmpty()
                && !module.hasSoundTimeline("flybySound") && module.text("flybySound").isEmpty()) return EMPTY;
        return create(module.soundTimeline(key), module.soundTimeline("flybySound"),
                (float) module.value("flybyDistance"), (float) module.value("flybySpeed"));
    }
    private static List<SoundTimeline.Row> enabled(SoundTimeline timeline) {
        return timeline.rows().stream().filter(r -> r.enabled() && r.volume() > 0)
                .sorted(java.util.Comparator.comparingInt(SoundTimeline.Row::start)).toList();
    }
    private static ProjectileAudio create(SoundTimeline flight, SoundTimeline flyby, float distance, float speed) {
        return new ProjectileAudio(enabled(flight), enabled(flyby), Math.clamp(distance, .1f, 64f), Math.clamp(speed, 0f, 1024f));
    }
    public void save(CompoundTag tag) {
        if (silent()) return;
        var mix = new CompoundTag();
        mix.put("Flight", SoundTimeline.saveRows(flight));
        mix.put("Flyby", SoundTimeline.saveRows(flyby));
        mix.putFloat("Distance", distance);
        mix.putFloat("Speed", minimumSpeed);
        tag.put("ProjectileAudio", mix);
    }
    public static ProjectileAudio load(CompoundTag tag) {
        if (!tag.contains("ProjectileAudio")) return EMPTY;
        var mix = tag.getCompound("ProjectileAudio");
        return create(SoundTimeline.load(mix.getCompound("Flight")), SoundTimeline.load(mix.getCompound("Flyby")),
                mix.getFloat("Distance"), mix.getFloat("Speed"));
    }
    /** Segment must pass the listener, not merely start nearby or finish on approach. */
    public Vec3 pass(Vec3 from, Vec3 to, Vec3 ear) {
        return pass(from, to, ear, 0);
    }

    public Vec3 pass(Vec3 from, Vec3 to, Vec3 ear, double traveled) {
        Vec3 delta = to.subtract(from);
        double d2 = delta.lengthSqr();
        if (d2 < 1e-10 || d2 * 400 < minimumSpeed * minimumSpeed) return null;
        double u = ear.subtract(from).dot(delta) / d2;
        if (!(u > 0 && u <= 1)) return null;
        // Test the point of passage, even when one tick crosses the entire muzzle zone.
        if (traveled < MIN_FLYBY_TRAVEL && traveled + u * Math.sqrt(d2) < MIN_FLYBY_TRAVEL) return null;
        Vec3 closest = from.add(delta.scale(u));
        return ear.distanceToSqr(closest) <= distance * distance ? closest : null;
    }
}
