package dev.sablelife.module;

import net.minecraft.nbt.CompoundTag;
import java.util.*;
import java.util.regex.Pattern;

/** Choice indices are saved. Append new options without reordering existing ones. */
public final class ModelAppearance {
    public static final int MOB=0, STEVE=1, ALEX=2, NAMED=3, WIDE=4, SLIM=5;
    public static final int NAME_LIMIT=16;
    private static final Pattern NAME=Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final Pattern SKIN=Pattern.compile("[a-z0-9_-]+(?:[.][a-z0-9_-]+)*:[a-z0-9_-]+(?:/[a-z0-9_-]+)*");
    private static final Map<String,String> TYPES=Map.ofEntries(
            Map.entry("minecraft:villager","modelRegion"), Map.entry("minecraft:zombie_villager","modelRegion"),
            Map.entry("minecraft:cat","modelCat"), Map.entry("minecraft:wolf","modelWolf"),
            Map.entry("minecraft:horse","modelHorse"), Map.entry("minecraft:parrot","modelParrot"),
            Map.entry("minecraft:axolotl","modelAxolotl"), Map.entry("minecraft:fox","modelFox"),
            Map.entry("minecraft:mooshroom","modelCow"), Map.entry("minecraft:sheep","modelWool"));
    private static final Set<String> VARIANTS=Set.copyOf(TYPES.values());
    public static boolean text(String key) {
        return key.equals("modelMob") || key.equals("modelSkinName") || key.equals("modelSkinId");
    }
    public static boolean valid(String key,String text) {
        if (text==null) return false;
        return switch(key) {
            case "modelMob" -> MobModels.parse(text)!=null;
            case "modelSkinName" -> text.isEmpty() || NAME.matcher(text).matches();
            case "modelSkinId" -> text.isEmpty() || text.length()<=MobModels.ID_LIMIT && SKIN.matcher(text).matches();
            default -> false;
        };
    }
    static boolean visible(VirtualModule m,String key) {
        int kind=(int)m.value("modelKind");
        if (key.equals("modelMob")) return kind==MOB;
        if (key.equals("modelSkinName")) return kind==NAMED;
        if (key.equals("modelSkinId")) return kind==WIDE || kind==SLIM;
        if (!VARIANTS.contains(key) && !key.equals("modelProfession")) return true;
        String variant=TYPES.get(m.text("modelMob"));
        return kind==MOB && (key.equals(variant) || key.equals("modelProfession") && "modelRegion".equals(variant));
    }
    private static void choice(VirtualModule m,CompoundTag row,String field,String slot) {
        int index=(int)m.value(field);
        if (index>0) row.putString(slot,ModuleFields.find(VirtualModule.MOB_MODEL,field).choiceKey(index).substring("variant_".length()));
    }
    static void write(VirtualModule m,CompoundTag row) {
        int kind=(int)m.value("modelKind");
        if (kind!=MOB) {
            row.putString("Model","minecraft:player");
            row.putInt("Kind",kind);
            if (kind==NAMED) row.putString("Skin",m.text("modelSkinName"));
            if (kind==WIDE || kind==SLIM) row.putString("Skin",m.text("modelSkinId"));
            return;
        }
        String name=m.text("modelMob");
        row.putString("Model",name);
        String variant=TYPES.get(name);
        if (variant!=null) choice(m,row,variant,"Variant");
        if ("modelRegion".equals(variant)) choice(m,row,"modelProfession","Job");
    }
    private ModelAppearance() {}
}
