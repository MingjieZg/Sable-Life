package dev.sablelife.compat.photomancy;

import com.mojang.logging.LogUtils;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockPlaceContext;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockSaveContext;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintPlaceSession;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintBlockMapper;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintEvent;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintEventRegistry;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintMapperRegistry;
import dev.sablelife.SableLife;
import dev.sablelife.compat.OptionalMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** Rebinds receivers only to Walker cores placed by the same structure blueprint. */
final class WalkerRemoteBlueprintCompat implements SableBlueprintBlockMapper {
    private static final String REMOTE = "letitwalk_remote";
    private static final String WALKER = "let_it_walk";
    private static final String CORE_ID = "walkerId";
    private static final String LINK = "linkedWalker";
    private static final String TARGET = "sablelife:walker_remote_target";
    private static final String LEGACY_LINK = "sablelife:walker_remote_legacy";
    // Native Walker IDs are random version-4 UUIDs. Keep explicit-but-unresolved receivers out of auto-detection.
    private static final UUID PENDING = new UUID(0, 0);
    private static final org.slf4j.Logger LOGGER = LogUtils.getLogger();

    private final WalkerAccess access;
    private final Set<Block> coreBlocks;
    private final WalkerMapperRegistration<Block, SableBlueprintBlockMapper> registration;
    private final Map<BlueprintPlaceSession, Placement> placements = new WeakHashMap<>();
    private boolean loggedFailure;

    private WalkerRemoteBlueprintCompat(WalkerAccess access, Set<Block> coreBlocks) {
        this.access = access;
        this.coreBlocks = Set.copyOf(coreBlocks);
        registration = new WalkerMapperRegistration<>(this.coreBlocks, new LegacyCoreMapper(this),
                block -> SableBlueprintMapperRegistry.get(block.defaultBlockState()));
    }

