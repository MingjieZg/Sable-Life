package dev.sablelife.compat.photomancy;

import com.mojang.logging.LogUtils;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintPlaceSession;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintEvent;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import dev.rew1nd.sableschematicapi.survival.BlueprintPlacementPlan;
import dev.ryanhcode.sable.companion.math.Pose3d;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintEventRegistry;

/** Pym stores the settled size separately and applies it after placement.
 * The exported pivots already have their final spacing. Scale only the local geometry. */
public final class PocketBlueprintScale {
    private static volatile boolean enabled;

    private PocketBlueprintScale() {}

    // Pym normally applies the saved sizes at the end of the tick. Ground contact can
    // push a full-size part away before then. Adopt the same absolute scale before physics.
    public static void register() {
        if (!ModList.get().isLoaded("pym")) return;
        try {
            String bridge = PocketBlueprintScale.class.getName();
            var contract = PhotomancyApiContract.inspectOptionalBridge(PhotomancyCompatibility::bridgeBytes,
                    PhotomancyCompatibility::apiBytes, bridge, bridge + "$1");
            if (!contract.compatible()) {
                LogUtils.getLogger().warn("Skipping Pocket Sized placement: {}", contract.reason());
                return;
            }
            var resize = Class.forName("com.misterblusky9.pym.api.Pym", false, PocketBlueprintScale.class.getClassLoader())
                    .getMethod("resize");
            var request = resize.getReturnType().getMethod("request", ServerSubLevel.class);
            var type = request.getReturnType();
            var scaleTo = type.getMethod("scaleTo", double.class);
            var immediate = type.getMethod("immediate");
            var submit = type.getMethod("submit");
            var accepted = submit.getReturnType().getMethod("accepted");
            SableBlueprintEventRegistry.register(new SableBlueprintEvent() {
                @Override public ResourceLocation id() {
                    return ResourceLocation.fromNamespaceAndPath("sablelife", "pocket_placement");
                }

                @Override public void onPlaceAfterBlocks(BlueprintPlaceSession session, CompoundTag data) {
                    try {
                        var sizes = read(session.globalExtraData(), session.subLevelUuidMap().size());
                        for (var entry : sizes.entrySet()) {
                            var body = session.placedSubLevel(entry.getKey());
                            if (body == null || body.isRemoved() || entry.getValue() == 1.0) continue;
                            var pending = request.invoke(resize.invoke(null), body);
                            var scaled = scaleTo.invoke(pending, entry.getValue());
                            var result = submit.invoke(immediate.invoke(scaled));
                            if (!Boolean.TRUE.equals(accepted.invoke(result)))
                                LogUtils.getLogger().warn("Pym declined early scale for part {}: {}", entry.getKey(), result);
                        }
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                        LogUtils.getLogger().warn("Early Pym placement failed, retaining native resize", failure);
                    }
                }
            });
            enabled = true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            LogUtils.getLogger().warn("Pym immediate resize unavailable, retaining native resize", failure);
        }
    }

    public static Map<Integer, Double> read(SableBlueprint blueprint) {
        if (!enabled) return Map.of();
        try {
            return read(blueprint.globalExtraData(), blueprint.subLevels().size());
        } catch (RuntimeException | LinkageError failure) {
            LogUtils.getLogger().warn("Cannot inspect Pym blueprint metadata", failure);
            return Map.of();
        }
    }

    private static Map<Integer, Double> read(CompoundTag extra, int partCount) {
        try {
            if (!extra.contains("pym:scales", Tag.TAG_COMPOUND)) return Map.of();
            if (SableBlueprintEventRegistry.events().stream().noneMatch(event -> "pym:scales".equals(event.id().toString())))
                return Map.of();
            var entries = extra.getCompound("pym:scales").getList("scales", Tag.TAG_COMPOUND);
            if (entries.size() > partCount) return Map.of();
            var sizes = new HashMap<Integer, Double>();
            for (int i = 0; i < entries.size(); i++) {
                var entry = entries.getCompound(i);
                double scale = entry.getDouble("scale");
                if (!entry.contains("id", Tag.TAG_INT) || !Double.isFinite(scale) || scale < 0.0625 || scale > 8)
                    return Map.of();
                if (sizes.put(entry.getInt("id"), scale) != null) return Map.of();
            }
            return sizes.values().stream().allMatch(value -> value == 1.0) ? Map.of() : sizes;
        } catch (RuntimeException | LinkageError failure) {
            LogUtils.getLogger().warn("Cannot read Pym blueprint sizes, keeping Photomancy geometry", failure);
            return Map.of();
        }
    }

    static Pose3d geometryPose(BlueprintPlacementPlan plan, SableBlueprint.SubLevelData part, Map<Integer, Double> sizes) {
        var pose = plan.pose(part);
        Double size = sizes.get(part.id());
        if (size != null) pose.scale().set(size.doubleValue());
        return pose;
    }

    public static BlueprintPlacementPlan alignTool(SableBlueprint blueprint, Vec3 target, double lift,
                                                    BlueprintPlacementPlan nativePlan) {
        try {
            var sizes = read(blueprint);
            if (sizes.isEmpty()) return nativePlan;
            var bounds = SpawnTemplateBridge.bounds(blueprint, nativePlan, sizes);
            var center = bounds.getCenter();
            Vec3 delta = new Vec3(target.x - center.x, target.y + lift - bounds.minY, target.z - center.z);
            if (Double.isFinite(delta.lengthSqr()))
                return BlueprintPlacementPlan.forLookTarget(blueprint, target.add(delta), lift);
        } catch (RuntimeException | LinkageError failure) {
            LogUtils.getLogger().warn("Cannot align Pym schematic, keeping Photomancy placement", failure);
        }
        return nativePlan;
    }
}
