package dev.sablelife.module;

import net.minecraft.nbt.CompoundTag;
import java.util.List;
import java.util.UUID;

/** Portable configuration, without source-body positions or other modules' identities. */
public final class ModulePreset {
    public static final int MAX_TEXT=65536;
    public static CompoundTag portable(CompoundTag source){
        var tag=source.copy();
        ChatControl.sanitizePortable(tag);
        for(String key:List.of("Id","CopySourceId","GyroDown","Anchors","ParticleAreaAnchors","ParticlePointAnchors","WatchedPart","ArenaCenter","ImportSource","ImportData","RewardOwner","Invalidated","Detached",
                ArmorWeakPoint.RECTANGLE_ANCHORS, VirtualModule.ARMOR_RECTANGLE_INVALIDATED, VirtualModule.ARMOR_RECTANGLE_DETACHED)) tag.remove(key);
        // Portable presets retain the input requirement, never a foreign structure UUID.
        if (tag.contains(VirtualModule.POWER_INPUT)) tag.put(VirtualModule.POWER_INPUT, new net.minecraft.nbt.ListTag());
        tag.remove("FolderPos");
        for(var move:tag.getList("Moves",10)){
            ((CompoundTag)move).remove("Actions");
            ((CompoundTag)move).remove("ActionData");
        }
        return tag;
    }
    public static VirtualModule create(CompoundTag source){
        if (!AuthoringLimits.compound(source, AuthoringLimits.MAX_PRESET_BYTES)) throw new IllegalArgumentException("Preset exceeds authoring limits");
        var tag=portable(source);tag.putUUID("Id",UUID.randomUUID());var module=VirtualModule.load(tag);module.sanitizeImportedAuthoring();return module;
    }
    private ModulePreset(){}
}
