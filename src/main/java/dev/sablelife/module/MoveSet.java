package dev.sablelife.module;

import net.minecraft.nbt.*;
import java.util.*;

/** Named moves with stable module references. Timings are server ticks, not wireless channels. */
public final class MoveSet {
    public static final int LIMIT = 64, ACTION_LIMIT = 32, MAX_TICKS = 12000;
    public static final Set<String> TARGETS = Set.of("summoned_weapon","signal_logic","chat_sensor","change_owner","combat_event","sphere_blast", "slash", "arrow", "flame", "gun", "mortar", "energy_orb", "homing", "laser",
            "ground_strike", "quake", "pull", "freeze", "grab", "pulse", "melee", "armor", "particles", "health_bar", "item_display", "damage_accumulation", "trigger_sound", "wireless_redstone", "command", "linear_movement", "auto_facing", "signal_turn", "gyroscope", "hover_anchor", "visual_shockwave", "distortion_trail", "sequence", "health_adjustment", "sensor", "navigation", "sound", "bgm", "block_interaction", "message_display", "propulsion", "motion_damping", "contact_sensor", VirtualModule.ENTITY_PASS_THROUGH, VirtualModule.SENSOR_MINE, VirtualModule.LIGHT_SOURCE, VirtualModule.ALTITUDE, VirtualModule.STEP_ASSIST, VirtualModule.MOB_MODEL, "ender_dodge", "relative_follow", "target_state_sensor", "velocity_sensor","sound_sensor");
    public static boolean supportsModule(String type) {
        return TARGETS.contains(type) || ModuleTypes.find(type) != null;
    }
    public record Action(UUID module, int start, int duration) {
        public Action {
            Objects.requireNonNull(module);
            start = Math.clamp(start, 0, MAX_TICKS - 1);
            duration = Math.clamp(duration, 1, MAX_TICKS - start);
        }
        public int end() { return start + duration; }
        public boolean active(long tick) { return tick >= start && tick < end(); }
    }
    public static final class Move {
        private final MoveRules config;
        private final List<Action> actions = new ArrayList<>();
        private boolean priority;
        private String folder="";
        private int displayOrder=LIMIT;
        public String folder(){return folder;}
        public int displayOrder(){return displayOrder;}
        private void assign(String name){folder=name;displayOrder=LIMIT;}
        public boolean priority() { return priority; }
        boolean interrupts() { return priority && config.value(MoveRules.INTERRUPT) == 1; }
        public Move() { config = new MoveRules(); }
        private Move(MoveRules config) { this.config = config; }
        public MoveRules config() { return config; }
        public List<Action> actions() { return List.copyOf(actions); }
        public int length() { return actions.stream().mapToInt(Action::end).max().orElse(0); }
        public CompoundTag save() {
            var tag = new CompoundTag(); tag.put("Config", config.save()); tag.putBoolean("Priority", priority); var list = new ListTag();
            if(!folder.isEmpty())tag.putString("Folder",folder);
            if(displayOrder<LIMIT)tag.putInt("FolderOrder",displayOrder);
            for (var a : actions) { var t = new CompoundTag(); t.putUUID("Module", a.module()); t.putInt("Start", a.start()); t.putInt("Duration", a.duration()); list.add(t); }
            tag.put("Actions", list); return tag;
        }
    }
    private final FolderLayout folders=new FolderLayout();
    public List<String> folderNames(){return folders.storedNames();}
    public int folderColor(String name){return folders.color(name);}
    void saveFolders(CompoundTag module){
        var data=new CompoundTag();
        folders.save(data);
        if(!data.isEmpty())module.put("MoveFolders",data);
    }
    void loadFolders(CompoundTag module){folders.load(module.getCompound("MoveFolders"));}
    private final List<Move> moves = new ArrayList<>();
    public List<Move> moves() { return List.copyOf(moves); }
    int actionCount(){int count=0;for(var move:moves)count+=move.actions.size();return count;}
    public Move get(int index) { return index >= 0 && index < moves.size() ? moves.get(index) : null; }
    public ListTag save() { var list = new ListTag(); moves.forEach(m -> list.add(m.save())); return list; }
    /** Only used on dashboard copies. World saves, presets and blueprints keep named action fields. */
    static void compactDashboard(CompoundTag module) {
        var moves=module.getList("Moves",10);
        int total=0;
        if(moves.size()>LIMIT || module.getInt("Version")>1)return;
        for(var v:moves){
            var entries=((CompoundTag)v).getList("Actions",10);
            if(entries.size()>ACTION_LIMIT)return;
            total+=entries.size();
        }
        if(total<=512)return;
        for(var v:moves){
            var move=(CompoundTag)v;
            var actions=move.getList("Actions",10);
            if(actions.stream().anyMatch(a->!((CompoundTag)a).hasUUID("Module")))continue;
            var packed=new int[6*actions.size()];
            int offset=0;
            for(var entry:actions){
                var action=(CompoundTag)entry;
                System.arraycopy(action.getIntArray("Module"),0,packed,offset,4);
                packed[offset+4]=action.getInt("Start");
                packed[offset+5]=action.getInt("Duration");
                offset+=6;
            }
            move.putIntArray("ActionData",packed);
            move.remove("Actions");
        }
    }

