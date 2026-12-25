package dev.sablelife.module;

import io.netty.buffer.Unpooled;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;

/** Read-only projection of references. No live modules, settings or execution state. */
public final class ModuleGraph {
    public record Reason(String kind,String detail,int move,int actionMask) {}
    public static final class Edge {
        public final int from,to;
        public final List<Reason> reasons=new ArrayList<>();
        Edge(int from,int to){this.from=from;this.to=to;}
    }
    public static final class Node {
        public final int id;
        public final List<Integer> incoming=new ArrayList<>(), outgoing=new ArrayList<>();
        public int column,row;
        Node(int id){this.id=id;}
        public boolean isolated(){return incoming.isEmpty() && outgoing.isEmpty();}
        public int channel(){return id<0 ? (-id-1)/2+1 : 0;}
        public boolean external(){return id<0 && (-id-1)%2==1;}
    }
    public final Map<Integer,Node> nodes=new LinkedHashMap<>();
    public final List<Edge> edges=new ArrayList<>();
    private final Map<Long,Edge> pairs=new HashMap<>();
    private int reasons;

    public static ModuleGraph read(byte[] data,int modules){
        var result=new ModuleGraph();
        var b=new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
        try {
            if(modules<0 || modules>HeartModules.LIMIT || b.readVarInt()!=modules)throw new IllegalArgumentException();
            for(int i=0;i<modules;i++)result.nodes.put(i,new Node(i));
            while(b.isReadable()){
                int kind=b.readUnsignedByte(),from=b.readVarInt();
                if(from<0 || from>=modules)throw new IllegalArgumentException();
                switch(kind){
                    case 1 -> {
                        int move=b.readVarInt();
                        String name=b.readUtf(256);
                        int count=b.readUnsignedByte();
                        if(move<0 || move>=MoveSet.LIMIT || count<1 || count>MoveSet.ACTION_LIMIT)throw new IllegalArgumentException();
                        var masks=new LinkedHashMap<Integer,Integer>();
                        for(int i=0;i<count;i++)masks.merge(b.readVarInt(),1<<i,(a,c)->a|c);
                        masks.forEach((to,mask)->result.add(from,to,new Reason("move",name,move,mask)));
                    }
                    case 2 -> result.add(from,b.readVarInt(),new Reason(b.readUtf(32),b.readUtf(256),-1,0));
                    case 3 -> {
                        int channel=b.readVarInt();
                        if(channel<0 || channel>65535)throw new IllegalArgumentException();
                        boolean output=b.readBoolean(),external=b.readBoolean();
                        int hub=-1-2*channel-(external?1:0);
                        result.add(output?from:hub,output?hub:from,new Reason("channel","",-1,0));
                    }
                    default -> throw new IllegalArgumentException();
                }
            }
            result.layout();
            return result;
        } finally {b.release();}
    }
    private void add(int from,int to,Reason reason){
        if(from>=65536 || to>=65536 || ++reasons>262144)throw new IllegalArgumentException();
        long key=((long)from<<32)|(to&0xffffffffL);
        var edge=pairs.get(key);
        if(edge==null){
            if(edges.size()>=65536 || nodes.size()>8192)throw new IllegalArgumentException();
            nodes.computeIfAbsent(from,Node::new).outgoing.add(to);
            nodes.computeIfAbsent(to,Node::new).incoming.add(from);
            edge=new Edge(from,to);
            pairs.put(key,edge);
            edges.add(edge);
        }
        edge.reasons.add(reason);
    }
    public Set<Integer> reach(int start,boolean forward){
        Set<Integer> visited=new HashSet<>();
        var queue=new ArrayDeque<Integer>();
        queue.add(start);
        while(!queue.isEmpty()){
            int id=queue.remove();
            if(!visited.add(id))continue;
            Node n=nodes.get(id);
            queue.addAll(forward?n.outgoing:n.incoming);
        }
        return visited;
    }
    /** Keep paths into and out of the selected node, excluding unrelated sibling branches. */
    public ModuleGraph related(int selected){
        if(!nodes.containsKey(selected))throw new IllegalArgumentException("Unknown graph node");
        var upstream=reach(selected,false);
        var downstream=reach(selected,true);
        var view=new ModuleGraph();
        for(int id:nodes.keySet())if(upstream.contains(id) || downstream.contains(id))
            view.nodes.put(id,new Node(id));
        for(var edge:edges){
            if(!(upstream.contains(edge.from) && upstream.contains(edge.to))
                    && !(downstream.contains(edge.from) && downstream.contains(edge.to)))continue;
            view.nodes.get(edge.from).outgoing.add(edge.to);
            view.nodes.get(edge.to).incoming.add(edge.from);
            view.edges.add(edge);
        }
        view.layout();
        return view;
    }
    // Layer the dependency graph. Seed a remaining cycle in dashboard order and draw back edges separately.
    private void layout(){
        var pending=new LinkedHashMap<Integer,Integer>();
        var ready=new ArrayDeque<Node>();
        int isolate=0;
        for(Node n:nodes.values()){
            if(n.isolated()){n.row=isolate++;continue;}
            n.column=1;
            pending.put(n.id,n.incoming.size());
            if(n.incoming.isEmpty())ready.add(n);
        }
        Map<Integer,Integer> rows=new HashMap<>();
        while(!pending.isEmpty()){
            if(ready.isEmpty())ready.add(nodes.get(pending.firstEntry().getKey()));
            Node n=ready.remove();
            pending.remove(n.id);
            n.row=rows.merge(n.column,1,Integer::sum)-1;
            for(int id:n.outgoing){
                if(!pending.containsKey(id))continue;
                Node next=nodes.get(id);
                next.column=Math.max(next.column,n.column+1);
                if(pending.merge(id,-1,Integer::sum)==0)ready.add(next);
            }
        }
        for(Node n:nodes.values())if(!n.isolated())n.row=2*n.row+1-rows.get(n.column);
        for(Node n:nodes.values())if(n.isolated())n.row=2*n.row+1-isolate;
    }
}
