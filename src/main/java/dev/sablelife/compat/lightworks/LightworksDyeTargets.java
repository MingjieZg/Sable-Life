package dev.sablelife.compat.lightworks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.fml.ModList;

import java.util.HashSet;
import java.util.Set;

/** Native Lightworks dye interactions, resolved after the block registry has loaded. */
public final class LightworksDyeTargets {
    private static final String MOD_ID = "lightworks";
    private static final String CONTENT = "com.goldskinmc.lightworks.content.";

    private LightworksDyeTargets() {}

    private static final class RegisteredTargets {
        private static final Set<Block> BLOCKS = detect();
    }

    public static boolean available() { return !RegisteredTargets.BLOCKS.isEmpty(); }

    public static boolean supports(BlockState state) { return RegisteredTargets.BLOCKS.contains(state.getBlock()); }

    private static Set<Block> detect() {
        var mods = ModList.get();
        if (mods == null || !mods.isLoaded(MOD_ID)) return Set.of();
        var targets = new HashSet<Block>();
        add(targets, "directional.DirectionalLightBlock", "searchlight", "floodlight", "headlight");
        add(targets, "signal.EdgeLightBlock", "edge_light");
        add(targets, "signal.SignalLampBlock", "warning_light", "tail_light");
        add(targets, "beacon.RotatingBeaconBlock", "rotating_beacon");
        return Set.copyOf(targets);
    }

    private static void add(Set<Block> targets, String className, String... paths) {
        try {
            var implementation = Class.forName(CONTENT + className, false, LightworksDyeTargets.class.getClassLoader());
            if (!Block.class.isAssignableFrom(implementation)) return;
            var use = implementation.getDeclaredMethod("useItemOn", ItemStack.class, BlockState.class, Level.class,
                    BlockPos.class, Player.class, InteractionHand.class, BlockHitResult.class);
            if (use.getReturnType() != ItemInteractionResult.class) return;
            for (String path : paths) {
                var block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(MOD_ID, path));
                if (implementation.isInstance(block)) targets.add(block);
            }
        } catch (ReflectiveOperationException | LinkageError | SecurityException incompatible) {
            // Other independently supported Lightworks block types remain available.
        }
    }
}
