package dev.sablelife.client;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import dev.sablelife.boss.BossDesign;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Personal library. Clipboard exchange carries only the validated design, never the local name. */
final class BossPresetLibrary {
    private static final int MAX_BYTES=3*1024*1024;
    private final Path file;
    private Map<String,BossDesign> rows=new LinkedHashMap<>();
    private String source;
    BossPresetLibrary(Path game){file=game.resolve("config/sablelife/boss-presets.json");}

    private String contents() throws IOException {
        if(Files.notExists(file,LinkOption.NOFOLLOW_LINKS)) return "{}";
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS) || Files.size(file)>MAX_BYTES)
            throw new IOException("Invalid boss preset library");
        return Files.readString(file);
    }
    void load() throws IOException {
        String raw=contents();
        var next=new LinkedHashMap<String,BossDesign>();
        try {
            var data=JsonParser.parseString(raw).getAsJsonObject();
            if(data.size()>128) throw new IllegalArgumentException();
            for(var e:data.entrySet()){
                String key=check(e.getKey());
                if(next.containsKey(key))throw new IllegalArgumentException();
                next.put(key,BossDesign.decode(e.getValue().getAsString()));
            }
        } catch(RuntimeException failure){throw new IOException("Invalid boss preset data",failure);}
        rows=next;
        source=raw;
    }
    private static String check(String text){
        String name=text.strip();
        if(name.isBlank() || name.length()>40 || name.indexOf('§')>=0 || name.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Preset name");
        return name;
    }
    List<String> names(){return List.copyOf(rows.keySet());}
    BossDesign get(String name){return Objects.requireNonNull(rows.get(name));}
    void add(String name,BossDesign value)throws IOException {
        var next=new LinkedHashMap<>(rows);
        if(next.size()>=128 || next.putIfAbsent(check(name),value)!=null)throw new IllegalArgumentException("Duplicate or full");
        write(next);
    }
    void rename(String old,String name)throws IOException {
        var next=new LinkedHashMap<>(rows);
        if(next.containsKey(check(name)))throw new IllegalArgumentException("Duplicate");
        next.put(check(name),get(old));
        next.remove(old);
        write(next);
    }
    void remove(String name)throws IOException{
        var next=new LinkedHashMap<>(rows);
        if(next.remove(name)==null)throw new IllegalArgumentException("Missing");
        write(next);
    }
    private void write(Map<String,BossDesign> next)throws IOException{
        if(source==null || !source.equals(contents()))throw new IOException("Library changed");
        var json=new LinkedHashMap<String,String>();
        next.forEach((key,value)->json.put(key,value.encode()));
        String text=new Gson().toJson(json);
        if(text.getBytes(StandardCharsets.UTF_8).length>MAX_BYTES)throw new IOException("Library full");
        Files.createDirectories(file.getParent());
        var temp=Files.createTempFile(file.getParent(),"boss-",".tmp");
        try {
            Files.writeString(temp,text);
            try{Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException ignored){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
        } finally {Files.deleteIfExists(temp);}
        source=text;
        rows=next;
    }
}
