package dev.sablelife.module;

import dev.sablelife.heart.HeartBlockEntity;
import java.util.*;

/** One sampled input frame, then one combined write. A chain advances at most one logic hop per tick. */
public final class ModuleSignalLogic {
    private record RuleConfig(boolean enabled, int input, int condition, int comparison) {
        RuleConfig(SignalRules.Row row) {
            this(row.enabled(), (int) row.value("signalInput"), (int) row.value("signalCondition"), (int) row.value("signalCompare"));
        }

        boolean matches(SignalRules.Row row) {
            return enabled == row.enabled() && input == (int) row.value("signalInput")
                    && condition == (int) row.value("signalCondition") && comparison == (int) row.value("signalCompare");
        }
    }

    private record Configuration(boolean enabled, int trigger, int triggerChannel, int hurtMode, long hurtDuration,
                                 long hurtCooldown, int gate, int output, int power, boolean pulse, long pulseTicks,
                                 List<RuleConfig> rules) {
        Configuration(VirtualModule module, List<SignalRules.Row> rows, int trigger, int output) {
            this(module.enabled(), trigger, triggerChannel(module, trigger),
                    trigger == 5 ? (int) module.value("hurtMode") : 0, trigger == 5 ? (long) module.value("hurtDuration") : 0,
                    trigger == 5 ? (long) module.value("hurtCooldown") : 0, (int) module.value("logicMatch"), output,
                    (int) module.value("logicPower"), module.value("logicMode") != 0, (long) module.value("logicPulse"),
                    rows.stream().map(RuleConfig::new).toList());
        }

        boolean matches(VirtualModule module, List<SignalRules.Row> rows, int nextTrigger, int nextOutput) {
            if (enabled != module.enabled() || trigger != nextTrigger || triggerChannel != triggerChannel(module, nextTrigger)
                    || gate != (int) module.value("logicMatch") || output != nextOutput
                    || power != (int) module.value("logicPower") || pulse != (module.value("logicMode") != 0)
                    || pulseTicks != (long) module.value("logicPulse") || rules.size() != rows.size()) return false;
            if (trigger == 5 && (hurtMode != (int) module.value("hurtMode") || hurtDuration != (long) module.value("hurtDuration")
                    || hurtCooldown != (long) module.value("hurtCooldown"))) return false;

            for (int index = 0; index < rows.size(); index++)
                if (!rules.get(index).matches(rows.get(index))) return false;
            return true;
        }

        private static int triggerChannel(VirtualModule module, int trigger) {
            return trigger == 2 || trigger == 3 ? (int) module.value("channel") : 0;
        }
    }

    private static final class Clock {
        final Configuration config;
        boolean previous;
        long until;

        Clock(Configuration config) { this.config = config; }
    }
 private final Map<UUID,Clock> clocks=new HashMap<>();private final Map<UUID,net.minecraft.nbt.CompoundTag> runtime=new HashMap<>();private HeartBlockEntity owner;private long tick=Long.MIN_VALUE;
 public net.minecraft.nbt.CompoundTag snapshot(UUID id){return runtime.getOrDefault(id,new net.minecraft.nbt.CompoundTag()).copy();}
 public void clear(){clocks.clear();runtime.clear();tick=Long.MIN_VALUE;if(owner!=null)owner.wireless().programOutputs("signal_logic",Map.of());owner=null;}
 static boolean gate(int gate, int enabled, int matched) {
  if (enabled == 0) return false;
  return switch (gate) {
   case 0 -> matched == enabled;
   case 1 -> matched > 0;
   case 2 -> matched % 2 == 1;
   case 3 -> matched != enabled;
   case 4 -> matched == 0;
   case 5 -> matched % 2 == 0;
   case 6 -> enabled == 1 && matched == 0;
   default -> false;
  };
 }
 private static boolean ready(HeartBlockEntity heart, int channel, int output) {
  return channel>0 && channel<=heart.wireless().size() && channel!=output
    && heart.wireless().channel(channel-1).configured();
 }
 private static void sample(HeartBlockEntity heart, Map<Integer,Integer> inputs, int channel) {
  if(channel>0 && channel<=heart.wireless().size())
   inputs.computeIfAbsent(channel, c -> heart.wireless().strength(c-1));
 }
 public void tick(HeartBlockEntity heart){long now=heart.getLevel().getGameTime();if(tick==now)return;tick=now;owner=heart;runtime.clear();var outputs=new HashMap<Integer,Integer>();var trace=new HashMap<UUID,Map<Integer,Integer>>();var keep=new HashSet<UUID>();
  var inputs=new HashMap<Integer,Integer>();var eligible=new HashMap<UUID,Boolean>();
  for(var m:heart.modules().all())if(m.type().equals("signal_logic")){eligible.put(m.id(),heart.operational()&&heart.wireless().master()&&HeartModules.triggered(m,heart));for(var r:m.signalRules().rows()){sample(heart,inputs,(int)r.value("signalInput"));if(SignalRules.compares(r))sample(heart,inputs,(int)r.value("signalCompare"));}}
  for(var m:heart.modules().all())if(m.type().equals("signal_logic")){
   var data=new net.minecraft.nbt.CompoundTag();var rows=new net.minecraft.nbt.ListTag();boolean valid=true;int count=0,matches=0;int output=(int)m.value("logicChannel");
   var rules=m.signalRules().rows();
   for(var r:rules){int channel=(int)r.value("signalInput"), other=(int)r.value("signalCompare");
    boolean ready=ready(heart,channel,output)&&(!SignalRules.compares(r)||ready(heart,other,output));
    boolean match=ready&&SignalRules.matches(r,inputs.getOrDefault(channel,0),inputs.getOrDefault(other,0));var row=new net.minecraft.nbt.CompoundTag();row.putUUID("Id",r.id());row.putBoolean("Match",match);row.putBoolean("Ready",ready);rows.add(row);if(r.enabled()){count++;valid&=ready;if(match)matches++;}}
   boolean matched=valid&&gate((int)m.value("logicMatch"),count,matches);boolean enabled=eligible.getOrDefault(m.id(),false);boolean ready=ModuleHealthPhase.channelStatus(output,heart).equals("ready");boolean condition=enabled&&ready&&matched;
   Clock clock=clocks.get(m.id());int trigger=(int)m.value("trigger");
   if(clock==null||!clock.config.matches(m,rules,trigger,output)){
    clock=new Clock(new Configuration(m,rules,trigger,output));clocks.put(m.id(),clock);
   }
   keep.add(m.id());
   if(!enabled||!ready){clock.previous=false;clock.until=0;}else if(condition&&!clock.previous)clock.until=now+(long)m.value("logicPulse");clock.previous=condition;
   boolean powered=enabled&&ready&&(m.value("logicMode")==0?condition:now<clock.until);if(powered){outputs.merge(output-1,(int)m.value("logicPower"),Math::max);ChannelDiagnostics.record(trace,m.id(),output-1,(int)m.value("logicPower"));}
   data.put("Rows",rows);data.putBoolean("Matched",matched);data.putBoolean("Active",powered);data.putBoolean("InputsValid",count>0&&valid);data.putString("ChannelStatus",ModuleHealthPhase.channelStatus(output,heart));runtime.put(m.id(),data);
  }
  clocks.keySet().retainAll(keep);heart.wireless().programOutputs("signal_logic",outputs,trace);
 }
}
