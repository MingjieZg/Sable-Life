package dev.sablelife.item;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablelife.SableLife;
import dev.sablelife.attack.CreatureAttackSource;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.CoreOverride;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.AuthoringRateLimit;
import dev.sablelife.module.MarkingSessions;
import dev.sablelife.ownership.BodyOwnership;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.joml.Vector3f;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** The held tool can request an override. The server owns the target and the entire charge. */
@EventBusSubscriber(modid = SableLife.MOD_ID)
public final class OverrideToolItem extends Item {
    private static final int HUD_INTERVAL = 5;
    private static final int TICKS_PER_SECOND = 20;
    private static final int MAX_NAME_LENGTH = 64;
    private static final double MAX_RANGE = 16;
    private static final double MOVEMENT_TOLERANCE_SQUARED = .75 * .75;
    private static final DustParticleOptions AMBER = new DustParticleOptions(new Vector3f(1, .67F, .19F), .8F);
    private static final Map<ServerPlayer, Charge> CHARGES = new WeakHashMap<>();
    private static final Map<ServerPlayer, Hud> LAST_HUD = new WeakHashMap<>();

    private record Aim(HeartBlockEntity core, UUID body, BlockPos block, Vec3 point) {}
    private record Charge(Aim aim, Vec3 origin, long startedAt, int durationTicks, String name) {}

    public enum Phase { HIDDEN, UNAVAILABLE, AVAILABLE, ACTIVE, COOLDOWN, CHARGING }

    public record Input(boolean start) implements CustomPacketPayload {
        public static final Type<Input> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "override_use"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Input> CODEC = StreamCodec.of(
                (buffer, value) -> buffer.writeBoolean(value.start()), buffer -> new Input(buffer.readBoolean()));

        @Override public Type<Input> type() { return TYPE; }
    }

    public record Hud(Phase phase, UUID body, int seconds, int chargeTicks, int elapsedTicks, String name)
            implements CustomPacketPayload {
        private static final Hud HIDDEN = new Hud(Phase.HIDDEN, null, 0, 0, 0, "");
        public static final Type<Hud> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "override_hud"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Hud> CODEC = StreamCodec.of((buffer, value) -> {
            buffer.writeEnum(value.phase());
            if (value.phase() != Phase.HIDDEN) buffer.writeUUID(value.body());
            buffer.writeVarInt(value.seconds()).writeVarInt(value.chargeTicks()).writeVarInt(value.elapsedTicks());
            buffer.writeUtf(value.name(), MAX_NAME_LENGTH);
        }, buffer -> {
            var phase = buffer.readEnum(Phase.class);
            var body = phase == Phase.HIDDEN ? null : buffer.readUUID();
            return new Hud(phase, body, buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                    buffer.readUtf(MAX_NAME_LENGTH));
        });

        @Override public Type<Hud> type() { return TYPE; }
    }

