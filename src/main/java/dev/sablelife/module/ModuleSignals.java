package dev.sablelife.module;

import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import java.util.*;

/** Server-only ephemeral output at sensor anchors. Cleared on death, unload and reset. */
public final class ModuleSignals {
    public record Face(BlockPos pos, Direction outward) {}
    private record FaceOutputs(Map<Face, Integer> power, Map<Face, Integer> broadcast) {
        private static final FaceOutputs EMPTY = new FaceOutputs(Map.of(), Map.of());

        private FaceOutputs snapshot() {
            var savedPower = Map.copyOf(power);
            return new FaceOutputs(savedPower, broadcast == power ? savedPower : Map.copyOf(broadcast));
        }
    }

    private static final Map<ServerLevel, Map<HeartBlockEntity, Map<BlockPos, Integer>>> LEVELS = new WeakHashMap<>();
    private static final Map<ServerLevel, Map<HeartBlockEntity, FaceOutputs>> FACES = new WeakHashMap<>();
    // Wireless marker outputs are weak: a neighboring solid block must not relay to diagonal cells.
    private static final Map<ServerLevel, Map<HeartBlockEntity, FaceOutputs>> WEAK_FACES = new WeakHashMap<>();
    private static final Map<ServerLevel,Map<BlockPos,Map<HeartBlockEntity,Integer>>> POSITION_INDEX=new WeakHashMap<>();
    private static final Map<ServerLevel,Map<Face,Map<HeartBlockEntity,Integer>>> FACE_INDEX=new WeakHashMap<>(),WEAK_INDEX=new WeakHashMap<>();
    private static <K> void indexUpdate(Map<ServerLevel,Map<K,Map<HeartBlockEntity,Integer>>> index,ServerLevel level,HeartBlockEntity heart,Map<K,Integer> old,Map<K,Integer> next){
        var positions=index.computeIfAbsent(level,k->new java.util.HashMap<>());var keys=new HashSet<>(old.keySet());keys.addAll(next.keySet());
        for(var key:keys){
            if(Objects.equals(old.get(key),next.get(key)))continue;
            var publishers=positions.computeIfAbsent(key,k->new WeakHashMap<>());
            if(next.containsKey(key))publishers.put(heart,next.get(key));else publishers.remove(heart);
            if(publishers.isEmpty())positions.remove(key);
        }
        if(positions.isEmpty())index.remove(level);
    }
    private static <K> int indexedSignal(Map<ServerLevel,Map<K,Map<HeartBlockEntity,Integer>>> index,ServerLevel level,K key){
        var positions=index.get(level);var publishers=positions==null?null:positions.get(key);if(publishers==null)return 0;
        int value=0;for(var entry:publishers.entrySet())if(!entry.getKey().isRemoved()&&entry.getKey().operational())value=Math.max(value,entry.getValue());return value;
    }
    public static boolean connects(ServerLevel level, BlockPos pos, Direction outward) {
        var face = new Face(pos, outward);
        return connects(FACE_INDEX, level, face) || connects(WEAK_INDEX, level, face);
    }
    private static boolean connects(Map<ServerLevel, Map<Face, Map<HeartBlockEntity, Integer>>> index, ServerLevel level, Face face) {
        var positions=index.get(level);
        var publishers=positions==null?null:positions.get(face);
        if(publishers!=null)for(var heart:publishers.keySet())if(!heart.isRemoved()&&heart.operational())return true;
        return false;
    }

    public static int signal(ServerLevel level, BlockPos pos, Direction query) {
        return Math.max(directSignal(level, pos, query), indexedSignal(WEAK_INDEX, level, new Face(pos, query.getOpposite())));
    }
    public static int directSignal(ServerLevel level, BlockPos pos, Direction query) {
        return Math.max(signal(level, pos), indexedSignal(FACE_INDEX, level, new Face(pos, query.getOpposite())));
    }

    public static void updateFaces(HeartBlockEntity heart, Map<Face, Integer> next) {
        updateFaces(FACES, FACE_INDEX, heart, new FaceOutputs(next, next));
    }
    public static void updateWeakFaces(HeartBlockEntity heart, Map<Face, Integer> next) {
        updateWeakFaces(heart, next, Map.of());
    }
    static void updateWeakFaces(HeartBlockEntity heart, Map<Face, Integer> broadcast, Map<Face, Integer> marked) {
        Map<Face, Integer> power = broadcast;
        if (!marked.isEmpty()) {
            if (broadcast.isEmpty()) power = marked;
            else {
                power = new HashMap<>(broadcast);
                for (var output : marked.entrySet()) power.merge(output.getKey(), output.getValue(), Math::max);
            }
        }
        updateFaces(WEAK_FACES, WEAK_INDEX, heart, new FaceOutputs(power, broadcast));
    }

