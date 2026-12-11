package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.CoreOverrideSettings;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartSettingsMenu;
import dev.sablelife.module.ModuleNetworking.Action;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@GameTestHolder("sablelife_override_tests")
@PrefixGameTestTemplate(false)
public final class OverrideProtectionGameTests {
    private static final UUID NO_MODULE = new UUID(0, 0);

    @GameTest(template = "combat", batch = "override_protection_settings")
    public static void SelectionSurvivesCoreSaveAndRemapsOnCopy(GameTestHelper test) {
        var level = test.getLevel();
        var core = place(test, 3);
        var editor = TestActors.creative(level);
        placeNear(editor, core);
        var menu = new HeartSettingsMenu(1, editor.getInventory(), core, 6);
        var first = core.modules().add("sequence").id();
        var second = core.modules().add("sound").id();
        var excluded = core.modules().add("laser").id();
        test.assertTrue(!action(test, menu, editor, CoreOverrideSettings.PROTECTION_VIEW, 1, "")
                        && action(test, menu, editor, CoreOverrideSettings.ENABLED, 1, "")
                        && !select(test, menu, editor, first, true)
                        && !menu.snapshot().contains(HeartSettingsMenu.OVERRIDE_PROTECTION_ROWS)
                        && action(test, menu, editor, CoreOverrideSettings.PROTECTION_VIEW, 1, ""),
                "The selector opened disabled or accepted an edit without an open selection");
        var rows = menu.snapshot().getList(HeartSettingsMenu.OVERRIDE_PROTECTION_ROWS, Tag.TAG_COMPOUND);
        test.assertTrue(rows.size() == 3 && rows.getCompound(0).getUUID("Id").equals(first)
                        && rows.getCompound(1).getUUID("Id").equals(second) && rows.getCompound(2).getUUID("Id").equals(excluded),
                "Module picker did not show all current modules in authored order");
        test.assertTrue(select(test, menu, editor, first, true) && select(test, menu, editor, first, true)
                        && select(test, menu, editor, second, true)
                        && !select(test, menu, editor, UUID.randomUUID(), true)
                        && !action(test, menu, editor, CoreOverrideSettings.PROTECT_MODULE, Double.NaN, excluded.toString())
                        && !action(test, menu, editor, CoreOverrideSettings.PROTECT_MODULE, 1, "x".repeat(CoreOverrideSettings.MODULE_ID_LENGTH))
                        && menu.snapshot().getInt(HeartSettingsMenu.OVERRIDE_PROTECTION_COUNT) == 2
                        && core.overrideSettings().protectedModules().equals(Set.of(first, second)),
                "Invalid or repeated selections changed the protected set");
        editor.setGameMode(GameType.SURVIVAL);
        test.assertTrue(!select(test, menu, editor, first, false), "A survival player changed the protected list");
        editor.setGameMode(GameType.CREATIVE);
        test.assertTrue(action(test, menu, editor, CoreOverrideSettings.PROTECTION_VIEW, 0, "")
                        && !menu.snapshot().contains(HeartSettingsMenu.OVERRIDE_PROTECTION_ROWS)
                        && !select(test, menu, editor, first, false)
                        && action(test, menu, editor, CoreOverrideSettings.OUTPUT_CHANNEL, 5, ""),
                "A closed picker still accepted changes or interfered with the output-channel field");
        var saved = core.saveWithoutMetadata(level.registryAccess());
        var restored = new HeartBlockEntity(core.getBlockPos(), core.getBlockState());
        restored.loadWithComponents(saved, level.registryAccess());
        test.assertTrue(restored.overrideSettings().equals(core.overrideSettings()), "World reload lost guarded IDs or an existing setting");
        saved.getCompound(CoreOverrideSettings.TAG).remove("ProtectedModules");
        restored.loadWithComponents(saved, level.registryAccess());
        test.assertTrue(restored.overrideSettings().protectedModules().isEmpty()
                        && restored.overrideSettings().outputChannel() == 5,
                "A prior 470 save gained guards or lost its configured output channel");

        var copy = place(test, 7);
        placeNear(editor, copy);
        test.assertTrue(copy.pasteConfiguration(editor, core.copyConfiguration()), "Configuration paste was rejected");
        var copies = copy.modules().all();
        test.assertTrue(copies.size() == 3 && copies.stream().noneMatch(module -> Set.of(first, second, excluded).contains(module.id()))
                        && copy.overrideSettings().protectedModules().equals(Set.of(copies.get(0).id(), copies.get(1).id()))
                        && copy.overrideSettings().outputChannel() == 5,
                "Configuration paste did not remap guarded module IDs, or changed unrelated settings");
        test.assertTrue(copy.modules().remove(copies.getFirst().id())
                        && copy.overrideSettings().protectedModules().equals(Set.of(copies.get(1).id())),
                "Deleting a module retained its guard or removed another guard");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "override_protection_triggers")
    public static void OnlyCurrentTriggersFromSelectedModulesProtectTheCore(GameTestHelper test) {
        var level = test.getLevel();
        var dormant = place(test, 3);
        var editor = TestActors.creative(level);
        placeNear(editor, dormant);
        var first = dormant.modules().add("message_display");
        var second = dormant.modules().add("message_display");
        var unselected = dormant.modules().add("message_display");
        for (int i = 0; i < 2; i++) dormant.wireless().channel(dormant.wireless().add()).set(6, 3);
        first.edit("trigger", 2, "");
        first.edit("channel", 1, "");
        second.edit("trigger", 2, "");
        second.edit("channel", 2, "");
        unselected.edit("trigger", 0, "");
        var menu = new HeartSettingsMenu(1, editor.getInventory(), dormant, 6);
        test.assertTrue(action(test, menu, editor, CoreOverrideSettings.ENABLED, 1, "")
                        && action(test, menu, editor, CoreOverrideSettings.PROTECTION_VIEW, 1, "")
                        && select(test, menu, editor, first.id(), true)
                        && select(test, menu, editor, second.id(), true)
                        && !dormant.overrideProtectionActive(),
                "Dormant protection was active or failed to select independent guards");

        var pos = dormant.getBlockPos();
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos),
                new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ()));
        var core = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        placeNear(editor, core);
        core.tryActivate(editor);
        test.assertTrue(core.operational() && !core.overrideProtectionActive(),
                "An unselected active module, or merely enabled guard, protected the core");
        core.wireless().programOutputs("fixture", Map.of(0, 15));
        test.assertTrue(core.overrideProtectionActive(), "The first selected module did not protect while triggered");
        core.wireless().programOutputs("fixture", Map.of(1, 15));
        test.assertTrue(core.overrideProtectionActive(), "The second selected module did not protect independently");
        core.modules().find(second.id()).edit("enabled", 0, "");
        test.assertTrue(!core.overrideProtectionActive(), "A disabled module protected despite its trigger input");
        core.modules().find(second.id()).edit("enabled", 1, "");
        core.wireless().programOutputs("fixture", Map.of());
        test.assertTrue(!core.overrideProtectionActive(), "An old trigger persisted after power fell");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "override_protection_wire")
    public static void ProtectionPacketRejectsOversizedModuleIds(GameTestHelper test) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess());
        try {
            String oversized = "a".repeat(CoreOverrideSettings.MODULE_ID_LENGTH + 1);
            boolean rejected = false;
            try {
                Action.CODEC.encode(buffer, new Action(1, 0, NO_MODULE, "core",
                        CoreOverrideSettings.PROTECT_MODULE, 1, oversized));
            } catch (EncoderException expected) {
                rejected = true;
            }
            test.assertTrue(rejected, "Protection encoder accepted an oversized module ID");
            buffer.clear();
            buffer.writeVarInt(1).writeVarInt(0).writeUUID(NO_MODULE).writeUtf("core", 16)
                    .writeUtf(CoreOverrideSettings.PROTECT_MODULE, 64).writeDouble(1);
            buffer.writeUtf(oversized, 80);
            rejected = false;
            try {
                Action.CODEC.decode(buffer);
            } catch (DecoderException expected) {
                rejected = true;
            }
            test.assertTrue(rejected, "Protection decoder accepted an oversized module ID");
        } finally {
            buffer.release();
        }
        test.succeed();
    }

    private static HeartBlockEntity place(GameTestHelper test, int x) {
        var pos = test.absolutePos(new BlockPos(x, 4, 3));
        test.getLevel().setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        return (HeartBlockEntity) test.getLevel().getBlockEntity(pos);
    }

    private static void placeNear(ServerPlayer editor, HeartBlockEntity core) {
        editor.setPos(SableBodyProbe.toWorld(core.getLevel(), core.getBlockPos().getCenter()).add(0, 0, 3));
    }

    private static boolean select(GameTestHelper test, HeartSettingsMenu menu, ServerPlayer editor, UUID module, boolean selected) {
        return action(test, menu, editor, CoreOverrideSettings.PROTECT_MODULE, selected ? 1 : 0, module.toString());
    }

    private static boolean action(GameTestHelper test, HeartSettingsMenu menu, ServerPlayer editor,
                                  String key, double value, String text) {
        var packet = new Action(menu.containerId, 0, NO_MODULE, "core", key, value, text);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess());
        try {
            Action.CODEC.encode(buffer, packet);
            var decoded = Action.CODEC.decode(buffer);
            test.assertTrue(packet.equals(decoded) && buffer.readableBytes() == 0, "Override selection changed on the wire");
            return menu.action(editor, decoded.key(), decoded.value(), decoded.text());
        } finally {
            buffer.release();
        }
    }
}
