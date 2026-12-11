package dev.sablelife.apidemo;

import dev.sablelife.api.core.CoreActivatedEvent;
import dev.sablelife.api.core.CoreDeathEvent;
import dev.sablelife.api.core.CoreOverrideSucceededEvent;
import dev.sablelife.api.core.CoreReleasedEvent;
import dev.sablelife.api.core.CoreSetting;
import dev.sablelife.api.core.CoreSettingsPage;
import dev.sablelife.api.core.CoreSettingsRegistry;
import dev.sablelife.api.core.CoreSignalApi;
import dev.sablelife.api.core.CoreTargetApi;
import dev.sablelife.api.module.ModuleBehavior;
import dev.sablelife.api.module.ModuleContext;
import dev.sablelife.api.module.ModuleDefinition;
import dev.sablelife.api.module.ModuleDefinition.Category;
import dev.sablelife.api.module.ModuleDefinition.Core;
import dev.sablelife.api.module.ModuleDefinition.MarkMode;
import dev.sablelife.api.module.ModuleDefinition.NumberOption;
import dev.sablelife.api.module.ModuleRegistry;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;

@Mod(ApiDemoAddon.ID)
@EventBusSubscriber(modid = ApiDemoAddon.ID)
public final class ApiDemoAddon {
    public static final String ID = "sablelife_api_demo";
    private static final String TEXT = "api_demo.sablelife_api_demo.";
    private static final ResourceLocation PAGE = ResourceLocation.fromNamespaceAndPath(ID, "demo");
    private static final ResourceLocation ACQUIRED = ResourceLocation.fromNamespaceAndPath(ID, "acquired");
    private static final Set<Core> CORES = Set.of(Core.HEART);

    public ApiDemoAddon() {
        CoreSettingsRegistry.register(new CoreSettingsPage(PAGE, TEXT + "name", CORES, List.of(
                CoreSetting.integer("radius", TEXT + "radius", 1, 32, 12, 1)
                        .withDescription(TEXT + "radius.help"),
                CoreSetting.choice("targets", TEXT + "targets", "mobs", List.of(
                        new CoreSetting.Choice("mobs", TEXT + "mobs"),
                        new CoreSetting.Choice("players", TEXT + "players")))
                        .withDescription(TEXT + "targets.help"))));
        ModuleRegistry.register(new ModuleDefinition(ResourceLocation.fromNamespaceAndPath(ID, "api_demo"),
                TEXT + "name", TEXT + "module.help", Category.SIGNAL, CORES, MarkMode.NONE,
                List.of(new NumberOption("output_channel", TEXT + "output_channel", 1, 65_535, 1)),
                DemoBehavior::new));
    }

    private static final class DemoBehavior implements ModuleBehavior {
        private int ticksToScan;
        private boolean tracking;

        @Override
        public void onTick(ModuleContext context) {
            int channel = (int) context.option("output_channel");
            if (ticksToScan-- == 0) {
                ticksToScan = 9;
                scan(context, channel);
            }
            context.setInternalSignal(channel, tracking ? 7 : 0);
        }

        private void scan(ModuleContext context, int channel) {
            var status = context.coreStatus();
            if (status == null || !status.operational()) {
                tracking = false;
                return;
            }
            var level = context.level();
            var type = "players".equals(context.coreChoice(PAGE, "targets"))
                    ? CoreTargetApi.TargetType.PLAYERS : CoreTargetApi.TargetType.MOBS;
            var query = new CoreTargetApi.Query(context.coreSetting(PAGE, "radius"), type, 1, true);
            var result = CoreTargetApi.search(level, status.creatureId(), query);
            if (!result.targets().isEmpty()) {
                var point = result.targets().getFirst().position();
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, point.x, point.y + 0.6, point.z,
                        3, 0.2, 0.15, 0.2, 0);
                if (!tracking) CoreSignalApi.pulse(level, status.creatureId(), ACQUIRED, channel, 15, 10);
            }
            tracking = !result.targets().isEmpty();
            if (context.internalSignal(channel) > 0) {
                var point = status.position();
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, point.x, point.y + 0.7, point.z,
                        4, 0.16, 0.08, 0.16, 0.02);
            }
        }
    }

    @SubscribeEvent
    public static void activated(CoreActivatedEvent event) {
        report(event.level(), event.coreType(), event.position(), "activated");
    }

    @SubscribeEvent
    public static void released(CoreReleasedEvent event) {
        report(event.level(), event.coreType(), event.position(), "released");
    }

    @SubscribeEvent
    public static void overridden(CoreOverrideSucceededEvent event) {
        report(event.level(), event.coreType(), event.position(), "overridden");
    }

    @SubscribeEvent
    public static void died(CoreDeathEvent event) {
        report(event.level(), event.coreType(), event.position(), "died");
    }

    private static void report(ServerLevel level, Core type, Vec3 position, String message) {
        if (type != Core.HEART) return;
        var block = BlockPos.containing(position);
        var text = Component.translatable(TEXT + message, block.getX(), block.getY(), block.getZ());
        for (var player : level.players()) {
            if (player.distanceToSqr(position) <= 16 * 16) player.sendSystemMessage(text);
        }
    }
}