    private static void updateFaces(Map<ServerLevel, Map<HeartBlockEntity, FaceOutputs>> source,
                                    Map<ServerLevel, Map<Face, Map<HeartBlockEntity, Integer>>> index,
                                    HeartBlockEntity heart, FaceOutputs next) {
        if (!(heart.getLevel() instanceof ServerLevel level)) return;
        var cores = source.computeIfAbsent(level, ignored -> new WeakHashMap<>());
        var old = cores.getOrDefault(heart, FaceOutputs.EMPTY);
        if (old.equals(next)) return;
        if (next.power().isEmpty()) cores.remove(heart); else cores.put(heart, next.snapshot());
        if (old.power().equals(next.power())) return;
        indexUpdate(index, level, heart, old.power(), next.power());
        if (!level.getServer().isRunning()) return;

        var faces = new HashSet<>(old.power().keySet());
        faces.addAll(next.power().keySet());
        var broadcastPositions = new HashSet<BlockPos>();
        var releasedFaces = new ArrayList<Face>();
        var poweredFaces = new ArrayList<Face>();
        for (var face : faces) {
            var power = next.power().get(face);
            if (Objects.equals(old.power().get(face), power)) continue;
            if (!Objects.equals(old.broadcast().get(face), next.broadcast().get(face))) {
                broadcastPositions.add(face.pos());
            } else if (power == null || power == 0) {
                releasedFaces.add(face);
            } else {
                poweredFaces.add(face);
            }
        }
        for (var pos : broadcastPositions) {
            if (level.hasChunkAt(pos)) level.updateNeighborsAt(pos, level.getBlockState(pos).getBlock());
        }
        // When switching inputs on a receiver, deliver the released face before the powered face.
        notifyFaces(level, releasedFaces, broadcastPositions);
        notifyFaces(level, poweredFaces, broadcastPositions);
    }

    private static void notifyFaces(ServerLevel level, List<Face> faces, Set<BlockPos> alreadyBroadcast) {
        for (var face : faces) {
            var source = face.pos();
            var receiver = source.relative(face.outward());
            if (!alreadyBroadcast.contains(source) && level.hasChunkAt(source) && level.hasChunkAt(receiver)) {
                level.neighborChanged(receiver, level.getBlockState(source).getBlock(), source);
            }
        }
    }
    public static int signal(ServerLevel level, BlockPos pos) {
        return indexedSignal(POSITION_INDEX,level,pos);
    }

    public static void update(HeartBlockEntity heart, Map<BlockPos, Integer> next) {
        if (!(heart.getLevel() instanceof ServerLevel level)) return;
        var cores = LEVELS.computeIfAbsent(level, ignored -> new WeakHashMap<>());
        var old = cores.getOrDefault(heart, Map.of());
        if (old.equals(next)) return;
        var changed = new HashSet<BlockPos>(old.keySet()); changed.addAll(next.keySet());
        if (next.isEmpty()) cores.remove(heart); else cores.put(heart, Map.copyOf(next));
        indexUpdate(POSITION_INDEX,level,heart,old,next);
        for (var pos : changed) if (!Objects.equals(old.get(pos), next.get(pos)) && level.getServer().isRunning() && level.hasChunkAt(pos)) {
            level.updateNeighborsAt(pos, level.getBlockState(pos).getBlock());
        }
    }
    public static void clear(HeartBlockEntity heart) { update(heart, Map.of()); updateFaces(heart, Map.of()); updateWeakFaces(heart, Map.of()); }
    /** Teardown must not turn off blocks after Sable has removed their native rigid bodies. */
    public static void forget(HeartBlockEntity heart) {
        if (!(heart.getLevel() instanceof ServerLevel level)) return;
        forget(LEVELS,POSITION_INDEX,level,heart);
        forgetFaces(FACES, FACE_INDEX, level, heart);
        forgetFaces(WEAK_FACES, WEAK_INDEX, level, heart);
    }
    private static void forgetFaces(Map<ServerLevel, Map<HeartBlockEntity, FaceOutputs>> source,
                                    Map<ServerLevel, Map<Face, Map<HeartBlockEntity, Integer>>> index,
                                    ServerLevel level, HeartBlockEntity heart) {
        var cores = source.get(level);
        if (cores == null) return;
        var old = cores.remove(heart);
        if (old != null) indexUpdate(index, level, heart, old.power(), Map.of());
        if (cores.isEmpty()) source.remove(level);
    }
    private static <K> void forget(Map<ServerLevel,Map<HeartBlockEntity,Map<K,Integer>>> source,Map<ServerLevel,Map<K,Map<HeartBlockEntity,Integer>>> index,ServerLevel level,HeartBlockEntity heart) {
        var cores=source.get(level);if(cores==null)return;var old=cores.remove(heart);if(old!=null)indexUpdate(index,level,heart,old,Map.of());if(cores.isEmpty())source.remove(level);
    }
    private ModuleSignals() {}
}