    public void load(ListTag list) {
        moves.clear(); var ids = new HashSet<UUID>();
        for (int i = 0; i < Math.min(LIMIT, list.size()); i++) {
            var tag = list.getCompound(i); var configTag = tag.getCompound("Config").copy();
            if(configTag.getInt("Version")>1)continue;var config = MoveRules.load(configTag);
            if (!ids.add(config.id())) continue;
            var move = new Move(config); move.priority = tag.getBoolean("Priority"); var actions = tag.getList("Actions", 10);
            String folder=tag.getString("Folder");
            if(ModuleFolders.valid(folder))move.folder=folder;
            if(tag.contains("FolderOrder",Tag.TAG_INT))move.displayOrder=Math.clamp(tag.getInt("FolderOrder"),0,LIMIT);
            for (int j = 0; j < Math.min(ACTION_LIMIT, actions.size()); j++) { var a = actions.getCompound(j);
                if (a.hasUUID("Module")) move.actions.add(new Action(a.getUUID("Module"), a.getInt("Start"), a.getInt("Duration")));
            }
            if(!tag.contains("Actions") && tag.contains("ActionData",Tag.TAG_INT_ARRAY)){
                int[] packed=tag.getIntArray("ActionData");
                if(packed.length<=6*ACTION_LIMIT && packed.length%6==0){
                    for(int k=0;k<packed.length;k+=6){
                        UUID module=new UUID(((long)packed[k]<<32) | Integer.toUnsignedLong(packed[k+1]),
                                ((long)packed[k+2]<<32) | Integer.toUnsignedLong(packed[k+3]));
                        move.actions.add(new Action(module,packed[k+4],packed[k+5]));
                    }
                }
            }
            moves.add(move);
        }
    }
    public void remap(Map<UUID, UUID> ids) {
        for (var move : moves) for (int i = 0; i < move.actions.size(); i++) {
            var a = move.actions.get(i); move.actions.set(i, new Action(ids.getOrDefault(a.module(), a.module()), a.start(), a.duration()));
        }
    }
    boolean channelDeleted(int index) {
        boolean changed = false;
        for (var move : moves) {
            int channel = move.config.signalChannel();
            if (channel < index) continue;
            changed |= move.config.edit(MoveRules.CHANNEL, channel == index ? 0 : channel, "");
        }
        return changed;
    }
    /** Commands use row/action indices under the dashboard's revision lock. */
    private boolean folderEdit(String op,double value,String text) {
        if(value!=Math.rint(value))return false;
        // One bit per move in canonical order, under the same revision lock as single-row edits.
        if(op.equals("batch")){
            var names=folderNames();
            if(value<0 || value>names.size() || text.length()!=moves.size()
                    || !text.chars().allMatch(c->c=='0' || c=='1'))return false;
            String target=value==0?"":names.get((int)value-1);
            boolean changed=false;
            for(int i=0;i<moves.size();i++){
                var move=moves.get(i);
                if(text.charAt(i)=='1' && !move.folder.equals(target)){
                    move.assign(target);
                    changed=true;
                }
            }
            return changed;
        }
        if(op.equals("assign") || op.equals("item")){
            var move=get((int)value);
            if(move==null)return false;
            if(op.equals("assign")){
                if(!text.isEmpty() && !folderNames().contains(text))return false;
                if(move.folder.equals(text))return false;
                move.assign(text);
                return true;
            }
            if(!text.equals("up") && !text.equals("down"))return false;
            var rows=new ArrayList<>(moves.stream().filter(m->m.folder.equals(move.folder))
                    .sorted(Comparator.comparingInt(Move::displayOrder)).toList());
            int index=rows.indexOf(move), dest=index+(text.equals("up")?-1:1);
            if(dest<0 || dest>=rows.size())return false;
            Collections.swap(rows,index,dest);
            for(int i=0;i<rows.size();i++)rows.get(i).displayOrder=i;
            return true;
        }
        return folders.editNames(folderNames(),op,value,text,(old,name)->{
            for(var move:moves)if(move.folder.equals(old)){
                if(name.isEmpty())move.assign("");else move.folder=name;
            }
        });
    }