    static void register() {
        if (OptionalMod.version(REMOTE).isEmpty()) return;
        if (OptionalMod.version(WALKER).isEmpty()) {
            LOGGER.info("Sable Life skipped Walker Remote blueprint compatibility: Let it Walk! is absent");
            return;
        }
        var api = PhotomancyApiContract.inspectOptionalBridge(PhotomancyCompatibility::bridgeBytes,
                PhotomancyCompatibility::apiBytes, WalkerRemoteBlueprintCompat.class.getName(),
                LegacyCoreMapper.class.getName(), PlacementCompletion.class.getName());
        if (!api.compatible()) {
            LOGGER.warn("Sable Life skipped Walker Remote blueprint compatibility ({})", api.reason());
            return;
        }
        try {
            var receiverId = ResourceLocation.fromNamespaceAndPath(REMOTE, "walker_receiver");
            var receiverType = BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(receiverId).orElseThrow();
            var receiver = BuiltInRegistries.BLOCK.getOptional(receiverId).orElseThrow();
            if (SableBlueprintMapperRegistry.get(receiverType) != null
                    || SableBlueprintMapperRegistry.get(receiver.defaultBlockState()) != null) {
                LOGGER.info("Sable Life kept the existing Walker Remote blueprint mapper");
                return;
            }
            var blocks = new HashSet<Block>();
            for (String name : Set.of("walker_core", "connector_block")) {
                BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath(WALKER, name))
                        .ifPresent(blocks::add);
            }
            verifyReceiverNbt(receiverType, receiver.defaultBlockState());
            var access = WalkerAccess.open();
            for (var block : blocks) access.verifyHost(block);
            var mapper = new WalkerRemoteBlueprintCompat(access, blocks);
            // Walker owns the block-entity mapper. Our block hooks must see every ID before Walker clears it.
            mapper.registration.install(SableBlueprintMapperRegistry::register, () -> {
                SableBlueprintEventRegistry.register(new PlacementCompletion(mapper));
                SableBlueprintMapperRegistry.register(receiverType, mapper);
            });
            LOGGER.info("Registered Sable Life Walker Remote blueprint compatibility");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            LOGGER.warn("Sable Life skipped Walker Remote blueprint compatibility", failure);
        }
    }

    private static void verifyReceiverNbt(BlockEntityType<?> type, BlockState state) {
        var receiver = type.create(BlockPos.ZERO, state);
        if (receiver == null || receiver.getType() != type || receiver.getLevel() != null)
            throw new IllegalStateException("Incompatible Walker Remote receiver type");
        var registries = RegistryAccess.EMPTY;
        var unbound = receiver.saveWithoutMetadata(registries);
        if (unbound.contains(LINK))
            throw new IllegalStateException("Incompatible Walker Remote receiver linkedWalker NBT");
        for (UUID id : List.of(UUID.randomUUID(), PENDING)) {
            var bound = unbound.copy();
            bound.putUUID(LINK, id);
            receiver.loadWithComponents(bound, registries);
            var saved = receiver.saveWithoutMetadata(registries);
            if (!saved.hasUUID(LINK) || !id.equals(saved.getUUID(LINK)))
                throw new IllegalStateException("Incompatible Walker Remote receiver linkedWalker NBT");
        }
        receiver.loadWithComponents(unbound, registries);
        if (receiver.saveWithoutMetadata(registries).contains(LINK))
            throw new IllegalStateException("Incompatible Walker Remote receiver linkedWalker NBT");
    }

    @Override
    public CompoundTag save(BlueprintBlockSaveContext context, CompoundTag tag) {
        if (tag == null || !tag.contains(LINK) || !active()) return tag;
        var oldId = readId(tag, LINK);
        tag.remove(LINK);
        var target = new CompoundTag();
        tag.put(TARGET, target);
        if (oldId == null) return tag;
        try {
            var pos = access.trackedPosition(context.level(), oldId);
            if (pos == null) return tag;
            var ref = context.blockRef(pos).orElse(null);
            if (ref == null) return tag;
            var host = loadedBlockEntity(context.level(), pos);
            if (host == null || !coreBlocks.contains(host.getBlockState().getBlock())) return tag;
            var core = access.resolve(host, context.level());
            if (core != null && oldId.equals(access.id(core))) {
                target.putInt("sublevel", ref.subLevelId());
                target.putLong("pos", ref.localPos().asLong());
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            logFailure(failure);
        }
        return tag;
    }

    @Override
    public void beforeLoadBlockEntity(BlueprintBlockPlaceContext context, CompoundTag tag) {
        if (!active()) return;
        tag.remove(LEGACY_LINK);
        if (tag.contains(TARGET)) {
            tag.putUUID(LINK, PENDING);
        } else if (tag.contains(LINK)) {
            var source = readId(tag, LINK);
            if (source != null) tag.putUUID(LEGACY_LINK, source);
            tag.putUUID(LINK, PENDING);
        }
    }

    @Override
    public void afterLoadBlockEntity(BlueprintBlockPlaceContext context, BlockEntity receiver, CompoundTag tag) {
        if (!active() || !tag.contains(TARGET) && !tag.hasUUID(LEGACY_LINK)) return;
        var placement = placements.computeIfAbsent(context.session(), ignored -> new Placement());
        BlueprintBlockRef ref = tag.contains(TARGET) ? readTarget(tag)
                : placement.legacyRef(tag.getUUID(LEGACY_LINK));
        if (ref != null) placement.receivers.add(new ReceiverBinding(receiver, ref));
    }

    private void restore(ServerLevel level, Placement placement, ReceiverBinding binding) {
        try {
            var receiver = binding.receiver();
            if (receiver.isRemoved() || receiver.getLevel() != level
                    || loadedBlockEntity(level, receiver.getBlockPos()) != receiver) return;
            var host = placement.loadedCores.get(binding.target());
            if (host == null || loadedBlockEntity(level, host.getBlockPos()) != host) return;
            var core = access.resolve(host, level);
            var id = core == null ? null : access.id(core);
            if (!nativeId(id) || id.equals(placement.sourceIds.get(binding.target()))) return;
            var live = receiver.saveWithoutMetadata(level.registryAccess());
            if (!live.hasUUID(LINK) || !PENDING.equals(live.getUUID(LINK))) return;
            live.putUUID(LINK, id);
            receiver.loadWithComponents(live, level.registryAccess());
            receiver.setChanged();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            logFailure(failure);
        }
    }

    private boolean active() {
        try {
            if (registration.active()) return true;
            if (!loggedFailure) {
                loggedFailure = true;
                LOGGER.warn("Skipped Walker Remote blueprint binding because a required Walker core mapper is missing or replaced");
            }
        } catch (RuntimeException | LinkageError failure) {
            logFailure(failure);
        }
        return false;
    }

    private void logFailure(Throwable failure) {
        if (loggedFailure) return;
        loggedFailure = true;
        LOGGER.warn("Sable Life could not restore a Walker Remote blueprint binding", failure);
    }

    private static @Nullable BlueprintBlockRef readTarget(CompoundTag tag) {
        if (!tag.contains(TARGET, Tag.TAG_COMPOUND)) return null;
        var target = tag.getCompound(TARGET);
        if (!target.contains("sublevel", Tag.TAG_INT) || !target.contains("pos", Tag.TAG_LONG)) return null;
        int sublevel = target.getInt("sublevel");
        return sublevel < 0 ? null : new BlueprintBlockRef(sublevel, BlockPos.of(target.getLong("pos")));
    }

    private static @Nullable BlockEntity loadedBlockEntity(ServerLevel level, BlockPos pos) {
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? null : chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
    }

    private static @Nullable UUID readId(CompoundTag tag, String key) {
        var id = tag.hasUUID(key) ? tag.getUUID(key) : null;
        return nativeId(id) ? id : null;
    }

    private static boolean nativeId(@Nullable UUID id) {
        return id != null && id.version() == 4 && id.variant() == 2;
    }

    private static final class LegacyCoreMapper implements SableBlueprintBlockMapper {
        private final WalkerRemoteBlueprintCompat mapper;

        LegacyCoreMapper(WalkerRemoteBlueprintCompat mapper) {
            this.mapper = mapper;
        }

        @Override
        public void beforeLoadBlockEntity(BlueprintBlockPlaceContext context, CompoundTag tag) {
            if (!mapper.active()) return;
            var source = readId(tag, CORE_ID);
            if (source == null) return;
            var placement = mapper.placements.computeIfAbsent(context.session(), ignored -> new Placement());
            placement.record(source, new BlueprintBlockRef(context.blueprintSubLevelId(), context.localPos()));
        }

        @Override
        public void afterLoadBlockEntity(BlueprintBlockPlaceContext context, BlockEntity host, CompoundTag loadedTag) {
            var placement = mapper.placements.get(context.session());
            if (placement == null) return;
            var ref = new BlueprintBlockRef(context.blueprintSubLevelId(), context.localPos());
            if (placement.sourceIds.containsKey(ref) && !placement.ambiguousRefs.contains(ref))
                placement.loadedCores.put(ref, host);
        }
    }

    private static final class PlacementCompletion implements SableBlueprintEvent {
        private final WalkerRemoteBlueprintCompat mapper;

        PlacementCompletion(WalkerRemoteBlueprintCompat mapper) {
            this.mapper = mapper;
        }

        @Override
        public ResourceLocation id() {
            return ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "walker_remote_binding");
        }

        @Override
        public void onPlaceAfterBlockEntities(BlueprintPlaceSession session, CompoundTag data) {
            var placement = mapper.placements.remove(session);
            if (placement == null) return;
            for (var binding : placement.receivers) mapper.restore(session.level(), placement, binding);
        }
    }

    private record ReceiverBinding(BlockEntity receiver, BlueprintBlockRef target) {}

    private static final class Placement {
        private final Map<UUID, BlueprintBlockRef> legacy = new HashMap<>();
        private final Map<BlueprintBlockRef, UUID> sourceIds = new HashMap<>();
        private final Set<UUID> ambiguousIds = new HashSet<>();
        private final Set<BlueprintBlockRef> ambiguousRefs = new HashSet<>();
        private final Map<BlueprintBlockRef, BlockEntity> loadedCores = new HashMap<>();
        private final List<ReceiverBinding> receivers = new ArrayList<>();

        void record(UUID id, BlueprintBlockRef ref) {
            var previousRef = legacy.putIfAbsent(id, ref);
            if (previousRef != null && !previousRef.equals(ref)) ambiguousIds.add(id);
            var previousId = sourceIds.putIfAbsent(ref, id);
            if (previousId != null && !previousId.equals(id)) ambiguousRefs.add(ref);
        }

        @Nullable BlueprintBlockRef legacyRef(UUID id) {
            return ambiguousIds.contains(id) ? null : legacy.get(id);
        }
    }

    private record WalkerAccess(Class<?> core, @Nullable Method of, Method id, Method find,
                                Method locatedLevel, Method locatedPos) {
        static WalkerAccess open() throws ReflectiveOperationException {
            var loader = WalkerRemoteBlueprintCompat.class.getClassLoader();
            var core = Class.forName("dev.letitwalk.content.WalkerCoreBlockEntity", false, loader);
            var tracker = Class.forName("dev.letitwalk.walker.WalkerTracker", false, loader);
            var location = Class.forName("dev.letitwalk.walker.WalkerTracker$Located", false, loader);
            if (!BlockEntity.class.isAssignableFrom(core)) throw new NoSuchMethodException("Walker core block entity");
            Method resolver = null;
            try {
                resolver = core.getMethod("of", BlockEntity.class);
            } catch (NoSuchMethodException absent) {
                // Earlier Walker releases store the core directly as the block entity.
            }
            if (resolver != null && (resolver.getReturnType() != core || !Modifier.isStatic(resolver.getModifiers())))
                throw new NoSuchMethodException(core.getName() + ".of");
            return new WalkerAccess(core, resolver, method(core, "walkerId", UUID.class, false),
                    method(tracker, "find", location, true, UUID.class),
                    method(location, "level", ResourceKey.class, false),
                    method(location, "pos", BlockPos.class, false));
        }

        private static Method method(Class<?> owner, String name, Class<?> result, boolean isStatic, Class<?>... args)
                throws NoSuchMethodException {
            var method = owner.getMethod(name, args);
            if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers()) != isStatic)
                throw new NoSuchMethodException(owner.getName() + "." + name);
            return method;
        }

        @Nullable BlockPos trackedPosition(ServerLevel level, UUID id) throws ReflectiveOperationException {
            var location = find.invoke(null, id);
            return location != null && level.dimension().equals(locatedLevel.invoke(location))
                    ? (BlockPos) locatedPos.invoke(location) : null;
        }

        @Nullable BlockEntity resolve(BlockEntity host, ServerLevel level) throws ReflectiveOperationException {
            if (host.isRemoved() || host.getLevel() != level) return null;
            var delegate = unwrap(host);
            return delegate != null && !delegate.isRemoved() && delegate.getLevel() == level
                    && delegate.getBlockPos().equals(host.getBlockPos()) ? delegate : null;
        }

        private @Nullable BlockEntity unwrap(BlockEntity host) throws ReflectiveOperationException {
            if (core.isInstance(host)) return host;
            return of == null ? null : (BlockEntity) of.invoke(null, host);
        }

        void verifyHost(Block block) throws ReflectiveOperationException {
            var host = block instanceof EntityBlock factory
                    ? factory.newBlockEntity(BlockPos.ZERO, block.defaultBlockState()) : null;
            var delegate = host == null ? null : unwrap(host);
            if (delegate == null || delegate.getLevel() != null || !delegate.getBlockPos().equals(BlockPos.ZERO))
                throw new IllegalStateException("Incompatible Walker core host: " + BuiltInRegistries.BLOCK.getKey(block));
        }

        UUID id(BlockEntity walker) throws ReflectiveOperationException {
            return (UUID) id.invoke(walker);
        }
    }
}