    public OverrideToolItem(Properties properties) { super(properties); }

    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.BOW; }

    @Override public int getUseDuration(ItemStack stack, LivingEntity entity) { return 72000; }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.pass(stack);
        }
        return begin(serverPlayer) ? InteractionResultHolder.consume(stack) : InteractionResultHolder.pass(stack);
    }

    /** A use request carries no core identity, location, duration, or progress. */
    public static void handle(ServerPlayer player, Input input) {
        if (input.start() && player.getMainHandItem().getItem() instanceof OverrideToolItem tool) {
            tool.use(player.level(), player, InteractionHand.MAIN_HAND);
        } else if (!input.start()) {
            cancel(player);
        }
    }

    private static boolean begin(ServerPlayer player) {
        if (!canHoldTool(player) || player.isUsingItem() || CHARGES.containsKey(player)
                || !AuthoringRateLimit.allow(player, 4)) return false;
        var aim = aim(player);
        if (aim == null) return false;
        var status = CoreOverride.status(aim.core(), player);
        if (status.state() != CoreOverride.State.AVAILABLE) {
            updateHud(player, preview(aim, status));
            return false;
        }

        var settings = aim.core().overrideSettings();
        String name = aim.core().displayName().getString();
        if (name.length() > MAX_NAME_LENGTH) {
            int end = Character.isHighSurrogate(name.charAt(MAX_NAME_LENGTH - 1)) ? MAX_NAME_LENGTH - 1 : MAX_NAME_LENGTH;
            name = name.substring(0, end);
        }
        var charge = new Charge(aim, worldPosition(player), player.serverLevel().getGameTime(),
                settings.chargeSeconds() * TICKS_PER_SECOND, name);
        CHARGES.put(player, charge);
        player.startUsingItem(InteractionHand.MAIN_HAND);
        updateHud(player, progress(charge, 0));
        return true;
    }

    @Override
    public void onUseTick(Level level, LivingEntity holder, ItemStack stack, int remainingTicks) {
        if (!(holder instanceof ServerPlayer player)) return;
        var charge = CHARGES.get(player);
        if (charge == null) return;

        var server = player.serverLevel();
        int ticks = (int) Math.clamp(server.getGameTime() - charge.startedAt(), 0, charge.durationTicks());
        var aim = charge.aim();
        var body = Sable.HELPER.getContaining(server, aim.block());
        var point = retainedPoint(player, charge, body);
        if (point == null) {
            cancel(player);
            return;
        }

        boolean finished = ticks >= charge.durationTicks();
        if (finished || ticks % HUD_INTERVAL == 0) {
            var status = CoreOverride.status(aim.core(), player);
            if (status.state() != CoreOverride.State.AVAILABLE || !SableBodyProbe.connected(server,
                    aim.core().getBlockPos(), aim.body())) {
                cancel(player);
                return;
            }
        }

        if (finished) {
            CHARGES.remove(player);
            if (CoreOverride.tryActivate(aim.core(), player)) {
                server.playSound(null, point.x, point.y, point.z, SoundEvents.AMETHYST_BLOCK_CHIME,
                        SoundSource.PLAYERS, 1, 1.35F);
                server.sendParticles(AMBER, point.x, point.y, point.z, 12, .14, .14, .14, 0);
            }
            player.stopUsingItem();
            updateHud(player, preview(aim, CoreOverride.status(aim.core(), player)));
            return;
        }

        if (ticks > 0 && ticks % TICKS_PER_SECOND == 0) {
            float completion = (float) ticks / charge.durationTicks();
            server.playSound(null, point.x, point.y, point.z, SoundEvents.NOTE_BLOCK_BIT.value(),
                    SoundSource.PLAYERS, .65F, .72F + completion * .85F);
            server.sendParticles(AMBER, point.x, point.y, point.z, 2, .06, .06, .06, 0);
        }
        if (ticks % HUD_INTERVAL == 0) updateHud(player, progress(charge, ticks));
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity holder, int remainingTicks) {
        if (holder instanceof ServerPlayer player && CHARGES.remove(player) != null) updateHud(player, Hud.HIDDEN);
    }

    @SubscribeEvent
    public static void damage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !Float.isFinite(event.getNewDamage())
                || event.getNewDamage() <= 0) return;
        var source = event.getSource();
        if (source.getEntity() != null || source.getDirectEntity() != null || source instanceof CreatureAttackSource) cancel(player);
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (CHARGES.containsKey(player)) {
            if (!canHoldTool(player) || !player.isUsingItem() || player.getUsedItemHand() != InteractionHand.MAIN_HAND) cancel(player);
            return;
        }
        if (!canHoldTool(player)) {
            if (LAST_HUD.containsKey(player)) updateHud(player, Hud.HIDDEN);
            return;
        }
        if (player.tickCount % HUD_INTERVAL != 0 || !canSendHud(player)) return;
        var aim = aim(player);
        updateHud(player, aim == null ? Hud.HIDDEN : preview(aim, CoreOverride.status(aim.core(), player)));
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        CHARGES.remove(player);
        LAST_HUD.remove(player);
    }

    private static void cancel(ServerPlayer player) {
        if (CHARGES.remove(player) == null) return;
        if (player.getUseItem().getItem() instanceof OverrideToolItem) player.stopUsingItem();
        updateHud(player, Hud.HIDDEN);
    }

    private static boolean canHoldTool(ServerPlayer player) {
        return player.getMainHandItem().getItem() instanceof OverrideToolItem && player.isAlive() && !player.isSpectator()
                && player.containerMenu == player.inventoryMenu && !MarkingSessions.isMarking(player);
    }

    private static boolean canSendHud(ServerPlayer player) {
        return !(player instanceof FakePlayer) && player.connection != null
                && NetworkRegistry.hasChannel(player.connection, Hud.TYPE.id());
    }

    private static void updateHud(ServerPlayer player, Hud hud) {
        if (!canSendHud(player)) return;
        if (hud.phase() == Phase.HIDDEN) {
            if (LAST_HUD.remove(player) == null) return;
        } else if (hud.equals(LAST_HUD.put(player, hud))) {
            return;
        }
        PacketDistributor.sendToPlayer(player, hud);
    }

    private static Hud progress(Charge charge, int ticks) {
        return new Hud(Phase.CHARGING, charge.aim().body(), 0, charge.durationTicks(), ticks, charge.name());
    }

    private static Hud preview(Aim aim, CoreOverride.Status status) {
        var phase = switch (status.state()) {
            case AVAILABLE -> Phase.AVAILABLE;
            case ACTIVE -> Phase.ACTIVE;
            case COOLDOWN -> Phase.COOLDOWN;
            case UNAVAILABLE -> Phase.UNAVAILABLE;
        };
        var settings = aim.core().overrideSettings();
        int seconds = phase == Phase.AVAILABLE ? settings.durationSeconds() : status.remainingSeconds();
        return new Hud(phase, aim.body(), seconds, settings.chargeSeconds() * TICKS_PER_SECOND, 0, "");
    }

    private static double range(ServerPlayer player) { return Math.min(MAX_RANGE, player.blockInteractionRange()); }

    private static Vec3 worldPosition(ServerPlayer player) {
        return SableBodyProbe.toWorld(player.level(), player.position());
    }

    private static Aim aim(ServerPlayer player) {
        var hit = CommandWandItem.pickBlock(player, range(player));
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        var level = player.serverLevel();
        var block = hit.getBlockPos();
        var body = Sable.HELPER.getContaining(level, block);
        if (body == null || body.isRemoved()) return null;
        var ownership = BodyOwnership.get(level);
        var owner = ownership.owner(block);
        if (owner == null || ownership.part(block) != null) return null;
        var core = ownership.loadedHeart(level, owner);
        if (core == null || !core.supportsOverride() || !SableBodyProbe.connected(level, core.getBlockPos(), body.getUniqueId())) return null;
        var worldHit = body.logicalPose().transformPosition(hit.getLocation());
        if (!withinReach(player, worldHit)) return null;
        return new Aim(core, body.getUniqueId(), block.immutable(), hit.getLocation());
    }

    private static Vec3 retainedPoint(ServerPlayer player, Charge charge, SubLevel body) {
        var aim = charge.aim();
        var level = player.serverLevel();
        if (!canHoldTool(player) || aim.core().getLevel() != level || aim.core().isRemoved()
                || !aim.core().overrideSettings().enabled() || !aim.core().operational()
                || worldPosition(player).distanceToSqr(charge.origin()) > MOVEMENT_TOLERANCE_SQUARED
                || body == null || body.isRemoved() || !aim.body().equals(body.getUniqueId())
                || !level.hasChunkAt(aim.block()) || level.getBlockState(aim.block()).isAir()) return null;
        var ownership = BodyOwnership.get(level);
        if (!aim.core().creatureId().equals(ownership.owner(aim.block())) || ownership.part(aim.block()) != null) return null;
        var point = body.logicalPose().transformPosition(aim.point());
        return withinReach(player, point) ? point : null;
    }

    private static boolean withinReach(ServerPlayer player, Vec3 point) {
        double range = range(player);
        return SableBodyProbe.toWorld(player.level(), player.getEyePosition()).distanceToSqr(point) <= range * range + 1E-5;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.sablelife.override_tool_use"));
    }
}
