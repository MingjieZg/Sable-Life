package dev.sablelife.testing;

import dev.sablelife.SableLife;
import dev.sablelife.api.core.CoreSetting;
import dev.sablelife.api.core.CoreSettingsPage;
import dev.sablelife.api.core.CoreSettingsRegistry;
import dev.sablelife.api.module.ModuleDefinition.Core;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartSettingsMenu;
import dev.sablelife.module.ModuleNetworking.Action;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@GameTestHolder("sablelife_core_settings_addon_tests")
@PrefixGameTestTemplate(false)
public final class CoreSettingsAddonGameTests {
    private static final ResourceLocation FIRST = id("a_settings");
    private static final ResourceLocation LAST = id("z_settings");
    private static final ResourceLocation SURVIVAL = id("m_survival");
    private static final ResourceLocation REDSTONE = id("r_redstone");
    private static final ResourceLocation CHOICES = id("choice_settings");
    private static final UUID NO_MODULE = new UUID(0, 0);
    private static final String SAVE_KEY = "AddonCoreSettings";

    @GameTest(template = "combat", batch = "core_settings_addon")
    public static void pagesAndEditsAreScopedToCoreAndActivePage(GameTestHelper test) {
        registerPages();
        var heart = place(test, SableLife.HEART.get(), 3);
        var survival = place(test, SableLife.SURVIVAL_LIFE_CORE.get(), 5);
        var redstone = place(test, SableLife.REDSTONE_CORE.get(), 7);
        var editor = TestActors.creative(test.getLevel());
        editor.setPos(heart.getBlockPos().getCenter());
        var menu = new HeartSettingsMenu(1, editor.getInventory(), heart);
        var pages = pageIds(menu);
        test.assertTrue(pages.contains(FIRST.toString()) && pages.contains(LAST.toString())
                        && pages.indexOf(FIRST.toString()) < pages.indexOf(LAST.toString())
                        && !pages.contains(SURVIVAL.toString()) && !pages.contains(REDSTONE.toString()),
                "Heart Core addon pages were not sorted by ID and filtered by core type");
        test.assertTrue(!setting(test, menu, editor, FIRST, "amount", 9),
                "Edit succeeded before its page was selected");
        test.assertTrue(!action(test, menu, editor, "addonPage", 0, SURVIVAL.toString()),
                "Accepted a page for the wrong core type");
        test.assertTrue(select(test, menu, editor, FIRST)
                        && menu.snapshot().getString("AddonPage").equals(FIRST.toString())
                        && menu.snapshot().getCompound("AddonValues").getDouble("amount") == 3,
                "Selected page did not sync its initial values");
        test.assertTrue(setting(test, menu, editor, FIRST, "amount", 9)
                        && setting(test, menu, editor, FIRST, "amount", 9)
                        && CoreSettingsRegistry.value(heart, FIRST, "amount") == 9
                        && menu.snapshot().getCompound("AddonValues").getDouble("amount") == 9,
                "Valid repeated edits did not converge to one value");
        test.assertTrue(!setting(test, menu, editor, FIRST, "amount", 11)
                        && !setting(test, menu, editor, FIRST, "amount", 2.5)
                        && !setting(test, menu, editor, FIRST, "amount", Double.NaN)
                        && !setting(test, menu, editor, FIRST, "enabled", 2)
                        && !setting(test, menu, editor, FIRST, "missing_field", 1)
                        && !action(test, menu, editor, "addonSetting", 1, FIRST + "|amount|extra")
                        && CoreSettingsRegistry.value(heart, FIRST, "amount") == 9,
                "Server accepted a malformed or out-of-range edit");
        test.assertTrue(select(test, menu, editor, LAST)
                        && !setting(test, menu, editor, FIRST, "amount", 4)
                        && setting(test, menu, editor, LAST, "amount", 7)
                        && CoreSettingsRegistry.value(heart, FIRST, "amount") == 9
                        && CoreSettingsRegistry.value(heart, LAST, "amount") == 7,
                "A stale page action or a duplicate setting key affected another page");
        test.assertTrue(action(test, menu, editor, "viewPage", HeartSettingsMenu.HIT_EFFECT_PAGE, "")
                        && !setting(test, menu, editor, LAST, "amount", 2),
                "Built-in hit-effects navigation did not leave the addon page");
        test.assertTrue(heart.health().activate() && select(test, menu, editor, LAST)
                        && !setting(test, menu, editor, LAST, "amount", 2),
                "An active Heart Core allowed edits even though the player's view access was valid");

        editor.setGameMode(GameType.SURVIVAL);
        editor.setPos(survival.getBlockPos().getCenter());
        var survivalMenu = new HeartSettingsMenu(2, editor.getInventory(), survival);
        test.assertTrue(pageIds(survivalMenu).contains(SURVIVAL.toString())
                        && !pageIds(survivalMenu).contains(FIRST.toString())
                        && select(test, survivalMenu, editor, SURVIVAL)
                        && setting(test, survivalMenu, editor, SURVIVAL, "enabled", 1),
                "A survival player could not edit an addon page supported by the Survival Core");
        editor.setGameMode(GameType.SPECTATOR);
        test.assertTrue(!setting(test, survivalMenu, editor, SURVIVAL, "enabled", 0)
                        && CoreSettingsRegistry.value(survival, SURVIVAL, "enabled") == 1,
                "A spectator could edit a Survival Core addon setting");

        editor.setGameMode(GameType.CREATIVE);
        editor.setPos(redstone.getBlockPos().getCenter());
        var redstoneMenu = new HeartSettingsMenu(3, editor.getInventory(), redstone);
        test.assertTrue(pageIds(redstoneMenu).contains(REDSTONE.toString())
                        && !pageIds(redstoneMenu).contains(FIRST.toString())
                        && select(test, redstoneMenu, editor, REDSTONE)
                        && setting(test, redstoneMenu, editor, REDSTONE, "enabled", 1),
                "The Redstone Core did not accept its own registered settings page");
        var redstoneReloaded = new HeartBlockEntity(redstone.getBlockPos(), redstone.getBlockState());
        var registries = test.getLevel().registryAccess();
        redstoneReloaded.loadWithComponents(redstone.saveWithoutMetadata(registries), registries);
        test.assertTrue(CoreSettingsRegistry.value(redstoneReloaded, REDSTONE, "enabled") == 1,
                "The Redstone Core dropped its addon configuration on save or reload");
        editor.setPos(redstone.getBlockPos().getCenter().add(100, 0, 0));
        test.assertTrue(!setting(test, redstoneMenu, editor, REDSTONE, "enabled", 0),
                "A player outside the editor range could change an addon setting");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "core_settings_addon")
    public static void settingsSurviveReloadAndAbsentDefinitions(GameTestHelper test) {
        registerPages();
        var heart = place(test, SableLife.HEART.get(), 3);
        var registries = test.getLevel().registryAccess();
        var legacy = heart.saveWithoutMetadata(registries);
        legacy.remove(SAVE_KEY);
        legacy.putString("CreatureName", "Existing core");
        heart.loadWithComponents(legacy, registries);
        test.assertTrue(CoreSettingsRegistry.value(heart, FIRST, "amount") == 3
                        && heart.creatureName().equals("Existing core"),
                "Legacy core did not get the addon default while keeping its original configuration");

        var editor = TestActors.creative(test.getLevel());
        editor.setPos(heart.getBlockPos().getCenter());
        var menu = new HeartSettingsMenu(1, editor.getInventory(), heart);
        test.assertTrue(select(test, menu, editor, FIRST)
                        && setting(test, menu, editor, FIRST, "precision", 0.625)
                        && setting(test, menu, editor, FIRST, "amount", 8)
                        && select(test, menu, editor, LAST)
                        && setting(test, menu, editor, LAST, "amount", 2),
                "Failed to populate the persisted settings test");
        var saved = heart.saveWithoutMetadata(registries);
        var addon = saved.getCompound(SAVE_KEY);
        var removed = id("removed_" + UUID.randomUUID());
        var unknown = new CompoundTag();
        unknown.putDouble("amount", 6);
        unknown.putString("new_format", "kept");
        addon.put(removed.toString(), unknown);
        addon.getCompound(FIRST.toString()).putString("retired_field", "kept");
        addon.getCompound(LAST.toString()).putString("amount", "old or invalid type");

        var loaded = new HeartBlockEntity(heart.getBlockPos(), heart.getBlockState());
        loaded.loadWithComponents(saved, registries);
        test.assertTrue(CoreSettingsRegistry.value(loaded, FIRST, "precision") == 0.625
                        && CoreSettingsRegistry.value(loaded, FIRST, "amount") == 8
                        && CoreSettingsRegistry.value(loaded, LAST, "amount") == 6
                        && loaded.creatureName().equals("Existing core"),
                "Reload lost a stored value, failed to fall back on malformed data, or changed an old setting");
        var roundTrip = loaded.saveWithoutMetadata(registries).getCompound(SAVE_KEY);
        test.assertTrue(roundTrip.equals(addon) && CoreSettingsRegistry.find(removed) == null,
                "Save/load removed unknown addon data or rewrote its previous representation");
        register(new CoreSettingsPage(removed, "test.page.restored", Set.of(Core.HEART),
                List.of(CoreSetting.integer("amount", "test.option.amount", 0, 10, 1, 1))));
        test.assertTrue(CoreSettingsRegistry.value(loaded, removed, "amount") == 6,
                "A restored addon did not recover its retained setting");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "core_settings_addon")
    public static void bothCodecDirectionsEnforceTextBoundaries(GameTestHelper test) {
        String prefix = "settings_test:";
        var pageId = ResourceLocation.parse(prefix + "p".repeat(64 - prefix.length()));
        String key = "k".repeat(58);
        register(new CoreSettingsPage(pageId, "test.page.max", Set.of(Core.HEART),
                List.of(CoreSetting.integer(key, "test.option.max", 0, 1, 0, 1))));
        var selection = new Action(1, 0, NO_MODULE, "core", "addonPage", 0, pageId.toString());
        var edit = new Action(1, 0, NO_MODULE, "core", "addonSetting", 1, pageId + "|" + key);
        test.assertTrue(selection.equals(roundTrip(test, selection)) && edit.equals(roundTrip(test, edit)),
                "The longest supported page or field ID did not round trip on the real codec");
        assertTooLong(test, selection);
        assertTooLong(test, edit);
        test.succeed();
    }

