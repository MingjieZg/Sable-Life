package dev.sablelife.module;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablelife.SableLife;
import dev.sablelife.SableLifeServerConfig;
import dev.sablelife.ownership.BodyProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ScaffoldingBlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;

/** Limits a held block's native placement to the module's marked face and its immediate footprint. */
@EventBusSubscriber(modid = SableLife.MOD_ID)
public final class BlockInteractionPlacement {
    private static final ThreadLocal<Action> ACTIVE = new ThreadLocal<>();

    private BlockInteractionPlacement() {}

    record Target(ServerLevel level, @Nullable SubLevel body, BlockPos clicked, BlockPos destination, Direction face) {
        private boolean contains(BlockPos pos) {
            return level.isInWorldBounds(pos) && level.hasChunkAt(pos)
                    && Sable.HELPER.getContaining(level, pos) == body
                    && level.getWorldBorder().isWithinBounds(worldPosition(pos));
        }

        private BlockPos worldPosition(BlockPos pos) {
            return body == null ? pos : BlockPos.containing(body.logicalPose().transformPosition(pos.getCenter()));
        }

        private boolean permits(FakePlayer actor, BlockPos pos) {
            return contains(pos) && level.mayInteract(actor, worldPosition(pos));
        }

        BlockHitResult hit() {
            // Without a World support block, use the exact destination as the clicked cell.
            var hitBlock = body == null && level.getBlockState(clicked).isAir() ? destination : clicked;
            var location = clicked.getCenter().add(Vec3.atLowerCornerOf(face.getNormal()).scale(.5));
            return new BlockHitResult(location, face, hitBlock, false);
        }
    }

    private static final class Action {
        final Target target;
        final FakePlayer actor;
        List<BlockSnapshot> snapshots = List.of();
        boolean placing;
        boolean validated;

        Action(Target target, FakePlayer actor) {
            this.target = target;
            this.actor = actor;
        }
    }

    static @Nullable Target target(ServerLevel level, ModuleBlockInteraction.Area area) {
        if (!SableLifeServerConfig.allowBlockInteractionPlacement()) return null;
        var clicked = BlockPos.containing(area.point());
        var target = new Target(level, area.body(), clicked, clicked.relative(area.face()), area.face());
        return target.contains(clicked) && target.contains(target.destination())
                && (target.body() == null || !level.getBlockState(clicked).isAir()) ? target : null;
    }

    static boolean canPreviewDestination(Target target, ItemStack stack) {
        try {
            var context = new BlockPlaceContext(target.level(), null, InteractionHand.MAIN_HAND,
                    stack.copyWithCount(1), target.hit());
            return hasDestinationSpace(target, context);
        } catch (LinkageError | RuntimeException incompatible) {
            // Some modded placement checks require a player. Preview never executes a simulated use.
            return false;
        }
    }

    static boolean permits(Target target, FakePlayer actor) {
        return SableLifeServerConfig.allowBlockInteractionPlacement()
                && ACTIVE.get() == null && !captureBusy(target.level())
                && target.permits(actor, target.clicked()) && target.permits(actor, target.destination());
    }

    /** Opens the existing own-body placement gates for this exact server-side call only. */
    public static boolean isBodyPlacement(@Nullable Player player, Level level, BlockPos clicked, BlockPos destination) {
        if (!(player instanceof FakePlayer)) return false;
        var action = ACTIVE.get();
        return action != null && action.actor == player && action.target.level() == level && action.target.body() != null
                && action.target.clicked().equals(clicked) && action.target.destination().equals(destination);
    }

    static void use(Target target, FakePlayer actor, ItemStack stack, BlockHitResult hit) {
        var level = target.level();
        if (!permits(target, actor) || !stack.isItemEnabled(level.enabledFeatures())
                || actor.isSpectator() || actor.getCooldowns().isOnCooldown(stack.getItem())) return;
        var action = new Action(target, actor);
        boolean originalShift = actor.isShiftKeyDown();
        float originalPitch = actor.getXRot();
        var originalStack = stack.copy();
        ACTIVE.set(action);
        try {
            actor.setShiftKeyDown(true);
            actor.setXRot(switch (hit.getDirection()) {
                case UP -> 90;
                case DOWN -> -90;
                default -> 0;
            });
            var event = new PlayerInteractEvent.RightClickBlock(actor, InteractionHand.MAIN_HAND, hit.getBlockPos(), hit);
            NeoForge.EVENT_BUS.post(event);
            if (event.isCanceled() || event.getUseItem() == TriState.FALSE || actor.getMainHandItem() != stack
                    || !ItemStack.matches(originalStack, stack) || captureBusy(level)
                    || !SableLifeServerConfig.allowBlockInteractionPlacement()
                    || !target.permits(actor, target.clicked()) || !target.permits(actor, target.destination())) return;

            var context = new UseOnContext(actor, InteractionHand.MAIN_HAND, hit);
            if (!staysOnTarget(target, (BlockItem) stack.getItem(), context)) return;
            // Execute the item's native placement and snapshot events without activating the clicked block.
            InteractionResult result;
            action.placing = true;
            try {
                result = stack.useOn(context);
            } catch (RuntimeException | LinkageError failure) {
                if (rollback(action)) actor.setItemInHand(InteractionHand.MAIN_HAND, originalStack);
                throw failure;
            } finally {
                if (captureBusy(level) && rollback(action)) actor.setItemInHand(InteractionHand.MAIN_HAND, originalStack);
                action.placing = false;
            }
            if (result.consumesAction() && action.validated) commit(action);
        } finally {
            ACTIVE.remove();
            actor.setShiftKeyDown(originalShift);
            actor.setXRot(originalPitch);
        }
    }

