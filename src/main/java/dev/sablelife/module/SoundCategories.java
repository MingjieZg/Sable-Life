package dev.sablelife.module;

import net.minecraft.resources.ResourceLocation;
import java.util.*;
import net.minecraft.sounds.SoundSource;

/** Stable bits. The first four are also written as the original individual switches. */
public final class SoundCategories {
    public static final String KEY="hearCategories";
    public static final int STEPS=1, EAT=2, INSTRUMENT=4, SHOT=8, MOTION=16, DRINK=32,
            ATTACK=64, SWIM=128, PLACE=256, BREAK=512, USE=1024, CONTAINER=2048,
            EXPLOSION=4096, IMPACT=8192, DAMAGE=16384;
    public static final int ALL=32767, ALLOW=32768, DENY=65536, LIMIT=512;
    public static final List<String> LEGACY=List.of("hearSteps","hearEating","hearHorn","hearShots");
    public record Group(String key,int bits) {}
    public static final List<Group> GROUPS=List.of(
            new Group("motion",STEPS|MOTION),new Group("swim",SWIM),
            new Group("food",EAT|DRINK),new Group("instruments",INSTRUMENT),
            new Group("place",PLACE),new Group("break",BREAK),
            new Group("interaction",USE),new Group("container",CONTAINER),
            new Group("combat",SHOT|ATTACK),new Group("explosion",EXPLOSION),
            new Group("impact",IMPACT),new Group("damage",DAMAGE));

    // The mode and both sets of selections are independent so tab changes are reversible.
    public static final int SOURCE=1<<17, MODE=ALLOW|DENY|SOURCE;
    public static final List<Group> SOURCES=List.of(
            new Group("hostile",1<<18),new Group("neutral",1<<19),
            new Group("players",1<<20),new Group("blocks",1<<21),
            new Group("weather",1<<22),new Group("ambient",1<<23),
            new Group("music",1<<24),new Group("records",1<<25),
            new Group("voice",1<<26),new Group("master",1<<27),
            new Group("other",1<<28));
    public static final int SOURCE_BITS=SOURCES.stream().mapToInt(Group::bits).reduce(0,(a,b)->a|b);
    private static final Map<SoundSource,Integer> BY_SOURCE=new EnumMap<>(SoundSource.class);
    static {
        for(var source:SoundSource.values()){
            String key=source.name().toLowerCase(Locale.ROOT);
            int bit=SOURCES.stream().filter(g->g.key().equals(key)).mapToInt(Group::bits).findFirst().orElse(1<<28);
            BY_SOURCE.put(source,bit);
        }
    }

    public static int sourceBit(SoundSource source){
        return BY_SOURCE.getOrDefault(source,1<<28);
    }

    public static boolean valid(double mask,String ids) {
        if (!(mask>=0 && mask<=(SOURCE_BITS|MODE|ALL) && mask==Math.rint(mask)) || ids.length()>LIMIT) return false;
        int mode=(int)mask&MODE;
        if(Integer.bitCount(mode)>1)return false;
        if (ids.isEmpty()) return mode==0 || mode==SOURCE;
        var entries=ids.split(",",-1);
        if(entries.length>16)return false;
        for(var id:entries)if(id.length()>128 || id.indexOf(':')<=0 || id.endsWith(":")
                || ResourceLocation.tryParse(id)==null)return false;
        return true;
    }

    public static int mask(VirtualModule module) {
        int result=(int)module.value(KEY);
        for(int i=0;i<LEGACY.size();i++)if(module.value(LEGACY.get(i))==1)result|=1<<i;
        return result;
    }

    static boolean accepts(VirtualModule module,int bit,String id) {
        int options=(int)module.value(KEY);
        int mode=options&MODE;
        if(id!=null){
            if(mode==SOURCE)return (options&bit)!=0;
            if(mode==0)return false;
            return module.soundIds().contains(id)==(mode==ALLOW);
        }
        if(mode!=0)return false;
        return bit<=SHOT ? module.value(LEGACY.get(Integer.numberOfTrailingZeros(bit)))==1 : (options&bit)!=0;
    }

    private SoundCategories(){}
}
