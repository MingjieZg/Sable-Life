package dev.sablelife.attack;

import dev.sablelife.module.VirtualModule;
import java.util.HashSet;
import java.util.UUID;

public record ProjectilePiercing(int passes, double retention) {
    public static ProjectilePiercing from(VirtualModule m) {
        return new ProjectilePiercing(m.value("pierceEnabled")==1 ? (int)m.value("pierceCount") : 0,
                m.value("pierceRetention") / 100);
    }

    public double totalDamage(double initial) {
        double total=initial;
        for(int i=0;i<passes;i++) {
            initial*=retention;
            total+=initial;
        }
        return total;
    }

    static Flight begin(VirtualModule m) {
        return m.value("pierceEnabled")==1 ? new Flight(from(m)) : null;
    }

    // One bounded history for both legs of a reflected projectile.
    static final class Flight {
        private final HashSet<UUID> victims=new HashSet<>();
        final ProjectilePiercing rule;
        Flight(ProjectilePiercing rule) { this.rule=rule; }
        boolean available() { return victims.size()<rule.passes; }
        boolean passed(UUID id) { return victims.contains(id); }
        boolean pass(UUID id) {
            return available() && victims.add(id);
        }

        void save(net.minecraft.nbt.CompoundTag tag) {
            tag.putInt("PierceCount",rule.passes);
            tag.putDouble("PierceRetention",rule.retention);
            var ids=new net.minecraft.nbt.ListTag();
            for(var id:victims) ids.add(net.minecraft.nbt.NbtUtils.createUUID(id));
            tag.put("PiercedTargets",ids);
        }

        static Flight load(net.minecraft.nbt.CompoundTag tag) {
            int count=tag.getInt("PierceCount");
            double ratio=tag.getDouble("PierceRetention");
            if(count<1 || count>16 || !(ratio>=0 && ratio<=1)) return null;
            var flight=new Flight(new ProjectilePiercing(count,ratio));
            var ids=tag.getList("PiercedTargets",net.minecraft.nbt.Tag.TAG_INT_ARRAY);
            if(ids.size()>count) return null;
            for(int i=0;i<ids.size();i++) {
                if(ids.getIntArray(i).length!=4) return null;
                flight.victims.add(net.minecraft.nbt.NbtUtils.loadUUID(ids.get(i)));
            }
            return flight;
        }
    }
}
