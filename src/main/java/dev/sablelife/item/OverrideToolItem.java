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
import net.minecraft.world.phys.BlockHitResult;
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

/**
 * Extensible item base for weapons that use Sable Life's held Override interaction.
 * Register the item and its assets as usual. The server owns the target and the entire charge.
 */
@EventBusSubscriber(modid = SableLife.MOD_ID)
public class OverrideToolItem extends Item {
    public static final double PREVIEW_RANGE = 64;
    private static final int HUD_INTERVAL = 5;
    private static final int TICKS_PER_SECOND = 20;
    private static final int MAX_NAME_LENGTH = 64;
    private static final double MAX_CHARGE_RANGE = 16;
    private static final double MOVEMENT_TOLERANCE_SQUARED = .75 * .75;
    private static final DustParticleOptions AMBER = new DustParticleOptions(new Vector3f(1, .67F, .19F), .8F);
    private static final Map<ServerPlayer, Charge> CHARGES = new WeakHashMap<>();
    private static final Map<ServerPlayer, Hud> LAST_HUD = new WeakHashMap<>();

    private record Aim(HeartBlockEntity core, UUID body, BlockPos block, Vec3 point) {}
    private record Charge(Aim aim, Item weapon, int slot, Vec3 origin, long startedAt, int durationTicks, String name) {}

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

    @Override public final int getUseDuration(ItemStack stack, LivingEntity entity) { return 72000; }

    /** Return false to draw your own HUD using the client Override API. Called on the client. */
    public boolean showsDefaultOverrideHud(ItemStack stack) { return true; }