    private static boolean staysOnTarget(Target target, BlockItem item, UseOnContext use) {
        var context = new BlockPlaceContext(use);
        var destination = target.destination();
        if (!hasDestinationSpace(target, context)) return false;
        if (item instanceof ScaffoldingBlockItem) {
            // An existing scaffold makes vanilla search a column or line for another destination.
            if (target.level().getBlockState(destination).is(item.getBlock())) return false;
            for (Direction direction : Direction.values()) {
                if (direction != Direction.UP && !target.contains(destination.relative(direction))) return false;
            }
        }
        var placement = item.updatePlacementContext(context);
        return placement != null && destination.equals(placement.getClickedPos());
    }

    private static boolean hasDestinationSpace(Target target, BlockPlaceContext context) {
        return target.destination().equals(context.getClickedPos())
                && target.level().getBlockState(target.destination()).canBeReplaced(context);
    }

    /** Native placement listeners may still cancel the action after the ordinary ownership callback. */
    public static boolean defersOwnership(BlockEvent.EntityPlaceEvent event) {
        var action = ACTIVE.get();
        return action != null && action.placing && event.getEntity() == action.actor
                && event.getLevel() == action.target.level();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void placed(BlockEvent.EntityPlaceEvent event) {
        var action = ACTIVE.get();
        if (action == null || !action.placing || event.getEntity() != action.actor) return;
        action.validated = false;
        var target = action.target;
        var changes = event instanceof BlockEvent.EntityMultiPlaceEvent multi
                ? List.copyOf(multi.getReplacedBlockSnapshots()) : List.of(event.getBlockSnapshot());
        action.snapshots = changes;
        boolean hasDestination = false;
        for (var change : changes) {
            var pos = change.getPos();
            hasDestination |= pos.equals(target.destination());
            if (change.getLevel() != target.level() || pos.equals(target.clicked())
                    || pos.distManhattan(target.destination()) > 1 || !target.permits(action.actor, pos)) {
                event.setCanceled(true);
                return;
            }
        }
        if (!hasDestination) event.setCanceled(true);
        else action.validated = true;
    }

    /** During native capture or restore, the earliest snapshot owns this cell's placement metadata. */
    public static @Nullable BlockSnapshot originalSnapshot(ServerLevel level, BlockPos pos) {
        if (!level.captureBlockSnapshots && !level.restoringBlockSnapshots) return null;
        var action = ACTIVE.get();
        if (action == null || !action.placing || action.target.level() != level) return null;
        var snapshots = level.captureBlockSnapshots ? level.capturedBlockSnapshots : action.snapshots;
        for (var snapshot : snapshots) {
            if (snapshot.getPos().equals(pos)) return snapshot;
        }
        return null;
    }

    private static void commit(Action action) {
        var level = action.target.level();
        var originals = new LinkedHashMap<BlockPos, BlockSnapshot>();
        for (var snapshot : action.snapshots) originals.putIfAbsent(snapshot.getPos(), snapshot);
        for (var snapshot : originals.values()) {
            var pos = snapshot.getPos();
            var state = level.getBlockState(pos);
            BodyProtection.recordReplacement(level, pos, snapshot.getState(), state);
            if (!state.isAir()) BodyProtection.recordPlacement(level, pos);
        }
    }

    private static boolean captureBusy(ServerLevel level) {
        return level.captureBlockSnapshots || level.restoringBlockSnapshots || !level.capturedBlockSnapshots.isEmpty();
    }

    private static boolean rollback(Action action) {
        var level = action.target.level();
        var snapshots = level.capturedBlockSnapshots.isEmpty()
                ? action.snapshots : List.copyOf(level.capturedBlockSnapshots);
        action.snapshots = snapshots;
        level.captureBlockSnapshots = false;
        level.capturedBlockSnapshots.clear();
        level.restoringBlockSnapshots = true;
        try {
            boolean restored = true;
            for (var snapshot : snapshots.reversed()) {
                restored &= snapshot.restore(snapshot.getFlags() | Block.UPDATE_CLIENTS);
            }
            return restored;
        } finally {
            level.restoringBlockSnapshots = false;
            action.snapshots = List.of();
            action.validated = false;
        }
    }
}
