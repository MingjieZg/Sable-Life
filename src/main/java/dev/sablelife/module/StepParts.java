package dev.sablelife.module;

import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.ManualFootProtection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** One independent list per module. Anchor offsets travel with blueprints, but detection uses the whole body. */
public final class StepParts {
    public static final int LIMIT = ManualFootProtection.LIMIT;
    public static final String NAME_TAG = "StepName";

    private StepParts() {}

    public static boolean validName(String name) {
        return name.length() <= ManualFootProtection.NAME_LIMIT && name.codePoints().noneMatch(Character::isISOControl);
    }

    private static boolean editable(HeartBlockEntity heart, Player player, VirtualModule m) {
        return m != null && m.type().equals(VirtualModule.STEP_ASSIST) && m.value("stepScope") == 1
                && heart.modules().find(m.id()) == m && ModuleAvailability.enabled(heart, m) && heart.canEdit(player);
    }

    public static boolean reopen(HeartBlockEntity heart, Player player, HeartDashboardMenu.StepReturn destination) {
        if (!editable(heart, player, heart.modules().find(destination.module()))) return false;
        DashboardSelection.set(heart, player.getUUID(), destination.module());
        heart.openDashboard(player);
        if (!(player.containerMenu instanceof HeartDashboardMenu menu)) return false;
        menu.revealStepPart(destination);
        menu.broadcastChanges();
        return true;
    }

    static boolean edit(HeartBlockEntity heart, Player player, VirtualModule m, String key, double value, String text) {
        if (!editable(heart, player, m) || !Double.isFinite(value) || value != Math.rint(value)) return false;
        var entries = new ArrayList<>(m.anchors());
        int index = (int)value;
        if (index == -1 && key.equals("import") && text.isEmpty()) {
            var attached = SableBodyProbe.inspect(heart.getLevel(), heart.getBlockPos()).connectedBodies();
            int old = entries.size();
            for (var area : heart.terrainSettings().footAreas()) {
                if (entries.size() == LIMIT) break;
                var anchor = area.first();
                if (!attached.contains(anchor.bodyId()) || contains(entries, anchor.bodyId())) continue;
                entries.add(anchor);
                m.stepName(anchor.bodyId(), area.name());
            }
            if (entries.size() == old) {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("dashboard.sablelife.step_no_import"), true);
                return false;
            }
        } else if (key.equals("mark") && text.isEmpty()) {
            if (index < -1 || index >= entries.size() || index == -1 && entries.size() >= LIMIT) return false;
            int revision = heart.modules().revision();
            int row = index == -1 ? entries.size() : index;
            return MarkingSessions.startGeometry(player, heart, 1, "dashboard.sablelife.step_mark",
                    editor -> revision == heart.modules().revision() && editable(heart, editor, m),
                    (editor, points) -> {
                        var point = points.getFirst();
                        if (index < 0) {
                            if (contains(entries, point.bodyId())) return false;
                            entries.add(point);
                            m.anchors(entries);
                        } else if (!m.replaceStoredAnchor("Anchors", index, point)) return false;
                        changed(heart);
                        // The immediate reopen only runs in editor range. Otherwise the next visit consumes it.
                        rememberPart(heart, editor, m, point.bodyId());
                        return true;
                    }, editor -> {
                        var current = m.anchors();
                        reopen(heart, editor, new HeartDashboardMenu.StepReturn(m.id(),
                                row < current.size() ? current.get(row).bodyId() : null));
                    });
        } else {
            if (index < 0 || index >= entries.size()) return false;
            var anchor = entries.get(index);
            if (key.equals("rename") && validName(text)) m.stepName(anchor.bodyId(), text);
            else if (key.equals("remove") && text.isEmpty()) entries.remove(index);
            else if (key.equals("preview") && text.isEmpty() && player instanceof ServerPlayer server) {
                boolean shown = MarkingSessions.showGeometryPreview(server, heart, viewer -> {
                    var body = anchor.body(heart);
                    return body != null && !body.isRemoved() && heart.modules().find(m.id()) == m && m.anchors().contains(anchor)
                            && SableBodyProbe.connected(heart.getLevel(), heart.getBlockPos(), anchor.bodyId())
                            && ManualFootProtection.previewPart(viewer, body);
                });
                if (shown) rememberPart(heart, player, m, anchor.bodyId());
                return shown;
            } else return false;
        }
        m.anchors(entries);
        changed(heart);
        return true;
    }

    private static void rememberPart(HeartBlockEntity heart, Player player, VirtualModule module, UUID body) {
        var destination = new HeartDashboardMenu.StepReturn(module.id(), body);
        CoreEditorPosition.rememberPreview(heart, player.getUUID(),
                new CoreEditorPosition.PreviewReturn(null, null, false, destination));
    }

    private static boolean contains(List<ModuleAnchor> entries, UUID id) {
        return entries.stream().anyMatch(anchor -> anchor.bodyId().equals(id));
    }

    private static void changed(HeartBlockEntity heart) {
        heart.modules().changed();
        heart.setChanged();
    }
}
