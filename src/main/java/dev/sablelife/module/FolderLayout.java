package dev.sablelife.module;

import java.util.*;
import net.minecraft.nbt.*;

/** Persist presentation order without moving the modules used by the scheduler. */
public final class FolderLayout {
    public static final int MAX = 64;
    public static final int[] COLORS = {0xFFB99ACF,0xFFEF8585,0xFFF1AE60,0xFFF3DA72,0xFF78D596,0xFF70CEDE,0xFF8DAAFA,0xFFDB93CF};
    private final LinkedHashMap<String,Integer> colors = new LinkedHashMap<>();

    public void load(CompoundTag tag) {
        colors.clear();
        for (var entry : tag.getList("Folders",Tag.TAG_COMPOUND)) {
            var row=(CompoundTag)entry;
            String name=row.getString("Name").trim();
            if (colors.size()>=MAX) break;
            if (!name.isEmpty() && ModuleFolders.valid(name)) colors.putIfAbsent(name,Math.clamp(row.getInt("Color"),0,COLORS.length-1));
        }
    }

    public void save(CompoundTag tag) {
        if(colors.isEmpty())return;
        var list=new ListTag();
        colors.forEach((name,color)->{
            var row=new CompoundTag();
            row.putString("Name",name);
            row.putInt("Color",color);
            list.add(row);
        });
        tag.put("Folders",list);
    }

    public List<String> names(List<VirtualModule> modules) {
        var names=new LinkedHashSet<>(colors.keySet());
        for(var m:modules)if(!m.group().isBlank())names.add(m.group());
        return List.copyOf(names);
    }
    public int color(String name) { return colors.getOrDefault(name,0); }
    public boolean accepts(List<VirtualModule> modules,String name) {
        if(!ModuleFolders.valid(name))return false;
        var names=names(modules);
        return name.isBlank() || names.contains(name.trim()) || names.size()<MAX;
    }

    private static List<VirtualModule> members(List<VirtualModule> modules,String group) {
        return modules.stream().filter(m->m.group().equals(group))
                .sorted(Comparator.comparingInt(m->m.folderPosition)).toList();
    }

    public List<ModuleFolders.Row> rows(List<VirtualModule> all,List<VirtualModule> matching,Set<String> collapsed,boolean search) {
        var result=new ArrayList<ModuleFolders.Row>();
        var grouped=new LinkedHashMap<String,List<VirtualModule>>();
        for(var name:names(all))grouped.put(name,new ArrayList<>());
        grouped.put("",new ArrayList<>());
        for(var m:matching)grouped.get(m.group()).add(m);
        grouped.forEach((name,items)->{
            if(search && items.isEmpty())return;
            if(!name.isEmpty()) result.add(new ModuleFolders.Row(name,null,items.size()));
            if(search || name.isEmpty() || !collapsed.contains(name)){
                items.sort(Comparator.comparingInt(m->m.folderPosition));
                for(var m:items)result.add(new ModuleFolders.Row(name,m,0));
            }
        });
        return List.copyOf(result);
    }

    boolean edit(List<VirtualModule> modules,UUID id,String op,double value,String text) {
        if(!Double.isFinite(value)||value!=Math.rint(value)||!ModuleFolders.valid(text))return false;
        if(op.equals("item")){
            if(value!=1 && value!=-1)return false;
            var target=modules.stream().filter(m->m.id().equals(id)).findFirst().orElse(null);
            if(target==null)return false;
            var list=new ArrayList<>(members(modules,target.group()));
            int index=list.indexOf(target), dest=index+(int)value;
            if(dest<0 || dest>=list.size())return false;
            Collections.swap(list,index,dest);
            for(int i=0;i<list.size();i++)list.get(i).folderPosition=i;
            return true;
        }
        return editNames(names(modules),op,value,text,(old,replacement)->{
            for(var m:modules)if(m.group().equals(old)){
                int rank=m.folderPosition;
                m.group(replacement);
                if(!replacement.isEmpty())m.folderPosition=rank;
            }
        });
    }

    List<String> storedNames(){return List.copyOf(colors.keySet());}

    boolean editNames(List<String> names,String op,double value,String text,
                      java.util.function.BiConsumer<String,String> rename){
        if(!Double.isFinite(value)||value!=Math.rint(value)||!ModuleFolders.valid(text))return false;
        var name=text.trim();
        var order=new ArrayList<>(names);
        if(op.equals("create")){
            if(value!=0 || name.isEmpty() || order.contains(name) || order.size()>=MAX)return false;
            order.add(name);
        }else{
            int index=(int)value;
            if(index<0 || index>=order.size())return false;
            String old=order.get(index);
            switch(op){
                case "up","down" -> {
                    int dest=index+(op.equals("up")?-1:1);
                    if(dest<0 || dest>=order.size())return false;
                    Collections.swap(order,index,dest);
                }
                case "rename","delete" -> {
                    boolean delete=op.equals("delete");
                    if(!delete && (name.isEmpty() || order.contains(name)))return false;
                    if(delete)order.remove(index);
                    else {order.set(index,name);colors.put(name,color(old));}
                    rename.accept(old,delete?"":name);
                }
                case "color" -> {
                    if(!name.matches("[0-7]"))return false;
                    colors.put(old,Integer.parseInt(name));
                }
                default -> {return false;}
            }
        }
        var previous=new HashMap<>(colors);
        colors.clear();
        for(String key:order)if(colors.size()<MAX)colors.put(key,previous.getOrDefault(key,0));
        return true;
    }
}
