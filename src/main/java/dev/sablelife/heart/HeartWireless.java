package dev.sablelife.heart;

import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import com.simibubi.create.infrastructure.config.AllConfigs;
import dev.sablelife.api.core.CoreSignalApi;
import dev.sablelife.compat.sable.SableBodyProbe;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Registers real Create transmitters; Sable's Create mixin projects plot coordinates for range checks. */
public final class HeartWireless {
    public static final int CHANNELS = 65535;
    private static final String OVERRIDE_OUTPUT = "core_override";
    private static final int OVERRIDE_PULSE_TICKS = 20;
    private static final int INTERNAL_PROGRAM_MODE = 3;
    private final HeartBlockEntity heart;
    private final java.util.List<WirelessChannel> channels = new java.util.ArrayList<>();
    private final java.util.Map<Integer, Transmitter> transmitters = new java.util.HashMap<>();
    private final java.util.Map<Integer, Receiver> receivers = new java.util.HashMap<>();
    private boolean master = true;
    private boolean legacyChannels;
    private long elapsed, lastTick = Long.MIN_VALUE;
    private long overrideOutputUntil = Long.MIN_VALUE;
    private java.util.List<Integer> configuredChannels;
    private java.util.List<Integer> faceChannels;
    private int faceRevision;

    public int faceRevision() { return faceRevision; }

    private void facesChanged() {
        faceChannels = null;
        faceRevision++;
        heart.setChanged();
    }

    public int strength(int index) {
        if (index < 0 || index >= size()) return 0;
        return channels.get(index).receiving() ? input(index) : output(index);
    }

    public void collectOutputFaces(java.util.Map<dev.sablelife.module.ModuleSignals.Face,Integer> signals) {
        if (!master || !heart.operational()) return;
        if (faceChannels == null) {
            faceChannels = java.util.stream.IntStream.range(0,size())
                    .filter(i -> !channels.get(i).outputFaces().isEmpty()).boxed().toList();
        }
        for (int index : faceChannels) {
            var channel = channels.get(index);
            if (!channel.configured()) continue;
            int power = strength(index);
            for (var anchor : channel.outputFaces()) {
                if (!anchor.status(heart).equals("valid")) continue;
                var target = anchor.position(anchor.body(heart)).relative(anchor.face());
                if (!heart.getLevel().hasChunkAt(target)) continue;
                signals.merge(new dev.sablelife.module.ModuleSignals.Face(target, anchor.face().getOpposite()), power, Math::max);
            }
        }
    }
    private final dev.sablelife.module.ProgramSignals programSources = new dev.sablelife.module.ProgramSignals();
    private java.util.Map<Integer, Integer> programOutputs = java.util.Map.of();
    private @Nullable AddonWirelessSignals addonSignals;
    // Reuse the pulse clock, keeping built-in outputs separate from internal-only addon signals.
    private @Nullable AddonWirelessSignals modulePulses;
    public record ModuleOutput(net.minecraft.world.item.ItemStack red, net.minecraft.world.item.ItemStack blue, int power) {}
    private final java.util.Map<java.util.UUID,Transmitter> moduleTransmitters=new java.util.HashMap<>();
    private static final class Latch { int held; boolean armed=true;
        void sample(int raw,boolean reset){if(reset){held=0;armed=raw==0;return;}if(raw==0)armed=true;else if(armed){held=raw;armed=false;}}
    }
    private final java.util.Map<Integer,Latch> latches=new java.util.HashMap<>();
    private java.util.List<Integer> latchChannels;
    private int powerAt(int index,long time){var c=channels.get(index);if(c.value(7)!=0&&!c.receiving())return c.configured()?latches.containsKey(index)?latches.get(index).held:0:0;return rawPowerAt(index,time);}
    private int rawPowerAt(int index, long time) {
        var channel = channels.get(index);
        if (channel.programmed()) {
            if (!channel.configured()) return 0;
            int power = programOutputs.getOrDefault(index, 0);
            if (modulePulses != null) power = Math.max(power, modulePulses.strength(index));
            return addonSignals != null && channel.value(6) == INTERNAL_PROGRAM_MODE
                    ? Math.max(power, addonSignals.strength(index)) : power;
        }
        return channel.powerAt(time);
    }