    public boolean edit(String key, double value, String text, HeartModules modules) {
        return edit(key, value, text, modules, false);
    }

    boolean edit(String key, double value, String text, HeartModules modules, boolean controlCore) {
        if (!Double.isFinite(value)) return false;
        if(key.startsWith("folder_"))return folderEdit(key.substring(7),value,text);
        if(key.equals("add") || key.equals("add_in")){
            var move=new Move();
            if(moves.size()>=LIMIT)return false;
            if(key.equals("add_in")){
                if(!folderNames().contains(text))return false;
                move.assign(text);
            }
            moves.add(move);
            return true;
        }
        try {
            String[] parts = text.split("\\|", 3); int index = Integer.parseInt(parts[0]); var move = get(index); if (move == null) return false;
            switch (key) {
                case "delete" -> moves.remove(index);
                case "duplicate" -> {
                    if (moves.size() >= LIMIT) return false;
                    var tag = move.save(); tag.getCompound("Config").putUUID("Id", UUID.randomUUID());
                    var copy = new MoveSet(); var list = new ListTag(); list.add(tag); copy.load(list); moves.add(index + 1, copy.get(0));
                }
                case "up", "down" -> { int next = index + (key.equals("up") ? -1 : 1); if (next < 0 || next >= moves.size()) return false; Collections.swap(moves, index, next); }
                case "name" -> { return move.config.edit("name", 0, parts.length > 1 ? text.substring(text.indexOf('|') + 1) : ""); }
                case "enabled" -> { return move.config.edit("enabled", value, ""); }
                case "obstacle_clear" -> {
                    if (value != 0 || parts.length != 1 || move.config.obstacleMark() == null) return false;
                    move.config.obstacleMark(null);
                }
                case "damage_clear" -> {
                    if (value != 0 || parts.length != 1 || move.config.damageMark() == null) return false;
                    move.config.damageMark(null);
                }
                case "ground_clear" -> {
                    if (value != 0 || parts.length != 1 || move.config.groundMark() == null) return false;
                    move.config.groundMark(null);
                }
                case "selection_mode" -> { if (value != 0 && value != 1) return false; move.priority = value == 1; }
                case "action_add" -> {
                    if (move.actions.size() >= ACTION_LIMIT || parts.length < 2) return false;
                    var target = modules.find(UUID.fromString(parts[1])); if (target == null || !supportsModule(target.type())) return false;
                    move.actions.add(new Action(target.id(), 0, 60)); target.edit("trigger", 4, "");
                }
                case "action_up", "action_down" -> {
                    if (parts.length < 2) return false; int n = Integer.parseInt(parts[1]);
                    int next = n + (key.equals("action_up") ? -1 : 1);
                    if (n < 0 || n >= move.actions.size() || next < 0 || next >= move.actions.size()) return false;
                    Collections.swap(move.actions, n, next);
                }
                case "action_delete", "action_start", "action_duration" -> {
                    if (parts.length < 2) return false; int n = Integer.parseInt(parts[1]);
                    if (n < 0 || n >= move.actions.size()) return false; var old = move.actions.get(n);
                    if (key.equals("action_delete")) move.actions.remove(n);
                    else { if (value < 0 || value > 600) return false;
                        int ticks = (int)Math.round(value * 20);
                        move.actions.set(n, key.equals("action_start") ? new Action(old.module(), ticks, old.duration()) : new Action(old.module(), old.start(), ticks));
                    }
                }
                default -> {
                    if (key.equals(MoveRules.INTERRUPT) && value == 1 && (!move.priority() || !move.config.canInterrupt(false, controlCore))) return false;
                    if (move.config.targetFieldLocked(key, controlCore)) return false;
                    return move.config.edit(key, value, "");
                }
            }
            return true;
        } catch (IllegalArgumentException ignored) { return false; }
    }
}
