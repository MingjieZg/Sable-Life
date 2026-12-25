package dev.sablelife.module;

import java.util.List;
import java.util.Set;
import dev.sablelife.module.ModuleFields.Field;

/** Keep the first three choice indices compatible with the original HP sensor. */
public final class StateConditions {
    public static final int HELD = 15, EMPTY = 16;
    public static final String TYPE = "target_state_sensor";
    public static final List<String> MODES = List.of("watch_percent", "watch_hp", "watch_damage",
            "watch_swing", "watch_attack", "watch_hurt", "watch_block", "watch_sneak", "watch_sprint",
            "watch_jump", "watch_air", "watch_use", "watch_swim", "watch_ride", "watch_water", "watch_held", "watch_empty");
    public static final List<String> HANDS = List.of("watch_main","watch_off","watch_either","watch_both");
    public static final List<Field> FIELDS = List.of(
            new Field("watchMode",0,MODES.size()-1,0,1,MODES),
            new Field("watchHand",0,HANDS.size()-1,0,1,HANDS),
            new Field("watchInvert",0,1,0,1,List.of("off","on")),
            new Field("watchMin",0,100,0,1,List.of()), new Field("watchMax",0,100,50,1,List.of()),
            new Field("watchLow",0,1000000,0,1,List.of()), new Field("watchHigh",0,1000000,10,1,List.of()),
            new Field("watchLoss",.1,1000000,10,1,List.of()), new Field("watchWindow",1,1200,60,20,List.of()),
            new Field("watchRecent",1,1200,4,20,List.of()));
    private static final Set<String> DECIMAL = Set.of("watchMin","watchMax","watchLow","watchHigh","watchLoss");
    public static boolean decimal(String key) {return DECIMAL.contains(key);}
    public static boolean supports(String type) {return TYPE.equals(type);}
    static boolean rowKey(String key) {
        return key.startsWith("watch") && (decimal(key) || key.equals("watchMode") || key.equals("watchWindow")
                || key.equals("watchHand") || key.equals("watchRecent") || key.equals("watchInvert"));
    }
    public static boolean visible(int mode,String key) {
        return switch(key) {
            case "watchHand" -> mode==HELD || mode==EMPTY;
            case "watchMin","watchMax" -> mode==0;
            case "watchLow","watchHigh" -> mode==1;
            case "watchLoss","watchWindow" -> mode==2;
            case "watchRecent" -> mode==3 || mode==4 || mode==5 || mode==9;
            default -> true;
        };
    }
    private static final List<List<Field>> VISIBLE = java.util.stream.IntStream.range(0,MODES.size())
            .mapToObj(mode -> {
                var fields = new java.util.ArrayList<>(FIELDS.stream().filter(f -> visible(mode,f.key())).toList());
                if (mode == HELD) fields.add(2, new Field(HeldItemFilter.KEY,0,0,0,1,List.of("watch_held")));
                return List.copyOf(fields);
            }).toList();
    public static List<Field> visibleFields(int mode) {return VISIBLE.get(mode);}
    private StateConditions() {}
}