    @GameTest(template = "combat", batch = "core_settings_choice")
    public static void choicesUseStableIdsAndExistingEditPermissions(GameTestHelper test) {
        var field = CoreSetting.choice("mode", "test.option.mode", "quiet", List.of(
                new CoreSetting.Choice("alert", "test.option.alert"),
                new CoreSetting.Choice("quiet", "test.option.quiet")
        )).withDescription("test.option.mode.help");
        register(new CoreSettingsPage(CHOICES, "test.page.choice", Set.of(Core.SURVIVAL), List.of(
                field, CoreSetting.integer("amount", "test.option.amount", 0, 10, 3, 1))));
        test.assertTrue(field.descriptionKey().equals("test.option.mode.help")
                        && field.choices().getFirst().id().equals("alert"),
                "The localized description or configured choice order was lost");

        var core = place(test, SableLife.SURVIVAL_LIFE_CORE.get(), 3);
        var registries = test.getLevel().registryAccess();
        var legacy = core.saveWithoutMetadata(registries);
        var oldValues = new CompoundTag();
        oldValues.putDouble("amount", 8);
        var pages = new CompoundTag();
        pages.put(CHOICES.toString(), oldValues);
        legacy.put(SAVE_KEY, pages);
        core.loadWithComponents(legacy, registries);
        test.assertTrue(CoreSettingsRegistry.choice(core, CHOICES, "mode").equals("quiet")
                        && CoreSettingsRegistry.value(core, CHOICES, "amount") == 8,
                "New choice did not apply its default while keeping the previous numeric value");

        var player = TestActors.creative(test.getLevel());
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(core.getBlockPos().getCenter());
        var menu = new HeartSettingsMenu(1, player.getInventory(), core);
        var alert = CHOICES + "|mode|alert";
        test.assertTrue(!action(test, menu, player, "addonChoice", 0, alert)
                        && select(test, menu, player, CHOICES)
                        && menu.snapshot().getCompound("AddonValues").getString("mode").equals("quiet"),
                "Choice was editable before selecting its page or did not sync its default ID");
        test.assertTrue(action(test, menu, player, "addonChoice", 0, alert)
                        && action(test, menu, player, "addonChoice", 0, alert)
                        && menu.snapshot().getCompound("AddonValues").getString("mode").equals("alert"),
                "Ordinary survival player could not set the choice by ID or retry the same choice");
        test.assertTrue(!action(test, menu, player, "addonChoice", 0, CHOICES + "|mode|retired")
                        && !action(test, menu, player, "addonChoice", 0, CHOICES + "|amount|alert")
                        && !action(test, menu, player, "addonChoice", 1, CHOICES + "|mode|quiet")
                        && !action(test, menu, player, "addonChoice", 0, CHOICES + "|mode|quiet|extra")
                        && !setting(test, menu, player, CHOICES, "mode", 1),
                "The menu accepted an unknown choice, wrong field type or malformed payload");
        player.setGameMode(GameType.SPECTATOR);
        test.assertTrue(!action(test, menu, player, "addonChoice", 0, CHOICES + "|mode|quiet"),
                "A spectator could change the choice");

        var saved = core.saveWithoutMetadata(registries);
        var savedValues = saved.getCompound(SAVE_KEY).getCompound(CHOICES.toString());
        test.assertTrue(savedValues.getString("mode").equals("alert") && savedValues.getDouble("amount") == 8,
                "The save did not store the selected string ID and original numeric value");
        var reloaded = new HeartBlockEntity(core.getBlockPos(), core.getBlockState());
        reloaded.loadWithComponents(saved, registries);
        test.assertTrue(CoreSettingsRegistry.choice(reloaded, CHOICES, "mode").equals("alert"),
                "Reload failed to restore the saved choice");

        savedValues.putString("mode", "retired");
        reloaded.loadWithComponents(saved, registries);
        test.assertTrue(CoreSettingsRegistry.choice(reloaded, CHOICES, "mode").equals("quiet")
                        && reloaded.saveWithoutMetadata(registries).getCompound(SAVE_KEY)
                        .getCompound(CHOICES.toString()).getString("mode").equals("retired"),
                "An unavailable saved choice failed to fall back while retaining the original string ID");
        test.succeed();
    }

