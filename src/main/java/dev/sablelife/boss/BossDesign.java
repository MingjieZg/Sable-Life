package dev.sablelife.boss;

import com.google.gson.*;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.*;
import java.util.*;
import java.util.regex.Pattern;

/** Portable version 1. No player data, health, event identity or file paths. */
public record BossDesign(int version, int distance, Skin normal, List<Phase> phases) {
    public static final int MAX_TEXT = 16000, MAX_PHASES = 8, MAX_DISTANCE = 256;
    public static final List<String> STYLES = List.of("vanilla","mechanical","futuristic","ancient","minimal","custom",
            "capsule","box","bevel","diamond","arc");
    public static final List<String> LAYERS = List.of("background","health","trail","frame","icon");
    private static final Pattern ID = Pattern.compile("[a-z0-9_-]+(?:[.][a-z0-9_-]+)*:[a-z0-9_-]+(?:/[a-z0-9_-]+)*");
    private static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();

    // Style IDs are persistent. Older designs can still render Mechanical (1), Futuristic (2) and Ancient (3).
    public static final int CAPSULE=6, BOX=7, BEVEL=8, DIAMOND=9, ARC=10;
    // Keep Resource Pack last in the picker without changing its saved ID.
    private static final List<Integer> PICKER = List.of(0,4,CAPSULE,BOX,BEVEL,DIAMOND,ARC,5);
    public static List<Integer> selectableStyles(){return PICKER;}
    public static int cycleStyle(int current, int step) {
        if (step==0) return current;
        int i=PICKER.indexOf(current);
        if(i<0) return step>0?4:0; // Skip all three retired styles.
        return PICKER.get(Math.floorMod(i+Integer.signum(step),PICKER.size()));
    }

    public enum Option {
        style(0,ARC,0), vanillaColor(0,6,2),
        health(0,0xffffff,0xe65151), background(0,0xffffff,0x302632), frame(0,0xffffff,0xffffff),
        width(60,360,182), height(4,28,5), segments(0,40,0), opacity(10,100,100),
        showName(0,1,1), nameColor(0,0xffffff,0xffffff), display(0,2,0),
        trail(0,1,0), trailColor(0,0xffffff,0xffc257), trailTicks(1,100,12),
        smooth(0,1,0), flash(0,1,0), threshold(1,100,25), edge(0,1,0), nameMode(0,1,0);
        public final int min,max,initial;
        Option(int min,int max,int initial) { this.min=min; this.max=max; this.initial=initial; }
    }

    /** A resource ID resolves only under textures/sablelife/bossbar/ in its namespace. */
    public record Layer(String id,int tint,int width,int height,int x,int y) {
        public Layer {
            if (id==null || id.length()>96 || !ID.matcher(id).matches()) throw new IllegalArgumentException("Texture ID");
            range(tint,0,0xffffff); range(width,0,360); range(height,0,40);
            range(x,-32,32); range(y,-16,16);
        }
        public static Layer texture(String id) { return new Layer(id,0xffffff,0,0,0,0); }
    }

    public record Skin(Map<Option,Integer> settings,Map<String,Layer> layers) {
        public Skin {
            var checked=new EnumMap<Option,Integer>(Option.class);
            boolean storedColor=settings.getOrDefault(Option.nameColor,Option.nameColor.initial)!=Option.nameColor.initial;
            settings.forEach((key,value)-> {
                range(value,key.min,key.max);
                // A saved RGB without a mode is a legacy custom color. Keep an explicit
                // follow override when the author switches back without losing that RGB.
                if (value!=key.initial || key==Option.nameMode && storedColor) checked.put(key,value);
            });
            settings=Collections.unmodifiableMap(checked);
            if (!LAYERS.containsAll(layers.keySet())) throw new IllegalArgumentException("Layer name");
            // Keep the wire form identical across independent client and server JVMs.
            layers=Collections.unmodifiableSortedMap(new TreeMap<>(Map.copyOf(layers)));
        }
        public int get(Option key) {
            if(key==Option.nameMode && settings.containsKey(Option.nameColor)) return settings.getOrDefault(key,1);
            return settings.getOrDefault(key,key.initial);
        }
        public boolean on(Option key) { return get(key)!=0; }
        public Skin with(Option key,int value) {
            var next=new EnumMap<Option,Integer>(Option.class);
            next.putAll(settings); next.put(key,value);
            if(key==Option.nameColor && value==key.initial && on(Option.nameMode)) next.put(Option.nameMode,1);
            return new Skin(next,layers);
        }
        public Skin layer(String key,Layer layer) {
            var next=new HashMap<>(layers);
            if (layer==null) next.remove(key); else next.put(key,layer);
            return new Skin(settings,next);
        }
        public boolean geometric() { return get(Option.style)>=CAPSULE; }
        public boolean vanilla() {
            return layers.isEmpty() && (settings.isEmpty() || settings.size()==1 && settings.containsKey(Option.vanillaColor));
        }
    }

