package dev.sablelife.module;

import dev.sablelife.heart.HeartBlockEntity;
import java.util.*;

/** One latched value and a separate pulse per module/channel. Other producers are untouched. */
final class ChatOutputs {
    private record Port(VirtualModule module,int channel,boolean pulse){}
    private record Signal(int power,int remaining){}
    private final Map<Port,Signal> values=new HashMap<>();
    private boolean dirty;

    void accept(HeartBlockEntity core,VirtualModule m,int channel,int power,int mode,int duration) {
        if (!core.wireless().master() || channel<=0 ||
                !ModuleHealthPhase.channelStatus(channel,core).equals("ready")) return;
        var port=new Port(m,channel,mode==0);
        if (mode==3 || mode==1 && values.containsKey(port)) values.remove(port);
        else values.put(port,new Signal(power,duration));
        dirty=true;
    }

    void tick(HeartBlockEntity core) {
        if (values.isEmpty() && !dirty) return;
        var it=values.entrySet().iterator();
        while (it.hasNext()) {
            var entry=it.next();
            var port=entry.getKey();
            var m=port.module;
            boolean valid=core.wireless().master() && ModuleHealthPhase.channelStatus(port.channel,core).equals("ready")
                    && (m.type().equals(ChatControl.SENSOR) ? HeartModules.triggered(m,core)
                    : HeartModules.status(m,core).equals("valid"));
            if (!valid || port.pulse && entry.getValue().remaining<=0) {
                it.remove();
                dirty=true;
            }
        }
        if (dirty) {
            Map<Integer,Integer> all=new HashMap<>();
            Map<UUID,Map<Integer,Integer>> byModule=new HashMap<>();
            values.forEach((port,s)->{
                all.merge(port.channel-1,s.power,Math::max);
                byModule.computeIfAbsent(port.module.id(),id->new HashMap<>()).merge(port.channel-1,s.power,Math::max);
            });
            core.wireless().programOutputs(ChatControl.SENSOR,all,byModule);
            dirty=false;
        }
        values.replaceAll((p,s)->p.pulse ? new Signal(s.power,s.remaining-1) : s);
    }
    void clear(HeartBlockEntity core) {
        if (dirty || !values.isEmpty()) core.wireless().programOutputs(ChatControl.SENSOR,Map.of());
        values.clear();
        dirty=false;
    }
}
