package dev.sablelife.module;

import net.minecraft.resources.ResourceLocation;
import java.util.*;
import net.minecraft.sounds.SoundSource;

/** Stable bits. The first four are also written as the original individual switches. */
public final class SoundCategories {
    public static final String KEY="hearCategories", EDIT="hearMix", BLOCKED="hearBlocked";
    public static final int MIX=1<<29;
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

    public static boolean validMix(double bits,String text) {
        int split=text.indexOf('|');
        return bits>=0 && bits<=Integer.MAX_VALUE && bits==Math.rint(bits)
                && ((int)bits & ~(ALL|SOURCE_BITS))==0
                && split>=0 && split<=LIMIT && text.length()<=2*LIMIT+1
                && valid(0,text.substring(0,split)) && valid(0,text.substring(split+1));
    }

    public static boolean raw(VirtualModule module) {
        int mask=(int)module.value(KEY);
        return (mask&MIX)==0 ? (mask&MODE)!=0 :
                (mask&SOURCE_BITS)!=0 || !module.soundIds().isEmpty() || !module.blockedSounds().isEmpty();
    }

    public static int mask(VirtualModule module) {
        int result=(int)module.value(KEY);
        for(int i=0;i<LEGACY.size();i++)if(module.value(LEGACY.get(i))==1)result|=1<<i;
        return result;
    }

    // Only pair matching actions. Unrelated game events at the same location must survive.
    static int companion(String id) {
        if(id.endsWith(".step")) return STEPS;
        if(id.endsWith(".place")) return PLACE;
        if(id.endsWith(".break")) return BREAK;
        if(id.endsWith(".open") || id.endsWith(".close")) return USE|CONTAINER;
        if(id.endsWith(".click_on") || id.endsWith(".click_off") || id.equals("minecraft:block.lever.click")) return USE;
        if(id.endsWith(".explode")) return EXPLOSION;
        if(id.endsWith(".hurt")) return DAMAGE;
        if(id.endsWith(".shoot")) return ATTACK;
        if(id.endsWith(".hit")) return IMPACT;
        if(id.endsWith(".swim") || id.endsWith(".splash")) return SWIM;
        if(id.endsWith(".eat")) return EAT;
        if(id.endsWith(".drink")) return DRINK;
        if(id.contains(".goat_horn.sound.")) return INSTRUMENT;
        return 0;
    }

    static boolean accepts(VirtualModule module,int bit,String id) {
        int options=(int)module.value(KEY);
        if ((options&MIX)!=0) {
            if (id==null) return bit<=SHOT ? module.value(LEGACY.get(Integer.numberOfTrailingZeros(bit)))==1 : (options&bit)!=0;
            if (module.blockedSounds().contains(id)) return false;
            return (options&bit)!=0 || module.soundIds().contains(id)
                    || (!module.blockedSounds().isEmpty() && module.soundIds().isEmpty() && (mask(module)&(ALL|SOURCE_BITS))==0);
        }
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
