package dev.sablelife.item;

import dev.ryanhcode.sable.Sable;
import dev.sablelife.SableLife;
import dev.sablelife.combat.EntityHitbox;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartState;
import dev.sablelife.heart.CoreOverride;
import dev.sablelife.heart.CoreRelations;
import dev.sablelife.module.AuthoringRateLimit;
import dev.sablelife.module.CommandTarget;
import dev.sablelife.module.MarkingSessions;
import dev.sablelife.ownership.BodyOwnership;
import dev.sablelife.ownership.LoadedCoreIndex;
import net.minecraft.ChatFormatting;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class CommandWandItem extends Item {
    public static final int MIN_SECONDS = 1;
    public static final int MAX_SECONDS = 120;
    private static final int DEFAULT_SECONDS = 10;
    private static final int PICK_RANGE = 128;
    private static final int ORDER_COOLDOWN_TICKS = 4;
    private static final Map<ServerPlayer, Integer> LAST_ORDER_TICK = new WeakHashMap<>();
    private static final String BINDING = "SableLifeCommandCore";
    private static final String DURATION = "SableLifeCommandDuration";
    static final String MODULES = "SableLifeCommandModules";
    // Opcodes 4–11 keep the original settings encoding. 12–19 include weapon targeting.
    private static final int SETTINGS_OPERATION_BASE = 4;

    public CommandWandItem(Properties properties) {
        super(properties);
    }

    @Override
    public ItemStack getDefaultInstance() {
        var stack = super.getDefaultInstance();
        CustomData.update(DataComponents.CUSTOM_DATA, stack,
                tag -> tag.putInt(MODULES, CommandTarget.SUPPORTED_MODULES));
        return stack;
    }

    public record Selection(BlockHitResult block, LivingEntity entity) {}

    public static BlockHitResult pickBlock(Player player, double range) {
        var eye = SableBodyProbe.toWorld(player.level(), player.getEyePosition());
        return pickBlock(player, eye, eye.add(player.getLookAngle().scale(range)));
    }

    /** Long-range block targeting stops at the first unloaded terrain column. */
    public static BlockHitResult pickLoadedBlock(Player player, double range) {
        var eye = SableBodyProbe.toWorld(player.level(), player.getEyePosition());
        return pickLoadedBlock(player, eye, player.getLookAngle(), range);
    }

    static BlockHitResult pickLoadedBlock(Player player, Vec3 eye, Vec3 direction, double range) {
        return pickBlock(player, eye, eye.add(direction.scale(loadedRayLength(player, eye, direction, range))));
    }

    private static BlockHitResult pickBlock(Player player, Vec3 eye, Vec3 end) {
        return player.level().clip(new ClipContext(eye, end,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
    }

    private static double loadedRayLength(Player player, Vec3 eye, Vec3 direction, double range) {
        // Walk chunk columns so a long aim ray never asks the server to load terrain.
        double chunkSize = SectionPos.SECTION_SIZE;
        var start = new Vec3(eye.x / chunkSize, .5, eye.z / chunkSize);
        var step = new Vec3(direction.x / chunkSize, 0, direction.z / chunkSize);
        var end = start.add(step.scale(range));
        var chunks = player.level().getChunkSource();
        if (chunks.getChunkNow(SectionPos.blockToSectionCoord(eye.x), SectionPos.blockToSectionCoord(eye.z)) == null) return 0;
        return BlockGetter.traverseBlocks(start.add(step.scale(.001)), end, chunks, (cache, column) -> {
            if (cache.getChunkNow(column.getX(), column.getZ()) != null) return null;
            double enterX = chunkEntry(start.x, step.x, column.getX());
            double enterZ = chunkEntry(start.z, step.z, column.getZ());
            return Math.max(0, Math.max(enterX, enterZ) - .001);
        }, cache -> range);
    }

    private static double chunkEntry(double start, double step, int column) {
        if (step == 0) return 0;
        double edge = step > 0 ? column : column + 1.0;
        return (edge - start) / step;
    }

    public static Selection pick(Player player) {
        var level = player.level();
        var eye = SableBodyProbe.toWorld(level, player.getEyePosition());
        var direction = player.getLookAngle();
        var end = eye.add(direction.scale(loadedRayLength(player, eye, direction, PICK_RANGE)));
        var block = pickBlock(player, eye, end);
        if (block.getType() == HitResult.Type.BLOCK) end = SableBodyProbe.toWorld(level, block.getLocation());
        var entity = ProjectileUtil.getEntityHitResult(player, eye, end, new AABB(eye, end).inflate(1),
                candidate -> candidate instanceof LivingEntity living && living.isAlive() && living.isPickable()
                        && !living.isSpectator() && !(living instanceof EntityHitbox),
                eye.distanceToSqr(end));
        return new Selection(block, entity == null ? null : (LivingEntity) entity.getEntity());
    }

    public static int duration(ItemStack stack) {
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        return data.contains(DURATION) ? Math.clamp(data.copyTag().getInt(DURATION), MIN_SECONDS, MAX_SECONDS) : DEFAULT_SECONDS;
    }

    public static int enabledModulesMask(ItemStack stack) {
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!data.contains(MODULES, Tag.TAG_INT)) return data.contains(BINDING) || data.contains(DURATION)
                ? CommandTarget.ALL_MODULES | CommandTarget.WEAPON_TARGETING : CommandTarget.SUPPORTED_MODULES;
        int modules = data.getInt(MODULES);
        return validModulesMask(modules) ? modules : CommandTarget.ALL_MODULES;
    }

    private static boolean validModulesMask(int modules) {
        return (modules & ~CommandTarget.SUPPORTED_MODULES) == 0;
    }

    public enum Operation { ENTITY, DESTINATION, BIND, DURATION }

    public record Input(int operation, int seconds) implements CustomPacketPayload {
        public static final Type<Input> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "command_wand"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Input> CODEC = StreamCodec.of(
                (buffer, input) -> buffer.writeByte(input.operation()).writeByte(input.seconds()),
                buffer -> new Input(buffer.readUnsignedByte(), buffer.readUnsignedByte()));

        public Input(Operation operation, int seconds) {
            this(operation.ordinal(), seconds);
        }

        public static Input settings(int seconds, int enabledModulesMask) {
            if (!validModulesMask(enabledModulesMask)) throw new IllegalArgumentException("Invalid Command Wand module mask");
            return new Input(SETTINGS_OPERATION_BASE + enabledModulesMask, seconds);
        }

        @Override public Type<Input> type() {
            return TYPE;
        }
    }

    public static boolean handle(ServerPlayer player, Input input) {
        var stack = player.getMainHandItem();
        int settingsMask = input.operation() - SETTINGS_OPERATION_BASE;
        boolean settings = input.operation() >= SETTINGS_OPERATION_BASE && validModulesMask(settingsMask);
        if (!(stack.getItem() instanceof CommandWandItem) || !player.isAlive() || player.isSpectator()
                || player.containerMenu != player.inventoryMenu || MarkingSessions.isMarking(player)
                || input.operation() < 0 || !settings && input.operation() >= Operation.values().length) return false;
        boolean order = input.operation() == Operation.ENTITY.ordinal() || input.operation() == Operation.DESTINATION.ordinal();
        int tick = player.serverLevel().getServer().getTickCount();
        Integer lastOrder = order ? LAST_ORDER_TICK.get(player) : null;
        if (lastOrder != null && tick - lastOrder < ORDER_COOLDOWN_TICKS || !AuthoringRateLimit.allow(player, 4)) return false;
        if (settings || input.operation() == Operation.DURATION.ordinal()) {
            if (input.seconds() < MIN_SECONDS || input.seconds() > MAX_SECONDS) return false;
            int savedMask = settings ? settingsMask : enabledModulesMask(stack);
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
                tag.putInt(DURATION, input.seconds());
                tag.putInt(MODULES, savedMask);
            });
            return true;
        }
        var operation = Operation.values()[input.operation()];
        if (operation == Operation.BIND) return bind(player, stack);

        var level = player.serverLevel();
        var roster = WandFleet.read(stack);
        if (roster.isEmpty()) return feedback(player, "unbound");
        var selected = roster.stream().filter(row -> !row.getBoolean("Off")).toList();
        if (selected.isEmpty()) return feedback(player, "empty");
        int modules = enabledModulesMask(stack);
        int seconds = duration(stack);
        var selection = pick(player);
        var destination = selection.block().getBlockPos();
        var target = operation == Operation.ENTITY && selection.entity() == null ? pickLife(level,selection.block()) : null;
        boolean missed = operation == Operation.DESTINATION && (selection.entity() != null || selection.block().getType() != HitResult.Type.BLOCK
                || Sable.HELPER.getContaining(level,destination) != null || !level.hasChunkAt(destination)
                || !level.isInWorldBounds(destination.above()) || !level.getWorldBorder().isWithinBounds(destination));
        int sent = 0;
        String failure = "unavailable";
        var recipients = new java.util.HashSet<java.util.UUID>();
        for (var row : selected) {
            var access = WandFleet.resolve(player,row);
            var core = access.core();
            if (core == null) { failure = access.status()==WandFleet.DENIED ? "denied" : "unavailable"; continue; }
            if (access.status()==WandFleet.INACTIVE) { failure="inactive"; continue; }
            boolean override = access.status()==WandFleet.OVERRIDE;
            int mask = modules;
            long duration = seconds * 20L;
            if (override) {
                if (operation != Operation.ENTITY) { failure="override_entity_only"; continue; }
                mask = CommandTarget.WEAPON_TARGETING | (mask & (CommandTarget.TARGET_ALIGNMENT | CommandTarget.AUTO_FACING));
                duration = Math.min(duration, CoreOverride.active(core).expiresAt()-level.getServer().overworld().getGameTime());
            }
            if (mask == 0) { failure="no_modules"; continue; }
            if (operation==Operation.DESTINATION && (mask & CommandTarget.ALL_MODULES)==0) { failure="no_destination_modules"; continue; }
            LAST_ORDER_TICK.put(player,tick);
            if (missed) return feedback(player,"no_destination",PICK_RANGE);
            if (!recipients.add(core.creatureId())) continue;
            long expires = level.getGameTime()+duration;
            var orders = core.modules().commandTarget();
            if (operation==Operation.DESTINATION) {
                orders.destination(destination.above(),expires,mask);
            } else if (selection.entity()!=null) {
                if (override && !CoreRelations.targetAllowed(level,core.creatureId(),selection.entity())) {
                    failure="override_target_denied"; continue;
                }
                orders.entity(selection.entity(),expires,mask);
            } else {
                if (target == null || target == core) { failure="no_entity"; continue; }
                if (override && CoreRelations.allies(core,target)) { failure="override_target_denied"; continue; }
                orders.life(target.creatureId(),expires,mask);
            }
            if (override) orders.limitToOverride(core,player.getUUID());
            sent++;
            if (selected.size()==1) {
                var name = operation==Operation.DESTINATION ? Component.literal(destination.above().toShortString())
                        : selection.entity()!=null ? selection.entity().getDisplayName() : target.displayName();
                message(player,ChatFormatting.GREEN,operation==Operation.DESTINATION ? "destination" : "entity",
                        name.copy().withStyle(ChatFormatting.AQUA),durationText((int)((duration+19)/20)));
            }
        }
        if (sent==0) return feedback(player,failure,PICK_RANGE);
        if (selected.size()>1) message(player,ChatFormatting.GREEN,"sent",sent,selected.size());
        return true;
    }

    private static HeartBlockEntity pickLife(ServerLevel level, BlockHitResult hit) {
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        var pos = hit.getBlockPos();
        var body = Sable.HELPER.getContaining(level, pos);
        if (body == null || body.isRemoved()) return null;
        var ownership = BodyOwnership.get(level);
        var lifeId = ownership.owner(pos);
        if (lifeId == null || ownership.part(pos) != null) return null;
        var target = ownership.loadedHeart(level, lifeId);
        if (target == null || target.health().state() != HeartState.ALIVE || !target.operational()
                || !SableBodyProbe.connected(level, target.getBlockPos(), body.getUniqueId())) return null;
        return target;
    }

    private static boolean bind(ServerPlayer player, ItemStack stack) {
        var hit = pickBlock(player, player.blockInteractionRange() + 1);
        var pos = hit.getBlockPos();
        if (hit.getType() != HitResult.Type.BLOCK || !player.canInteractWithBlock(pos, 1)
                || !(player.level().getBlockEntity(pos) instanceof HeartBlockEntity core)) return feedback(player, "denied");
        var lease = CoreOverride.active(core);
        boolean operatingOverride = lease != null && lease.player().equals(player.getUUID());
        if (!operatingOverride && !CoreRemoteItem.canAccess(player, core)) return feedback(player, "denied");

        var binding = new CompoundTag();
        binding.putUUID("Core", operatingOverride ? core.creatureId() : core.bindRemote());
        if (operatingOverride) binding.putBoolean("Override", true);
        binding.putString("Dimension", player.level().dimension().location().toString());
        var rows = WandFleet.read(stack);
        var existing = rows.stream().filter(row -> WandFleet.same(row,binding)).findFirst().orElse(null);
        if (existing == null && rows.size() >= WandFleet.LIMIT) return feedback(player,"full",WandFleet.LIMIT);
        binding.putString("Name",net.minecraft.util.StringUtil.truncateStringIfNecessary(core.displayName().getString(),128,false));
        if (existing == null) rows.add(binding);
        else existing.putBoolean("Off",false);
        WandFleet.store(stack,rows);
        message(player, ChatFormatting.AQUA, operatingOverride ? "override_bound" : "bound", core.displayName());
        return true;
    }

    private static boolean feedback(Player player, String key, Object... arguments) {
        message(player, key.equals("denied") ? ChatFormatting.RED : ChatFormatting.YELLOW, key, arguments);
        return false;
    }

    private static Component durationText(int seconds) {
        return Component.literal(Integer.toString(seconds)).withStyle(ChatFormatting.GOLD);
    }

    private static void message(Player player, ChatFormatting color, String key, Object... arguments) {
        player.displayClientMessage(Component.translatable("message.sablelife.command_wand_" + key, arguments)
                .withStyle(color), true);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        var rows = WandFleet.read(stack);
        boolean bound = !rows.isEmpty();
        long selected = rows.stream().filter(row -> !row.getBoolean("Off")).count();
        tooltip.add(Component.translatable("tooltip.sablelife.command_wand_" + (bound ? "bound" : "unbound"),
                        duration(stack), rows.size(), WandFleet.LIMIT, selected)
                .withStyle(bound ? ChatFormatting.AQUA : ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.sablelife.command_wand_fleet", WandFleet.GROUPS).withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.sablelife.command_wand_use").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.sablelife.command_wand_settings").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.sablelife.command_wand_weapon_scope").withStyle(ChatFormatting.YELLOW));
        tooltip.add(Component.translatable("tooltip.sablelife.command_wand_weapon_target").withStyle(ChatFormatting.GRAY));
    }
}