    @Override
    public final InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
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
        if (!player.server.isSameThread() || !canHoldTool(player) || player.isUsingItem() || CHARGES.containsKey(player)
                || !AuthoringRateLimit.allow(player, 4)) return false;
        double range = chargeRange(player);
        var aim = aim(player, CommandWandItem.pickBlock(player, range), range);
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
        var charge = new Charge(aim, player.getMainHandItem().getItem(), player.getInventory().selected,
                worldPosition(player), player.serverLevel().getGameTime(), settings.chargeSeconds() * TICKS_PER_SECOND, name);
        CHARGES.put(player, charge);
        player.startUsingItem(InteractionHand.MAIN_HAND);
        updateHud(player, progress(charge, 0));
        return true;
    }

    @Override
    public final void onUseTick(Level level, LivingEntity holder, ItemStack stack, int remainingTicks) {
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
        boolean checkConnection = finished || ticks % HUD_INTERVAL == 0;
        if (checkConnection || !aim.core().overrideSettings().protectedModules().isEmpty()) {
            var status = CoreOverride.status(aim.core(), player);
            if (checkConnection && !SableBodyProbe.connected(server, aim.core().getBlockPos(), aim.body())) {
                cancel(player);
                return;
            }
            if (status.state() != CoreOverride.State.AVAILABLE) {
                cancel(player, preview(aim, status));
                return;
            }
        }

        if (finished) {
            CHARGES.remove(player);
            if (CoreOverride.tryActivate(aim.core(), player, point)) {
                playChargeBeat(server, point, ticks / TICKS_PER_SECOND);
                server.playSound(null, point.x, point.y, point.z, SoundEvents.BEACON_DEACTIVATE,
                        SoundSource.PLAYERS, 1, 1);
                server.sendParticles(AMBER, point.x, point.y, point.z, 12, .14, .14, .14, 0);
            }
            player.stopUsingItem();
            updateHud(player, preview(aim, CoreOverride.status(aim.core(), player)));
            return;
        }

        if (ticks > 0 && ticks % TICKS_PER_SECOND == 0) {
            playChargeBeat(server, point, ticks / TICKS_PER_SECOND);
            server.sendParticles(AMBER, point.x, point.y, point.z, 2, .06, .06, .06, 0);
        }
        if (ticks % HUD_INTERVAL == 0) updateHud(player, progress(charge, ticks));
    }

    private static void playChargeBeat(ServerLevel level, Vec3 point, int elapsedSeconds) {
        float pitch = Math.min(5 + elapsedSeconds, 20) / 10F;
        level.playSound(null, point.x, point.y, point.z, SoundEvents.EXPERIENCE_ORB_PICKUP,
                SoundSource.PLAYERS, .65F, pitch);
        level.playSound(null, point.x, point.y, point.z, SoundEvents.IRON_DOOR_OPEN,
                SoundSource.PLAYERS, .35F, pitch);
        level.playSound(null, point.x, point.y, point.z, SoundEvents.BEACON_POWER_SELECT,
                SoundSource.PLAYERS, .25F, 1);
    }

    @Override
    public final void releaseUsing(ItemStack stack, Level level, LivingEntity holder, int remainingTicks) {
        if (!(holder instanceof ServerPlayer player)) return;
        var charge = CHARGES.get(player);
        if (charge != null && stack.is(charge.weapon())) {
            CHARGES.remove(player);
            updateHud(player, Hud.HIDDEN);
        }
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
        var charge = CHARGES.get(player);
        if (charge != null) {
            if (!canContinue(player, charge)) cancel(player);
            return;
        }
        if (!canHoldTool(player)) {
            if (LAST_HUD.containsKey(player)) updateHud(player, Hud.HIDDEN);
            return;
        }
        if (player.tickCount % HUD_INTERVAL != 0 || !canSendHud(player)) return;
        var aim = OverridePreviewAim.pick(player, hit -> aim(player, hit, PREVIEW_RANGE));
        updateHud(player, aim == null ? Hud.HIDDEN : preview(aim, CoreOverride.status(aim.core(), player)));
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        CHARGES.remove(player);
        LAST_HUD.remove(player);
    }

    private static void cancel(ServerPlayer player) {
        cancel(player, Hud.HIDDEN);
    }

    private static void cancel(ServerPlayer player, Hud replacement) {
        var charge = CHARGES.remove(player);
        if (charge == null) return;
        if (player.getUseItem().is(charge.weapon())) player.stopUsingItem();
        updateHud(player, replacement);
    }

    private static boolean canContinue(ServerPlayer player, Charge charge) {
        return canHoldTool(player) && player.getMainHandItem().is(charge.weapon())
                && player.getInventory().selected == charge.slot() && player.isUsingItem()
                && player.getUsedItemHand() == InteractionHand.MAIN_HAND;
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
        var level = aim.core().getLevel();
        var coreBody = level == null ? null : Sable.HELPER.getContaining(level, aim.core().getBlockPos());
        var previewBody = coreBody == null ? aim.body() : coreBody.getUniqueId();
        // The bounded text slot carries a core name while charging, or a reason code while unavailable.
        var reason = status.blockReason();
        return new Hud(phase, previewBody, seconds, settings.chargeSeconds() * TICKS_PER_SECOND, 0,
                reason == null ? "" : reason.code());
    }

    private static double chargeRange(Player player) { return Math.min(MAX_CHARGE_RANGE, player.blockInteractionRange()); }

    private static Vec3 worldPosition(ServerPlayer player) {
        return SableBodyProbe.toWorld(player.level(), player.position());
    }

    private static Aim aim(ServerPlayer player, BlockHitResult hit, double range) {
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        var level = player.serverLevel();
        var block = hit.getBlockPos();
        if (!level.hasChunkAt(block)) return null;
        var body = Sable.HELPER.getContaining(level, block);
        if (body == null || body.isRemoved()) return null;
        var ownership = BodyOwnership.get(level);
        var owner = ownership.owner(block);
        if (owner == null || ownership.part(block) != null) return null;
        var core = ownership.loadedHeart(level, owner);
        if (core == null || !core.supportsOverride() || !SableBodyProbe.connected(level, core.getBlockPos(), body.getUniqueId())) return null;
        var worldHit = body.logicalPose().transformPosition(hit.getLocation());
        if (!withinAimRange(player, worldHit, range)) return null;
        return new Aim(core, body.getUniqueId(), block.immutable(), hit.getLocation());
    }

    private static Vec3 retainedPoint(ServerPlayer player, Charge charge, SubLevel body) {
        var aim = charge.aim();
        var level = player.serverLevel();
        if (!canContinue(player, charge) || aim.core().getLevel() != level || aim.core().isRemoved()
                || !aim.core().overrideSettings().enabled() || !aim.core().operational()
                || worldPosition(player).distanceToSqr(charge.origin()) > MOVEMENT_TOLERANCE_SQUARED
                || body == null || body.isRemoved() || !aim.body().equals(body.getUniqueId())
                || !level.hasChunkAt(aim.block()) || level.getBlockState(aim.block()).isAir()) return null;
        var ownership = BodyOwnership.get(level);
        if (!aim.core().creatureId().equals(ownership.owner(aim.block())) || ownership.part(aim.block()) != null) return null;
        var point = body.logicalPose().transformPosition(aim.point());
        return withinReach(player, point) ? point : null;
    }

    public static boolean withinReach(Player player, Vec3 point) {
        return withinAimRange(player, point, chargeRange(player));
    }

    private static boolean withinAimRange(Player player, Vec3 point, double range) {
        return SableBodyProbe.toWorld(player.level(), player.getEyePosition()).distanceToSqr(point) <= range * range + 1E-5;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.sablelife.override_tool_effect").withStyle(net.minecraft.ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.sablelife.override_tool_owner").withStyle(net.minecraft.ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.sablelife.override_tool_rights").withStyle(net.minecraft.ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.sablelife.override_tool_use"));
    }
}