    private static boolean addonChannel(WirelessChannel channel) {
        return channel.value(6) == INTERNAL_PROGRAM_MODE && channel.configured();
    }

    private boolean addonAccess() {
        return master && !heart.isRemoved() && heart.getLevel() instanceof ServerLevel level
                && level.getServer().isSameThread() && heart.operational();
    }

    public boolean addonInternalChannel(int channel) {
        return channel >= 1 && channel <= channels.size() && addonAccess()
                && addonChannel(channels.get(channel - 1));
    }

    public int addonInternalStrength(int channel) {
        return addonInternalChannel(channel) ? powerAt(channel - 1, Math.max(0, elapsed - 1)) : 0;
    }

    /** Built-in events may drive either configured sequence mode. Channel numbers start at one. */
    public boolean queueModulePulse(ResourceLocation source, int channel, int strength, int ticks) {
        if (source == null || strength < 1 || strength > 15 || ticks < 1 || ticks > CoreSignalApi.MAX_PULSE_TICKS
                || channel < 1 || channel > channels.size() || !addonAccess()) return false;
        var target = channels.get(channel - 1);
        if (!target.programmed() || !target.configured()) return false;
        if (modulePulses == null) modulePulses = new AddonWirelessSignals();
        modulePulses.pulse(source, channel - 1, strength, ticks);
        return true;
    }

    public boolean queueAddonPulse(ResourceLocation source, int channel, int strength, int ticks) {
        if (source == null || strength < 1 || strength > 15 || ticks < 1 || ticks > CoreSignalApi.MAX_PULSE_TICKS
                || !addonInternalChannel(channel)) return false;
        if (addonSignals == null) addonSignals = new AddonWirelessSignals();
        addonSignals.pulse(source, channel - 1, strength, ticks);
        return true;
    }

    /** Replaces the addon's module output frame at the start of the next wireless tick. */
    public void publishAddonModuleSignals(Map<UUID, Map<Integer, Integer>> outputs) {
        if (outputs.isEmpty()) {
            if (addonSignals != null) addonSignals.stageModuleSignals(Map.of());
            return;
        }
        if (!addonAccess()) return;
        var valid = new HashMap<UUID, Map<Integer, Integer>>();
        outputs.forEach((id, signals) -> {
            var row = new HashMap<Integer, Integer>();
            signals.forEach((channel, power) -> {
                if (channel >= 1 && channel <= channels.size() && addonChannel(channels.get(channel - 1))
                        && power >= 1 && power <= 15) row.put(channel - 1, power);
            });
            if (!row.isEmpty()) valid.put(id, Map.copyOf(row));
        });
        if (addonSignals == null && !valid.isEmpty()) addonSignals = new AddonWirelessSignals();
        if (addonSignals != null) addonSignals.stageModuleSignals(valid);
    }

