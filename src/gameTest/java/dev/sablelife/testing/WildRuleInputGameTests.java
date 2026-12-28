package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintRootFiles;
import dev.sablelife.SableLife;
import dev.sablelife.module.AuthoringLimits;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.ownership.WildEncounterMenu;
import dev.sablelife.ownership.WildEncounters;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.EncoderException;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.util.UUID;

@GameTestHolder("sablelife_blueprint_spawn_tests")
@PrefixGameTestTemplate(false)
public final class WildRuleInputGameTests {
    @GameTest(template = "combat", batch = "wild_rule_inputs")
    public static void WildRulesCheckPermissionAndNestingBeforeParsing(GameTestHelper h) throws IOException {
        var level = h.getLevel();
        var registry = WildEncounters.get(level.getServer());
        var file = "rule_input_" + UUID.randomUUID();
        var path = SableBlueprintRootFiles.path(level.getServer(), file);
        try (var fixture = WildRuleInputGameTests.class.getResourceAsStream("/fixtures/reef-shark.nbt")) {
            if (fixture == null) throw new IOException("Missing Reef Shark test fixture");
            Files.createDirectories(path.getParent());
            Files.copy(fixture, path);
        }
        try {
            registry.loadBlueprint(level, "", file, true);
            var author = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "WildRuleEditor")) {
                boolean operator = true;
                @Override public boolean canUseGameMasterBlocks() { return operator && isCreative(); }
            };
            author.setGameMode(GameType.CREATIVE);
            author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SableLife.WILD_ENCOUNTER_TOOL.get()));
            var menu = new WildEncounterMenu(1, author.getInventory(), author);
            menu.action(author, "select", file);
            h.assertTrue(menu.stillValid(author) && file.equals(menu.snapshot().getString("Selected")),
                    "The authorized menu could not select its test rule");
            var settings = registry.snapshot(level, file);
            settings.putString("File", file);
            settings.putString("Environment", "underwater");
            settings.putString("Time", "night");
            settings.putString("SpawnAnnouncement", "Reef [shark] {test");
            int expected = settings.getCompound("Conditions").getInt("WaterDepth");
            for (String operation : new String[]{"conditions", "save_rule"}) {
                settings.putInt("WaterDepth", expected + 1);
                var valid = nested(settings, AuthoringLimits.MAX_DEPTH);
                var tooDeep = nested(settings, AuthoringLimits.MAX_DEPTH + 1);
                var before = registry.snapshot(level, file);
                author.operator = false;
                send(h, menu, author, operation, valid);
                author.operator = true;
                author.setGameMode(GameType.SURVIVAL);
                send(h, menu, author, operation, valid);
                author.setGameMode(GameType.CREATIVE);
                author.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                send(h, menu, author, operation, valid);
                author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SableLife.WILD_ENCOUNTER_TOOL.get()));
                h.assertTrue(before.equals(registry.snapshot(level, file)), operation + " allowed an unauthorized edit");
                send(h, menu, author, operation, tooDeep);
                h.assertTrue(before.equals(registry.snapshot(level, file)), operation + " accepted excessive nesting");

                var maximum = " ".repeat(16000 - valid.length()) + valid;
                send(h, menu, author, operation, maximum);
                send(h, menu, author, operation, maximum);
                expected++;
                var restricted = registry.snapshot(level, file);
                h.assertTrue(restricted.getCompound("Conditions").getString("Time").equals("night"), "Time field lost");
                var invalid = settings.copy();
                invalid.putString("Time", "invalid");
                send(h, menu, author, operation, invalid.toString());
                h.assertTrue(registry.snapshot(level, file).equals(restricted), "Unknown time accepted");
                invalid.remove("Time");
                send(h, menu, author, operation, invalid.toString());
                h.assertTrue(registry.snapshot(level, file).equals(restricted), "Legacy edit lost time");
                h.assertTrue(registry.snapshot(level, file).getCompound("Conditions").getInt("WaterDepth") == expected,
                        operation + " could not save the maximum valid input after rejection");
                try {
                    send(h, menu, author, operation, maximum + " ");
                    h.fail(operation + " accepted more than 16,000 characters");
                } catch (EncoderException expectedFailure) {
                    // The encoder must reject an oversized request before it reaches the menu.
                }
            }
        } finally {
            registry.removeRule(level, file);
            Files.deleteIfExists(path);
        }
        h.succeed();
    }

    private static String nested(CompoundTag settings, int depth) {
        int lists = depth - 1;
        return "{Extra:" + "[".repeat(lists) + "0" + "]".repeat(lists) + "," + settings.toString().substring(1);
    }

    private static void send(GameTestHelper h, WildEncounterMenu menu, ServerPlayer player, String operation, String text) {
        send(menu,player,operation,text);
    }

    static void send(WildEncounterMenu menu, ServerPlayer player, String operation, String text) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
        try {
            var request = new ModuleNetworking.Action(menu.containerId, 0, new UUID(0, 0), "wild_encounter", operation, 0, text);
            ModuleNetworking.Action.CODEC.encode(buffer, request);
            var received = ModuleNetworking.Action.CODEC.decode(buffer);
            if (!received.equals(request) || buffer.isReadable()) throw new AssertionError("Rule packet did not round-trip");
            menu.action(player, received.key(), received.text());
        } finally {
            buffer.release();
        }
    }
}
