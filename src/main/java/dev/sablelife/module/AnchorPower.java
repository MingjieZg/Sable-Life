package dev.sablelife.module;

import dev.sablelife.attack.ModulePower;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/** Redstone trigger input. Never changes the module's effect or output geometry. */
final class AnchorPower {
    private AnchorPower() {}

    private static boolean readsCore(VirtualModule module) {
        if (module.type().equals("wireless_redstone")) return module.redstoneFaceCount() == 0;
        return ModuleLinearMovement.worldDestination(module) || module.coreModule()
                || module.type().equals("arena") || module.type().equals("blueprint_spawn")
                || TargetCastOrigin.targeted(module) || module.anchors().isEmpty();
    }

    private static ModuleAnchor input(HeartBlockEntity heart, VirtualModule module) {
        if (module.customPower()) return module.powerInput();
        if (readsCore(module)) return ModuleAnchor.create(heart, heart.getBlockPos(), Direction.UP);
        if (module.type().equals("wireless_redstone") && module.redstoneFaceInvalid(0)) return null;
        return module.anchors().getFirst();
    }

    static int strength(HeartBlockEntity heart, VirtualModule module) {
        if (!(heart.getLevel() instanceof ServerLevel level)) return 0;
        if (!module.customPower()) {
            if (module.type().equals("wireless_redstone")) return ModuleRedstone.anchorPower(heart, module);
            if (readsCore(module)) return ModulePower.controlStrength(level, heart.getBlockPos());
        }
        var mark = module.customPower() ? module.powerInput() : module.anchors().getFirst();
        if (mark == null || module.customPower() && !"valid".equals(mark.status(heart))) return 0;
        var body = mark.body(heart);
        if (body == null) return 0;
        var pos = mark.position(body);
        return !module.customPower() && module.importData().getBoolean("LegacyPower")
                ? ModulePower.signalStrength(level, pos) : ModulePower.controlStrength(level, pos);
    }

    static void describe(HeartBlockEntity heart, VirtualModule module, CompoundTag row) {
        var mark = input(heart, module);
        if (mark == null || !"valid".equals(mark.status(heart))) return;
        row.putString("PowerSource", module.customPower() ? "custom" : readsCore(module) ? "core" : "default");
        row.putLong("PowerOffset", mark.offset().asLong());
        row.putInt("PowerLevel", strength(heart, module));
    }

    static boolean available(VirtualModule module) {
        return module != null && module.known() && module.value("trigger") == 1
                && !module.type().equals("loot") && !module.type().equals("surface_field")
                && !(module.type().equals("part_break") && module.listensToPart());
    }

    static boolean preview(ServerPlayer player, HeartBlockEntity heart, VirtualModule module, int revision) {
        return MarkingSessions.showGeometryPreview(player, heart, viewer -> {
            if (heart.modules().revision() != revision || heart.modules().find(module.id()) != module) return false;
            var mark = input(heart, module);
            if (mark == null || !ModulePreviewRange.nearMark(viewer, heart, mark) || !"valid".equals(mark.status(heart))) return false;
            MarkingSessions.preview(viewer, heart, List.of(mark), false, 0x52E5EF);
            return true;
        });
    }

    static boolean start(Player player, HeartBlockEntity heart, VirtualModule module, int revision) {
        return MarkingSessions.startGeometry(player, heart, 1, "dashboard.sablelife.power_mark",
                editor -> heart.canEdit(editor) && heart.modules().revision() == revision
                        && heart.modules().find(module.id()) == module && available(module)
                        && ModuleAvailability.enabled(heart, module)
                        && (!module.type().equals("command") && !module.type().equals("blueprint_spawn")
                            || editor.canUseGameMasterBlocks()),
                (editor, marks) -> {
                    var mark = marks.getFirst();
                    if (!"valid".equals(mark.status(heart))) return false;
                    module.powerInput(mark);
                    heart.modules().changed();
                    heart.setChanged();
                    DashboardSelection.set(heart, editor.getUUID(), module.id());
                    return true;
                }, heart::openDashboard);
    }
}
