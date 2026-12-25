package dev.sablelife.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.logging.LogUtils;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.tool.client.preview.stored.BlueprintToolStoredPreviewEntry;
import dev.rew1nd.sableschematicapi.tool.client.preview.stored.BlueprintToolStoredPreviewRenderer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.sablelife.compat.photomancy.PocketBlueprintScale;
import java.util.ArrayList;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = BlueprintToolStoredPreviewRenderer.class, remap = false)
public abstract class PocketBlueprintPreviewMixin {
    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/tool/client/preview/stored/BlueprintToolStoredPreviewRenderer;createEntries(Ljava/util/List;)Ljava/util/List;"), require = 0)
    private static List<BlueprintToolStoredPreviewEntry> sablelife$previewSizes(
            List<BlueprintToolStoredPreviewEntry> entries, SableBlueprint blueprint) {
        var sizes = PocketBlueprintScale.read(blueprint);
        if (sizes.isEmpty()) return entries;
        try {
            var scaled = new ArrayList<BlueprintToolStoredPreviewEntry>(entries.size());
            for (var entry : entries) {
                var pose = new Pose3d(entry.pose());
                Double size = sizes.get(entry.data().id());
                if (size != null) pose.scale().set(size.doubleValue());
                scaled.add(new BlueprintToolStoredPreviewEntry(entry.data(), pose, entry.blocksOrigin()));
            }
            return scaled;
        } catch (RuntimeException | LinkageError failure) {
            LogUtils.getLogger().warn("Cannot scale stored schematic preview", failure);
            return entries;
        }
    }
}
