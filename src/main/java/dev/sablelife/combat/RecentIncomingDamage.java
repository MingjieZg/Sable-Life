package dev.sablelife.combat;

import dev.sablelife.attack.CreatureAttackSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Runtime damage received by one creature, coalesced by source and tick. */
public final class RecentIncomingDamage {
    public static final int WINDOW_TICKS = 100;
    private static final int MAX_ATTACKERS = 64;

    private static final class Contribution {
        final long tick;
        double amount;

        Contribution(long tick, double amount) {
            this.tick = tick;
            this.amount = amount;
        }
    }

    private static final class History {
        final ArrayDeque<Contribution> hits = new ArrayDeque<>();
        double total;
        long scoreTick = Long.MIN_VALUE;
        double score;

        long latestTick() {
            return hits.getLast().tick;
        }

        boolean active(long now) {
            long latest = latestTick();
            return now >= latest && now - latest < WINDOW_TICKS;
        }

        void record(long now, double loss) {
            while (!hits.isEmpty() && now - hits.getFirst().tick >= WINDOW_TICKS) {
                total -= hits.removeFirst().amount;
            }
            if (hits.isEmpty()) total = 0;
            var latest = hits.peekLast();
            if (latest != null && latest.tick == now) latest.amount += loss;
            else hits.addLast(new Contribution(now, loss));
            total += loss;
            scoreTick = Long.MIN_VALUE;
        }

        double score(long now) {
            if (!active(now)) return 0;
            if (now - hits.getFirst().tick < WINDOW_TICKS) return total;
            if (scoreTick != now) {
                double recent = total;
                for (var hit : hits) {
                    if (now - hit.tick < WINDOW_TICKS) break;
                    recent -= hit.amount;
                }
                score = Math.max(0, recent);
                scoreTick = now;
            }
            return score;
        }
    }

    private final Map<UUID, History> attackers = new HashMap<>();
    private long latestTick = Long.MIN_VALUE;

    public void record(UUID attacker, long now, double loss) {
        if (attacker == null || !Double.isFinite(loss) || loss <= 0) return;
        if (now < latestTick) attackers.clear();
        latestTick = now;
        var history = attackers.get(attacker);
        if (history == null) {
            if (attackers.size() >= MAX_ATTACKERS) evict(now);
            history = new History();
            attackers.put(attacker, history);
        }
        history.record(now, loss);
    }

    /** Prefer dropping expired records, then the least recently active source. */
    private void evict(long now) {
        UUID oldest = null;
        long oldestTick = Long.MAX_VALUE;
        Iterator<Map.Entry<UUID, History>> iterator = attackers.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var history = entry.getValue();
            if (!history.active(now)) {
                iterator.remove();
            } else if (oldest == null || history.latestTick() < oldestTick
                    || history.latestTick() == oldestTick && entry.getKey().compareTo(oldest) < 0) {
                oldest = entry.getKey();
                oldestTick = history.latestTick();
            }
        }
        if (attackers.size() >= MAX_ATTACKERS) attackers.remove(oldest);
    }

    public double score(UUID attacker, long now) {
        var history = attackers.get(attacker);
        return history == null ? 0 : history.score(now);
    }

    public Iterable<UUID> attackers(long now) {
        return () -> attackers.entrySet().stream().filter(entry -> entry.getValue().active(now)).map(Map.Entry::getKey).iterator();
    }

    /** Resolve a real, targetable combat source. The summon is the attacker if it landed the hit. */
    public static @Nullable UUID attacker(@Nullable UUID knownCreature, @Nullable DamageSource source,
                                          @Nullable Entity legacyAttacker) {
        if (knownCreature != null) return knownCreature;
        if (source instanceof CreatureAttackSource attack && attack.creatureOwner() != null) return attack.creatureOwner();
        if (source == null) return entityAttacker(legacyAttacker);
        var direct = entityAttacker(source.getDirectEntity());
        if (direct != null) return direct;
        var indirect = entityAttacker(source.getEntity());
        return indirect != null ? indirect : BodyExplosionDamage.cannonOwner(source);
    }

    private static @Nullable UUID entityAttacker(@Nullable Entity entity) {
        if (entity instanceof LivingEntity living) return living instanceof EntityHitbox ? null : living.getUUID();
        if (entity == null) return null;
        var data = entity.getPersistentData();
        if (data.hasUUID("SableLifeAttackOwner")) return data.getUUID("SableLifeAttackOwner");
        return entity instanceof Projectile projectile && projectile.getOwner() instanceof LivingEntity shooter
                && !(shooter instanceof EntityHitbox) ? shooter.getUUID() : null;
    }
}