    /** Stops module holds without touching timed pulses or the built-in producers. */
    public void clearAddonModuleSignals() {
        if (addonSignals == null) return;
        addonSignals.clearModuleSignals();
        if (addonSignals.empty()) addonSignals = null;
    }
    /** Snapshot reset inputs before sampling: no recursive channel evaluation or order-dependent reset chains. */
    private void refreshLatches(long time){
        if(!master||!heart.operational()){latches.clear();return;}
        if(latchChannels==null)latchChannels=java.util.stream.IntStream.range(0,size()).filter(i->channels.get(i).configured()&&!channels.get(i).receiving()&&channels.get(i).value(7)!=0).boxed().toList();
        var resets=new boolean[latchChannels.size()];
        for(int n=0;n<resets.length;n++){int reset=channels.get(latchChannels.get(n)).value(8)-1;resets[n]=resetStrengthAt(reset,time)>0;}
        for(int n=0;n<resets.length;n++){int i=latchChannels.get(n);latches.computeIfAbsent(i,k->new Latch()).sample(rawPowerAt(i,time),resets[n]);}
    }
    private final java.util.Map<String,java.util.Map<java.util.UUID,java.util.Map<Integer,Integer>>> contributionSources=new java.util.HashMap<>();
    public java.util.Map<java.util.UUID,Integer> moduleContributions(int channel){
        var result=new java.util.LinkedHashMap<java.util.UUID,Integer>();if(!master||!heart.operational())return result;
        contributionSources.values().forEach(rows->rows.forEach((id,values)->{int power=values.getOrDefault(channel,0);if(power>0)result.merge(id,power,Math::max);}));
        if (addonSignals != null && channel >= 0 && channel < channels.size() && addonChannel(channels.get(channel)))
            addonSignals.addContributions(channel, result);
        return java.util.Map.copyOf(result);
    }
    public void programOutputs(String source,java.util.Map<Integer,Integer> outputs,java.util.Map<java.util.UUID,java.util.Map<Integer,Integer>> details){
        programOutputs(source,outputs);var accepted=new java.util.HashMap<java.util.UUID,java.util.Map<Integer,Integer>>();
        if(master&&heart.operational())details.forEach((id,values)->{var valid=new java.util.HashMap<Integer,Integer>();values.forEach((c,p)->{if(c>=0&&c<size()&&channels.get(c).programmed()&&channels.get(c).configured()&&p>0&&outputs.getOrDefault(c,0)>=p)valid.put(c,Math.clamp(p,0,15));});if(!valid.isEmpty())accepted.put(id,java.util.Map.copyOf(valid));});
        if(!accepted.isEmpty())contributionSources.put(source,java.util.Map.copyOf(accepted));
    }
    public void programOutputs(String source, java.util.Map<Integer, Integer> outputs) {
        contributionSources.remove(source);
        var next = new java.util.HashMap<Integer, Integer>();
        if (master && heart.operational()) outputs.forEach((index, value) -> {
            if (index >= 0 && index < size() && channels.get(index).programmed() && channels.get(index).configured()) next.put(index, Math.clamp(value, 0, 15));
        });
        programSources.set(source, next);
        programOutputs = programSources.combined();
        refreshLatches(Math.max(0,elapsed-1));
        for (var entry : transmitters.entrySet()) {
            var transmitter = entry.getValue(); int power = powerAt(entry.getKey(), Math.max(0, elapsed - 1));
            if (transmitter.power != power) { transmitter.power = power; Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(transmitter.level, transmitter); }
        }
    }
    /** Independent module frequencies: no sequencer channel or waveform is involved. */
    public void moduleFrequencies(java.util.Map<java.util.UUID,ModuleOutput> outputs) {
        if(!(heart.getLevel() instanceof ServerLevel level)) return;
        var wanted=master && heart.operational() ? outputs : java.util.Map.<java.util.UUID,ModuleOutput>of();
        var iterator=moduleTransmitters.entrySet().iterator();
        while(iterator.hasNext()) {
            var entry=iterator.next(); var value=wanted.get(entry.getKey());
            if(value==null || !entry.getValue().key.equals(Couple.create(Frequency.of(value.red()),Frequency.of(value.blue())))) {
                removeModuleTransmitter(entry.getValue()); iterator.remove();
            }
        }
        wanted.forEach((id,value)->{
            if(value.red().isEmpty()&&value.blue().isEmpty()) return;
            var transmitter=moduleTransmitters.get(id); int power=Math.clamp(value.power(),0,15);
            if(transmitter==null) {
                transmitter=new Transmitter(value.red(),value.blue(),level); transmitter.power=power;
                moduleTransmitters.put(id,transmitter); Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(level,transmitter);
            } else if(transmitter.power!=power || level.getGameTime()%5==0) {
                transmitter.power=power; Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(level,transmitter);
            }
        });
    }
    public void clearModuleFrequencies(java.util.Set<java.util.UUID> ids){
        for(var id:ids){var transmitter=moduleTransmitters.remove(id);if(transmitter!=null)removeModuleTransmitter(transmitter);}
    }
    private void removeModuleTransmitter(Transmitter transmitter) {
        transmitter.power=0;
        if(transmitter.level.getServer().isRunning()) {
            Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(transmitter.level,transmitter);
            Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(transmitter.level,transmitter);
        }
    }
    public HeartWireless(HeartBlockEntity heart) {
        this.heart = heart;
    }
    public int size() { return channels.size(); }
    public WirelessChannel channel(int index) { return index >= 0 && index < channels.size() ? channels.get(index) : new WirelessChannel(); }
    public int limit() { return dev.sablelife.SableLifeServerConfig.maximumWirelessChannels(); }
    public int add() {
        return addWithMode(0);
    }
    public int addInternalSequence() {
        return addWithMode(3);
    }
    private int addWithMode(int mode) {
        if (channels.size() >= limit()) return -1;
        var channel = new WirelessChannel();
        channel.set(0, 1);
        channel.set(6, mode);
        channel.onChange(() -> configurationChanged(channel));
        channel.onFacesChanged(this::facesChanged);
        channels.add(channel);
        facesChanged();
        configuredChannels = null;
        latchChannels = null;
        heart.setChanged();
        return channels.size() - 1;
    }
    public boolean remove(int index) {
        if (index < 0 || index >= channels.size()) return false;
        stop(); channels.remove(index); facesChanged();
        for (var channel : channels) channel.channelRemoved(index);
        configuredChannels=null;latchChannels=null;
        boolean changed = false;
        for (var module : heart.modules().all()) changed |= module.wirelessChannelDeleted(index);
        heart.modules().summonedWeapons.mineOutputChannelDeleted(index);
        heart.modules().sensorMine().outputChannelDeleted(index);
        heart.overrideChannelDeleted(index);
        if (heart.terrainSettings().channelDeleted(index)) heart.terrainBreaker().clear();
        if (changed) heart.modules().changed();
        heart.setChanged(); return true;
    }
    public void finishMigration() {
        if (!legacyChannels) return;
        int keep = 0;
        for (int i = 0; i < channels.size(); i++) {
            var channel = channels.get(i);
            if (!channel.name().isEmpty() || !channel.first().isEmpty() || !channel.second().isEmpty() || channel.value(0) != 0
                    || channel.value(1) != 0 || channel.value(2) != 20 || channel.value(3) != 20
                    || channel.value(4) != 15 || channel.value(5) != 1 || channel.value(7)!=0 || channel.value(8)!=0 || channel.receiving() || !channel.outputFaces().isEmpty()) keep = i + 1;
        }
        for (var module : heart.modules().all()) if (module.value("trigger") >= 2)
            keep = Math.max(keep, Math.min(channels.size(), (int) module.value("channel") + 1));
        while (channels.size() > keep) channels.removeLast();
        facesChanged();
        configuredChannels=null;latchChannels=null;legacyChannels = false;
    }
    public boolean master() { return master; }
    public void master(boolean value) {
        master = value;
        if (!value) {
            stop();
            heart.modules().onWirelessDisabled();
        }
    }
    public long elapsed() { return elapsed; }
    public int output(int index) {
        if (!master || !heart.operational() || index < 0 || index >= size()) return 0;
        return powerAt(index, Math.max(0, elapsed - 1));
    }
    public int input(int index) {
        var receiver = receivers.get(index);
        return receiver == null || !master || !heart.operational() ? 0 : receiver.power;
    }

