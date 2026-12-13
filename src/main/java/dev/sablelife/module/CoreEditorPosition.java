package dev.sablelife.module;

import dev.sablelife.heart.HeartBlockEntity;
import java.util.*;

/** Per-viewer/core session navigation; never serialized with gameplay configuration. */
public final class CoreEditorPosition {
    public enum Section { MODULES, SETTINGS, WIRELESS, LOOT }
    public record Position(Section section,int page) {}
    public record PreviewReturn(HeartDashboardMenu.ConditionReturn conditions, UUID footArea, boolean footAreaEditor,
                                HeartDashboardMenu.StepReturn step) {
        public PreviewReturn(HeartDashboardMenu.ConditionReturn conditions, UUID footArea, boolean footAreaEditor) {
            this(conditions, footArea, footAreaEditor, null);
        }
        public PreviewReturn(HeartDashboardMenu.ConditionReturn conditions, UUID footArea) {
            this(conditions, footArea, false);
        }
    }
    private static final Map<HeartBlockEntity,Map<UUID,Position>> positions=new WeakHashMap<>();
    private static final Map<HeartBlockEntity,Map<UUID,PreviewReturn>> previews=new WeakHashMap<>();
    public static Position get(HeartBlockEntity heart,UUID viewer){return positions.getOrDefault(heart,Map.of()).getOrDefault(viewer,new Position(Section.MODULES,0));}
    public static void remember(HeartBlockEntity heart,UUID viewer,Section section,int page){
        takePreview(heart, viewer);
        positions.computeIfAbsent(heart,h->new HashMap<>()).put(viewer,new Position(section,section==Section.SETTINGS?Math.clamp(page,0,dev.sablelife.heart.HeartSettingsMenu.HIT_EFFECT_PAGE):get(heart,viewer).page()));
    }
    public static void rememberPreview(HeartBlockEntity heart, UUID viewer, PreviewReturn destination) {
        previews.computeIfAbsent(heart, ignored -> new HashMap<>()).put(viewer, destination);
    }
    public static PreviewReturn takePreview(HeartBlockEntity heart, UUID viewer) {
        var viewers = previews.get(heart);
        if (viewers == null) return null;
        var destination = viewers.remove(viewer);
        if (viewers.isEmpty()) previews.remove(heart);
        return destination;
    }
    private CoreEditorPosition(){}
}