    @GameTest(template = "combat", batch = "core_settings_choice")
    public static void choiceCodecEnforcesItsFullAddressLimit(GameTestHelper test) {
        String prefix = "settings_test:";
        String page = prefix + "p".repeat(64 - prefix.length());
        String field = "f".repeat(58);
        String choice = "c".repeat(58);
        var edit = new Action(1, 0, NO_MODULE, "core", "addonChoice", 0, page + "|" + field + "|" + choice);
        test.assertTrue(edit.text().length() == 182 && edit.equals(roundTrip(test, edit)),
                "Maximum-length choice address did not round trip through the real packet codec");
        assertTooLong(test, edit);
        test.succeed();
    }

    private static void assertTooLong(GameTestHelper test, Action allowed) {
        var text = allowed.text() + "x";
        var over = new Action(allowed.container(), allowed.revision(), allowed.module(), allowed.operation(),
                allowed.key(), allowed.value(), text);
        try {
            roundTrip(test, over);
            test.fail("Encoder accepted oversized " + allowed.key() + " text");
        } catch (EncoderException expected) {
            // Expected for a client attempting to encode invalid input.
        }
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess());
        try {
            buffer.writeVarInt(over.container());
            buffer.writeVarInt(over.revision());
            buffer.writeUUID(over.module());
            buffer.writeUtf(over.operation());
            buffer.writeUtf(over.key());
            buffer.writeDouble(over.value());
            buffer.writeUtf(over.text());
            try {
                Action.CODEC.decode(buffer);
                test.fail("Decoder accepted oversized " + allowed.key() + " text");
            } catch (DecoderException expected) {
                // The receiving side also rejects a malformed packet from a custom client.
            }
        } finally {
            buffer.release();
        }
    }

    private static void registerPages() {
        register(new CoreSettingsPage(LAST, "test.page.last", Set.of(Core.HEART),
                List.of(CoreSetting.integer("amount", "test.option.amount", 0, 10, 6, 1))));
        register(new CoreSettingsPage(FIRST, "test.page.first", Set.of(Core.HEART), List.of(
                CoreSetting.integer("amount", "test.option.amount", 0, 10, 3, 1),
                CoreSetting.toggle("enabled", "test.option.enabled", false),
                CoreSetting.decimal("precision", "test.option.precision", 0, 1, 0.5, 0.125))));
        register(new CoreSettingsPage(SURVIVAL, "test.page.survival", Set.of(Core.SURVIVAL),
                List.of(CoreSetting.toggle("enabled", "test.option.enabled", false))));
        register(new CoreSettingsPage(REDSTONE, "test.page.redstone", Set.of(Core.REDSTONE),
                List.of(CoreSetting.toggle("enabled", "test.option.enabled", false))));
    }

    private static void register(CoreSettingsPage page) {
        if (CoreSettingsRegistry.find(page.id()) == null) CoreSettingsRegistry.register(page);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("settings_test", path);
    }

    private static HeartBlockEntity place(GameTestHelper test, Block block, int x) {
        var pos = test.absolutePos(new BlockPos(x, 6, 4));
        var level = test.getLevel();
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        return (HeartBlockEntity) level.getBlockEntity(pos);
    }

    private static List<String> pageIds(HeartSettingsMenu menu) {
        var tag = menu.snapshot().getList("AddonPages", Tag.TAG_STRING);
        var ids = new ArrayList<String>(tag.size());
        for (int i = 0; i < tag.size(); i++) ids.add(tag.getString(i));
        return ids;
    }

    private static boolean select(GameTestHelper test, HeartSettingsMenu menu, Player player, ResourceLocation page) {
        return action(test, menu, player, "addonPage", 0, page.toString());
    }

    private static boolean setting(GameTestHelper test, HeartSettingsMenu menu, Player player, ResourceLocation page,
                                   String key, double value) {
        return action(test, menu, player, "addonSetting", value, page + "|" + key);
    }

    private static boolean action(GameTestHelper test, HeartSettingsMenu menu, Player player, String key,
                                  double value, String text) {
        var decoded = roundTrip(test, new Action(menu.containerId, 0, NO_MODULE, "core", key, value, text));
        return menu.action(player, decoded.key(), decoded.value(), decoded.text());
    }

    private static Action roundTrip(GameTestHelper test, Action action) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess());
        try {
            Action.CODEC.encode(buffer, action);
            return Action.CODEC.decode(buffer);
        } finally {
            buffer.release();
        }
    }
}