    /** RX channels use received power. Other configured channels use effective output, including latch state. */
    public int resetStrength(int index) {
        return master && heart.operational() ? resetStrengthAt(index, Math.max(0, elapsed - 1)) : 0;
    }

    private int resetStrengthAt(int index, long time) {
        if (index < 0 || index >= size()) return 0;
        var channel = channels.get(index);
        if (!channel.configured()) return 0;
        return channel.receiving() ? input(index) : powerAt(index, time);
    }

    void overrideSucceeded() {
        int index = heart.overrideSettings().outputChannel() - 1;
        if (!master || !heart.operational() || index < 0 || index >= size()) return;
        var channel = channels.get(index);
        if (!channel.configured() || !channel.programmed()) return;
        overrideOutputUntil = heart.getLevel().getGameTime() + OVERRIDE_PULSE_TICKS;
        programOutputs(OVERRIDE_OUTPUT, java.util.Map.of(index, 15));
    }

    public void start() { stop(); elapsed = 0; lastTick = Long.MIN_VALUE; }
    public void tick(ServerLevel level) {
        if (!heart.operational() || heart.isRemoved()) { stop(); return; }
        if (lastTick == level.getGameTime()) return;
        lastTick = level.getGameTime();
        if (modulePulses != null) {
            modulePulses.tick();
            if (modulePulses.empty()) modulePulses = null;
        }
        if (addonSignals != null) {
            addonSignals.tick();
            if (addonSignals.empty()) addonSignals = null;
        }
        if (overrideOutputUntil != Long.MIN_VALUE && lastTick >= overrideOutputUntil) {
            overrideOutputUntil = Long.MIN_VALUE;
            programOutputs(OVERRIDE_OUTPUT, java.util.Map.of());
        }
        if (configuredChannels == null) configuredChannels = java.util.stream.IntStream.range(0, channels.size())
                .filter(i -> channels.get(i).configured()).boxed().toList();
        refreshLatches(elapsed);
        for (int i : configuredChannels) {
            if (!master || !channels.get(i).configured()) continue;
            if (channels.get(i).receiving()) {
                if (!receivers.containsKey(i)) {
                    var receiver = new Receiver(channels.get(i), level);
                    receivers.put(i, receiver);
                    Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(level, receiver);
                    receiver.readInitialPower();
                } else if (level.getGameTime() % 5 == 0) Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(level, receivers.get(i));
                continue;
            }
            if (!channels.get(i).transmitting()) continue;
            if (!transmitters.containsKey(i)) {
                transmitters.put(i, new Transmitter(channels.get(i), level));
                transmitters.get(i).power = powerAt(i, elapsed);
                Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(level, transmitters.get(i));
            } else {
                int value = powerAt(i, elapsed);
                if (transmitters.get(i).power != value || level.getGameTime() % 5 == 0) {
                    transmitters.get(i).power = value;
                    Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(level, transmitters.get(i));
                }
            }
        }
        if (elapsed < Long.MAX_VALUE - 1) elapsed++;
        heart.setChanged();
    }
    public void configurationChanged() { configuredChannels=null;latchChannels=null; stop(); }
    /** Rebuild only the edited channel; independent live signals and Override keep their clocks. */
    private void configurationChanged(WirelessChannel channel) {
        int index = channels.indexOf(channel);
        if (index < 0) return;
        configuredChannels = null;
        latchChannels = null;
        latches.remove(index);
        if (modulePulses != null) {
            modulePulses.removeChannel(index);
            if (modulePulses.empty()) modulePulses = null;
        }
        if (addonSignals != null && !addonChannel(channel)) {
            addonSignals.removeChannel(index);
            if (addonSignals.empty()) addonSignals = null;
        }
        var receiver = receivers.remove(index);
        if (receiver != null) {
            receiver.power = 0;
            if (receiver.level.getServer().isRunning())
                Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(receiver.level, receiver);
        }
        var transmitter = transmitters.remove(index);
        if (transmitter != null) removeModuleTransmitter(transmitter);
        if ((!channel.programmed() || !channel.configured()) && programOutputs.containsKey(index)) {
            programSources.removeChannel(index);
            programOutputs = programSources.combined();
            var sources = contributionSources.entrySet().iterator();
            while (sources.hasNext()) {
                var source = sources.next();
                if (source.getValue().values().stream().noneMatch(values -> values.containsKey(index))) continue;
                var rows = new java.util.HashMap<java.util.UUID,java.util.Map<Integer,Integer>>();
                source.getValue().forEach((id, values) -> {
                    if (!values.containsKey(index)) rows.put(id, values);
                    else {
                        var remaining = new java.util.HashMap<>(values);
                        remaining.remove(index);
                        if (!remaining.isEmpty()) rows.put(id, java.util.Map.copyOf(remaining));
                    }
                });
                if (rows.isEmpty()) sources.remove(); else source.setValue(java.util.Map.copyOf(rows));
            }
        }
        heart.setChanged();
    }
    public void stop() {
        overrideOutputUntil = Long.MIN_VALUE;
        addonSignals = null;
        modulePulses = null;
        latches.clear();
        contributionSources.clear();programSources.clear();
        programOutputs = java.util.Map.of();
        moduleTransmitters.values().forEach(this::removeModuleTransmitter); moduleTransmitters.clear();
        for (var receiver : receivers.values()) {
            receiver.power = 0;
            if (receiver.level.getServer().isRunning()) Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(receiver.level, receiver);
        }
        receivers.clear();
        for (var transmitter : transmitters.values()) {
            transmitter.power = 0;
            // Create clears all world networks during shutdown before some block entities unload.
            if (transmitter.level.getServer().isRunning()) {
                Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(transmitter.level, transmitter);
                Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(transmitter.level, transmitter);
            }
        }
        transmitters.clear();
    }
    public CompoundTag save(HolderLookup.Provider registries) {
        var tag = new CompoundTag(); var list = new ListTag();
        for (var channel : channels) list.add(channel.save(registries));
        tag.putBoolean("DynamicChannels", true); tag.put("Channels", list); tag.putBoolean("Master", master); tag.putLong("Elapsed", elapsed);
        return tag;
    }
    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        stop(); master = !tag.contains("Master") || tag.getBoolean("Master");
        elapsed = Math.max(0, tag.getLong("Elapsed")); lastTick = Long.MIN_VALUE;
        var list = tag.getList("Channels", 10);
        legacyChannels = !tag.getBoolean("DynamicChannels");
        channels.clear();
        facesChanged();
        configuredChannels=null;latchChannels=null;
        // Old saves retain all 16 numbers, including disabled slots referenced by modules.
        int count = tag.getBoolean("DynamicChannels") ? list.size() : list.isEmpty() ? 0 : Math.max(16, list.size());
        for (int i = 0; i < Math.min(CHANNELS, count); i++) { var channel=i < list.size() ? WirelessChannel.load(list.getCompound(i), registries) : new WirelessChannel(); channel.onChange(() -> configurationChanged(channel));channel.onFacesChanged(this::facesChanged);channels.add(channel); }
    }
    private final class Transmitter implements IRedstoneLinkable {
        private final ServerLevel level;
        private final Couple<Frequency> key;
        private int power;
        private Transmitter(WirelessChannel channel, ServerLevel level) {
            this(channel.first(),channel.second(),level);
        }
        private Transmitter(net.minecraft.world.item.ItemStack red,net.minecraft.world.item.ItemStack blue,ServerLevel level) { this.level=level; key=Couple.create(Frequency.of(red),Frequency.of(blue)); }
        @Override public int getTransmittedStrength() { return power; }
        @Override public void setReceivedStrength(int value) {}
        @Override public boolean isListening() { return false; }
        @Override public boolean isAlive() { return !heart.isRemoved() && heart.operational(); }
        @Override public Couple<Frequency> getNetworkKey() { return key; }
        @Override public BlockPos getLocation() { return heart.getBlockPos(); }
    }
    private final class Receiver implements IRedstoneLinkable {
        private final ServerLevel level;
        private final Couple<Frequency> key;
        private int power;
        private Receiver(WirelessChannel channel, ServerLevel level) { this.level = level; key = Couple.create(Frequency.of(channel.first()), Frequency.of(channel.second())); }

        private void readInitialPower() {
            // Create sends the initial power to its own link blocks. Sample it once for custom receivers.
            // Use world positions just as Sable does for Create's normal network updates.
            var position = SableBodyProbe.toWorld(level, Vec3.atCenterOf(getLocation()));
            double range = AllConfigs.server().logistics.linkRange.get();
            double rangeSquared = range * range;
            int strength = 0;
            for (var link : Create.REDSTONE_LINK_NETWORK_HANDLER.getNetworkOf(level, this)) {
                if (link == this || !link.isAlive()) continue;
                var source = SableBodyProbe.toWorld(level, Vec3.atCenterOf(link.getLocation()));
                if (position.distanceToSqr(source) < rangeSquared) {
                    strength = Math.max(strength, link.getTransmittedStrength());
                    if (strength >= 15) break;
                }
            }
            setReceivedStrength(strength);
        }

        @Override public int getTransmittedStrength() { return 0; }
        @Override public void setReceivedStrength(int value) { power = Math.clamp(value, 0, 15); }
        @Override public boolean isListening() { return true; }
        @Override public boolean isAlive() { return !heart.isRemoved() && heart.operational(); }
        @Override public Couple<Frequency> getNetworkKey() { return key; }
        @Override public BlockPos getLocation() { return heart.getBlockPos(); }
    }
}
