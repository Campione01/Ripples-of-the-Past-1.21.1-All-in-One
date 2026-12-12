package rotp.addons.sexpistols;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** The op-only /spdebug command answers in the player's language, never in fixed English. */
@GameTestHolder(SexPistolsIds.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SexPistolsDebugTextGameTests {
    private static final List<String> LOCALES = List.of("en_us", "zh_cn", "zh_tw");

    private SexPistolsDebugTextGameTests() {}

    @GameTest(templateNamespace = "rotp_addon_api_smoke", template = "empty", timeoutTicks = 20)
    public static void debugCommandFeedbackIsTranslated(GameTestHelper helper) {
        ServerPlayer player = mockPlayer(helper);
        List<Component> said = new ArrayList<>();
        CommandSource capture = new CommandSource() {
            @Override public void sendSystemMessage(Component message) { said.add(message); }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        };
        CommandSourceStack source = player.createCommandSourceStack().withSource(capture).withPermission(2);
        for (String command : List.of("spdebug clear_joyful", "spdebug status")) {
            player.server.getCommands().performPrefixedCommand(source, command);
        }
        helper.assertTrue(said.size() == 2, "both debug commands answer once: " + said);
        List<JsonObject> langs = LOCALES.stream().map(SexPistolsDebugTextGameTests::lang).toList();
        for (Component message : said) {
            List<String> keys = new ArrayList<>();
            collect(message, keys, helper);
            helper.assertTrue(!keys.isEmpty(), "message has a translation key: " + message.getString());
            for (String key : keys) {
                for (int i = 0; i < LOCALES.size(); i++) {
                    helper.assertTrue(langs.get(i).has(key), LOCALES.get(i) + " names " + key);
                }
            }
        }
        helper.succeed();
    }

    private static void collect(Component component, List<String> keys, GameTestHelper helper) {
        if (component.getContents() instanceof TranslatableContents translatable) {
            keys.add(translatable.getKey());
            for (Object argument : translatable.getArgs()) {
                if (argument instanceof Component nested) {
                    collect(nested, keys, helper);
                }
            }
        }
        else if (component.getContents() instanceof PlainTextContents plain) {
            helper.assertTrue(plain.text().chars().noneMatch(Character::isLetter),
                    "no fixed English in command feedback: " + plain.text());
        }
        component.getSiblings().forEach(sibling -> collect(sibling, keys, helper));
    }

    private static JsonObject lang(String locale) {
        Path path = ModList.get().getModFileById(SexPistolsIds.MOD_ID).getFile()
                .findResource("assets", SexPistolsIds.MOD_ID, "lang", locale + ".json");
        try {
            return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        catch (IOException e) {
            throw new IllegalStateException("Could not read " + locale, e);
        }
    }

    private static ServerPlayer mockPlayer(GameTestHelper helper) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), "spdebug-text");
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), profile,
                cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        helper.testInfo.addListener(new GameTestListener() {
            private void exit() {
                if (!player.hasDisconnected() && player.connection != null) {
                    player.connection.disconnect(Component.empty());
                }
            }
            @Override public void testStructureLoaded(GameTestInfo info) {}
            @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { exit(); }
            @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { exit(); }
            @Override public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) { exit(); }
        });
        return player;
    }
}
