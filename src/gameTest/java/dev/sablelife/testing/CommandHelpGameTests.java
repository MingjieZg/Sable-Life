package dev.sablelife.testing;

import dev.sablelife.compat.photomancy.PhotomancyCompatibility;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSource;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.neoforge.gametest.*;

import java.util.ArrayList;

@GameTestHolder("sablelife_core_ui_tests") @PrefixGameTestTemplate(false)
public final class CommandHelpGameTests {
    @GameTest(template="combat",batch="command_help")
    public static void OrdinaryPlayersCanReadHelpButNotUseAdminCommands(GameTestHelper h) throws Exception {
        var source=h.getLevel().getServer().createCommandSourceStack().withLevel(h.getLevel()).withPermission(0);
        var dispatcher=source.getServer().getCommands().getDispatcher();
        h.assertTrue(dispatcher.execute("sablelife help",source)==1&&dispatcher.execute("sablelife",source)==1,"Public help unavailable");
        for(String cmd:java.util.List.of("sablelife wild export test","sablelife wild import test","sablelife inspect ~ ~ ~","sablelife damage ~ ~ ~ 1","sablelife blueprint spawn test false","sablelife cleanup scan all","sablelife_respawn cancel")) {
            boolean denied=false;try{dispatcher.execute(cmd,source);}catch(com.mojang.brigadier.exceptions.CommandSyntaxException expected){denied=true;}
            h.assertTrue(denied,"Admin command accessible without permission: "+cmd);
        }
        h.succeed();
    }
    @GameTest(template="combat",batch="command_optional")
    public static void CommandRegistrationAndHelpDoNotRequirePhotomancy(GameTestHelper h) throws Exception {
        var messages = new ArrayList<Component>();
        var output = new CommandSource() {
            @Override public void sendSystemMessage(Component message) { messages.add(message); }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        };
        var source=h.getLevel().getServer().createCommandSourceStack().withLevel(h.getLevel()).withPermission(2).withSource(output);
        var dispatcher=source.getServer().getCommands().getDispatcher();
        h.assertTrue(dispatcher.execute("sablelife help",source)==1,"Help failed");
        h.assertTrue(messages.getFirst().getStyle().isBold()
                && TextColor.fromLegacyFormat(ChatFormatting.GOLD).equals(messages.getFirst().getStyle().getColor()),
                "Help title should be bold gold");
        assertHelpRow(h, messages, "/sablelife help", "");
        assertHelpRow(h, messages, "/sablelife blueprint spawn", " <name> <true|false> [x y z]");
        assertHelpRow(h, messages, "/sablelife profile start", " [seconds]");
        assertHelpRow(h, messages, "/sablelife clipboard restore", " <owner UUID|legacy> <digest>");
        var parsed=dispatcher.parse("sablelife blueprint spawn ",source);
        dispatcher.getCompletionSuggestions(parsed).get();
        if(!PhotomancyCompatibility.available())h.assertTrue(dispatcher.execute("sablelife blueprint spawn nonexistent false",source)==0,"Missing optional API did not reject safely");
        h.succeed();
    }

    private static void assertHelpRow(GameTestHelper h, java.util.List<Component> messages, String syntax, String arguments) {
        var row = messages.stream().map(Component::getSiblings)
                .filter(parts -> !parts.isEmpty() && parts.getFirst().getString().equals(syntax))
                .findFirst().orElseThrow(() -> new AssertionError("Missing help row for " + syntax));
        h.assertTrue(TextColor.fromLegacyFormat(ChatFormatting.AQUA).equals(row.getFirst().getStyle().getColor()),
                "Command should be aqua: " + syntax);
        if (!arguments.isEmpty()) {
            h.assertTrue(row.get(1).getString().equals(arguments)
                    && TextColor.fromLegacyFormat(ChatFormatting.YELLOW).equals(row.get(1).getStyle().getColor()),
                    "Arguments should be yellow: " + syntax);
        }
        h.assertTrue(row.getLast().getContents() instanceof TranslatableContents
                && row.getLast().getStyle().getColor() == null, "Description should use default chat text color: " + syntax);
    }
}
