package dev.sablelife.ownership;

import com.mojang.logging.LogUtils;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Session state only. Presets contain rule settings for every dimension, never live bodies. */
final class WildPresetMenu {
    private record Pending(String operation,String name,CompoundTag disk,CompoundTag world,String token) {}
    private Pending pending;
    private int page, size=8, pages=1;
    private List<String> visible=List.of();
    private boolean automatic, automaticError;
    private int added, skipped;

    void snapshot(CompoundTag tag) {
        var names=new ListTag();
        for (String name:visible) names.add(StringTag.valueOf(name));
        tag.put("Presets",names);
        tag.putInt("PresetPage",page);
        tag.putInt("PresetPages",pages);
        tag.putBoolean("Automatic",automatic);
        tag.putBoolean("AutomaticError",automaticError);
        tag.putInt("PresetAdded",added);
        tag.putInt("PresetSkipped",skipped);
        if (pending!=null) {
            tag.putString("PresetConfirm",pending.operation);
            tag.putString("PresetTarget",pending.name);
            tag.putString("PresetToken",pending.token);
        }
    }

    private void refresh(MinecraftServer server,String focus) throws IOException {
        var names=WildListFiles.list(server);
        pages=Math.max(1,(names.size()+size-1)/size);
        if (!focus.isEmpty() && names.contains(focus)) page=names.indexOf(focus)/size;
        page=Math.clamp(page,0,pages-1);
        visible=List.copyOf(names.subList(page*size,Math.min(names.size(),(page+1)*size)));
        try {
            var global=WildListFiles.global(server);
            automatic=global!=null && !global.getBoolean("Disabled");
            automaticError=false;
        } catch (IOException | RuntimeException failure) {
            if (!automaticError) LogUtils.getLogger().warn("Cannot read global.nbt, manual presets remain available",failure);
            automatic=false;
            automaticError=true;
        }
    }

    String action(MinecraftServer server,String op,String text) {
        if (!server.isSameThread() || text.length()>80) return "preset_invalid";
        var request=pending;
        pending=null;
        try {
            var data=WildEncounters.get(server);
            if (op.equals("page")) {
                if (!text.matches("[0-9]{1,8}:[0-9]{1,2}")) return "preset_invalid";
                var parts=text.split(":");
                size=Math.clamp(Integer.parseInt(parts[1]),1,24);
                page=Integer.parseInt(parts[0]);
                refresh(server,"");
                return "";
            }
            if (op.equals("cancel")) return "";
            if (op.equals("confirm")) {
                if (request==null || !request.token.equals(text)) return "preset_changed";
                var result=commit(server,data,request);
                refresh(server,"");
                return result;
            }
            var world=data.exportList();
            if (op.equals("save")) {
                if (!WildListFiles.validName(text)) return "preset_name";
                if (world.getList("Rules",10).isEmpty()) return "preset_empty";
                WildListFiles.write(WildListFiles.named(server,text,true),world,false);
                refresh(server,text);
                return "preset_saved";
            }
            CompoundTag disk;
            switch (op) {
                case "auto_save","auto_update","disable" -> {
                    if (!text.isEmpty()) return "preset_invalid";
                    disk=WildListFiles.global(server);
                    boolean active=disk!=null && !disk.getBoolean("Disabled");
                    if (op.equals("auto_save")==active) return "preset_changed";
                }
                case "merge","replace","update","delete" -> {
                    if (!visible.contains(text)) return "preset_invalid";
                    disk=WildListFiles.read(WildListFiles.named(server,text,false));
                    if (op.equals("merge")) return apply(server,data,disk,WildEncounters.ImportMode.MERGE);
                }
                default -> {return "preset_invalid";}
            }
            if ((op.startsWith("auto_") || op.equals("update")) && world.getList("Rules",10).isEmpty())
                return "preset_empty";
            pending=new Pending(op,text,disk,world,UUID.randomUUID().toString());
            return "";
        } catch (FileAlreadyExistsException exists) {
            return "preset_exists";
        } catch (IOException | RuntimeException | LinkageError failure) {
            LogUtils.getLogger().warn("Encounter preset operation failed: {}",op,failure);
            return "preset_failure";
        }
    }

    private String commit(MinecraftServer server,WildEncounters data,Pending request) throws IOException {
        if (!request.world.equals(data.exportList())) return "preset_changed";
        if (request.name.isEmpty()) {
            boolean disable=request.operation.equals("disable");
            var next=disable?request.disk.copy():request.world;
            if (disable) next.putBoolean("Disabled",true);
            WildListFiles.publish(server,request.disk,next);
            if (!disable) data.markAutomaticSaved();
            return disable?"preset_disabled":"preset_saved";
        }
        var path=WildListFiles.named(server,request.name,false);
        if (!request.disk.equals(WildListFiles.read(path))) return "preset_changed";
        return switch(request.operation) {
            case "delete" -> { Files.delete(path); yield "preset_deleted"; }
            case "update" -> { WildListFiles.write(path,request.world,true); yield "preset_saved"; }
            case "replace" -> apply(server,data,request.disk,WildEncounters.ImportMode.REPLACE);
            default -> "preset_invalid";
        };
    }

    private String apply(MinecraftServer server,WildEncounters data,CompoundTag disk,WildEncounters.ImportMode mode) {
        var result=data.applyPreset(server,disk,mode);
        if (!result.error().isEmpty()) return "preset_"+result.error();
        added=result.added();
        skipped=result.skipped();
        return "preset_applied";
    }
}
