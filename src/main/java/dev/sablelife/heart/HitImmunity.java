package dev.sablelife.heart;

import dev.sablelife.combat.ImpactKind;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/** Only configuration travels with blueprints. Timers belong to one active life. */
public final class HitImmunity {
    public static final int MAX_SECONDS = 10;
    private static final int MAX_ATTACKERS = 256;
    private static final ImpactKind[] KINDS=ImpactKind.values();
    private final Window unified=new Window();
    private final java.util.EnumMap<ImpactKind,Window> windows=new java.util.EnumMap<>(ImpactKind.class);
    private boolean separate=true,global;

    private static int defaultTicks(ImpactKind kind){return kind==ImpactKind.MELEE?2:0;}
    public HitImmunity(){
        for(var kind:KINDS){
            var window=new Window();
            window.ticks=defaultTicks(kind);
            windows.put(kind,window);
        }
    }

    public int ticks(){return unified.ticks;}
    public boolean global(){return global;}
    public boolean separate(){return separate;}
    private Window active(ImpactKind kind){return separate?windows.get(kind):unified;}
    public int ticks(ImpactKind kind){return active(kind).ticks;}
    private boolean enabled(){
        for(var kind:KINDS)if(ticks(kind)>0)return true;
        return false;
    }
    public void snapshot(CompoundTag tag){
        tag.putDouble("immuneTime",ticks()/20.0);
        tag.putBoolean("immuneGlobal",global);
        tag.putBoolean("immuneSplit",separate);
        tag.putBoolean("immuneEnabled",enabled());
        for(var kind:KINDS)tag.putDouble(kind.timer,windows.get(kind).ticks/20.0);
    }
    boolean edit(String key,double value){
        if(!Double.isFinite(value))return false;
        if(key.equals("immuneSplit") || key.equals("immuneGlobal")){
            if(value!=0 && value!=1)return false;
            if(key.equals("immuneSplit")){
                if(separate==(value==1))return true;
                separate=value==1;
            }else{
                if(!enabled())return false;
                if(global==(value==1))return true;
                global=value==1;
            }
        }else{
            if(value<0 || value>MAX_SECONDS)return false;
            Window target=null;
            if(!separate && key.equals("immuneTime"))target=unified;
            if(separate)for(var kind:KINDS)if(kind.timer.equals(key))target=windows.get(kind);
            if(target==null)return false;
            int next=value==0?0:Math.max(1,(int)Math.round(value*20));
            if(target.ticks!=next){target.ticks=next;target.reset();}
            return true;
        }
        reset();
        return true;
    }
    void reset(){unified.reset();for(var kind:KINDS)windows.get(kind).reset();}
    boolean blocked(ImpactKind kind,UUID attacker,long now){
        // Count the melee impact tick itself. A 2-tick interval permits the next swing at t+2.
        return active(kind).blocked(attacker,now,global,separate && kind==ImpactKind.MELEE);
    }
    void record(ImpactKind kind,UUID attacker,long now){
        active(kind).record(attacker,now,global);
    }
    private static final class Window {
        private int ticks;
        private long globalUntil=Long.MIN_VALUE;
        // null groups anonymous hits without sharing a timer with identified attackers.
        private LinkedHashMap<UUID,Long> deadlines;
        void reset(){globalUntil=Long.MIN_VALUE;deadlines=null;}
        boolean blocked(UUID attacker,long now,boolean global,boolean melee){
            if(ticks==0 || !global && deadlines==null)return false;
            long end=global?globalUntil:deadlines.getOrDefault(attacker,Long.MIN_VALUE);
            if(melee)return now<end && end-now<=ticks;
            // Keep the impact tick open for pellets. Protect only the next N ticks.
            return now<=end && end-now<ticks;
        }
        void record(UUID attacker,long now,boolean global){
            if(global){globalUntil=now+ticks;return;}
            if(deadlines==null)deadlines=new LinkedHashMap<>();
            if(deadlines.getOrDefault(attacker,Long.MIN_VALUE)==now+ticks)return;
            while(!deadlines.isEmpty() && (deadlines.firstEntry().getValue()<now || deadlines.size()>=MAX_ATTACKERS))
                deadlines.pollFirstEntry();
            deadlines.putLast(attacker,now+ticks);
        }
    }

    void load(CompoundTag tag) {
        unified.ticks = Math.clamp(tag.getInt("HitImmunityTicks"), 0, MAX_SECONDS * 20);
        separate=tag.getBoolean("HitImmunitySplit");
        var times=tag.getCompound("HitImmunityByType");
        for(var kind:KINDS)windows.get(kind).ticks=times.contains(kind.timer)
                ?Math.clamp(times.getInt(kind.timer),0,MAX_SECONDS*20):defaultTicks(kind);
        global = tag.getBoolean("HitImmunityGlobal");
        reset();
    }

    void save(CompoundTag tag) {
        tag.putInt("HitImmunityTicks", ticks());
        tag.putBoolean("HitImmunitySplit",separate);
        var times=new CompoundTag();
        for(var kind:KINDS)times.putInt(kind.timer,windows.get(kind).ticks);
        tag.put("HitImmunityByType",times);
        tag.putBoolean("HitImmunityGlobal", global);
    }
}