    public record Phase(int at,Skin skin) {
        public Phase { range(at,1,99); Objects.requireNonNull(skin); }
    }
    public BossDesign {
        range(version,1,1); range(distance,1,MAX_DISTANCE);
        Objects.requireNonNull(normal);
        if (phases.size()>MAX_PHASES) throw new IllegalArgumentException("Phase count");
        var ordered=new ArrayList<>(phases);
        ordered.sort(Comparator.comparingInt(Phase::at));
        int last=0;
        for (var phase:ordered) {
            if (last==phase.at) throw new IllegalArgumentException("Duplicate phase");
            last=phase.at;
        }
        phases=List.copyOf(ordered);
    }

    public static BossDesign vanilla(int color) {
        return new BossDesign(1,64,new Skin(Map.of(Option.vanillaColor,color),Map.of()),List.of());
    }
    public BossDesign skin(int at,Skin skin) {
        if(at==100) return new BossDesign(1,distance,skin,phases);
        var next=new ArrayList<>(phases);
        next.removeIf(p->p.at==at);
        if(skin!=null) next.add(new Phase(at,skin));
        return new BossDesign(1,distance,normal,next);
    }
    public Skin select(double current,double maximum) {
        if (!(maximum>0) || !Double.isFinite(current) || !Double.isFinite(maximum)) return normal;
        for (int i=0;i<phases.size();i++) {
            var p=phases.get(i);
            if (current*100<=maximum*p.at) return p.skin;
        }
        return normal;
    }
    public boolean custom() { return !normal.vanilla() || !phases.isEmpty(); }
    public boolean needsAmounts() { return !phases.isEmpty() || normal.get(Option.display)==2; }
    private static void range(int n,int min,int max) {
        if(n<min || n>max) throw new IllegalArgumentException("Value out of bounds");
    }
    public String encode() {
        String text=JSON.toJson(this);
        range(text.length(),1,MAX_TEXT);
        return text;
    }

    /** Validate before reflection. Bound nesting and sizes, disallow duplicate fields and implicit coercions. */
    public static BossDesign decode(String text) {
        range(text.length(),1,MAX_TEXT);
        try (var input=new JsonReader(new StringReader(text))) {
            JsonElement tree=read(input,0);
            if(input.peek()!=JsonToken.END_DOCUMENT) throw new IOException("Trailing data");
            BossDesign result=JSON.fromJson(tree,BossDesign.class);
            if (!JSON.toJsonTree(result).equals(tree)) throw new IOException("Noncanonical fields");
            result.encode();
            return result;
        } catch (IOException | RuntimeException e) {
            throw new IllegalArgumentException("Invalid boss design",e);
        }
    }
    private static JsonElement read(JsonReader in,int depth) throws IOException {
        if(depth>8) throw new IOException("Depth");
        switch(in.peek()) {
            case BEGIN_OBJECT -> {
                var obj=new JsonObject(); in.beginObject();
                while(in.hasNext()) {
                    String key=in.nextName();
                    if(obj.size()>=32 || key.length()>32 || obj.has(key)) throw new IOException("Field");
                    obj.add(key,read(in,depth+1));
                }
                in.endObject(); return obj;
            }
            case BEGIN_ARRAY -> {
                var list=new JsonArray(); in.beginArray();
                while(in.hasNext()) {
                    if(list.size()>=MAX_PHASES) throw new IOException("Array");
                    list.add(read(in,depth+1));
                }
                in.endArray(); return list;
            }
            case STRING -> { return new JsonPrimitive(in.nextString()); }
            case NUMBER -> { return new JsonPrimitive(Integer.parseInt(in.nextString())); }
            default -> throw new IOException("Token");
        }
    }
}
