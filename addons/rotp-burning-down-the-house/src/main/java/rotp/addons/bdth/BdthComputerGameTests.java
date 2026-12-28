package rotp.addons.bdth;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.bdth.client.GhostTerminal;
import rotp.addons.bdth.computer.GhostComputerService;
import rotp.addons.bdth.ghost.GhostObjectType;
import rotp.core.api.world.DimensionNames;

/**
 * R774 P-BDTH-02/03: the ghost computer keeps a scrollback and the commands typed before, keeps to the server's pace,
 * takes the player's own words for commands and structures, and the ghost items' hints read on the tooltip.
 */
@GameTestHolder(BdthAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BdthComputerGameTests {
    private static final String KEY = "computer.burningdownthehouse.";
    private static final List<String> COMMANDS = List.of("players", "ghosts", "time", "stand", "structure", "help");

    private BdthComputerGameTests() {}

    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID, timeoutTicks = 20)
    public static void terminalKeepsScrollbackHistoryAndPace(GameTestHelper helper) {
        GhostTerminal<String> terminal = new GhostTerminal<>();
        for (int i = 0; i < 250; i++) {
            terminal.add("line " + i);
        }
        helper.assertTrue(terminal.lines().size() >= 100 && terminal.lines().get(terminal.lines().size() - 1).equals("line 249"),
                "the terminal keeps only " + terminal.lines().size() + " lines to scroll back through");
        terminal.remember("players");
        terminal.remember("time");
        helper.assertTrue(terminal.older("gho").equals("time") && terminal.older("time").equals("players")
                        && terminal.newer("players").equals("time") && terminal.newer("time").equals("gho"),
                "Up and Down do not walk the typed commands back to the line being typed");
        helper.assertTrue(terminal.maySend(0L), "the first query waits");
        terminal.sent(1_000L);
        helper.assertTrue(!terminal.maySend(1_100L) && terminal.maySend(1_000L + GhostTerminal.MIN_INTERVAL_MILLIS)
                        && GhostTerminal.MIN_INTERVAL_MILLIS >= GhostComputerService.QUERY_INTERVAL_TICKS * 50L,
                "the terminal sends faster than the server answers, and the answer is lost");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID, timeoutTicks = 20)
    public static void typedWordsInEachLanguageReachTheProtocol(GameTestHelper helper) {
        List<Component> unknown = GhostComputerService.answer(FakePlayerFactory.getMinecraft(helper.getLevel()), "structure nosuch");
        helper.assertTrue(!unknown.isEmpty() && unknown.get(0).getContents() instanceof TranslatableContents contents
                        && String.join(", ", GhostTerminal.STRUCTURES).equals(contents.getArgs()[0]),
                "the screen's structures are not the ones the server searches for: " + unknown);
        for (String locale : List.of("en_us", "zh_cn", "zh_tw", "ru_ru")) {
            JsonObject lang = lang(locale);
            Map<String, String> commands = new HashMap<>();
            Map<String, String> structures = new HashMap<>();
            Set<String> names = new HashSet<>();
            for (String command : COMMANDS) {
                String label = text(helper, lang, locale, KEY + "command." + command);
                commands.put(label.toLowerCase(Locale.ROOT), command);
            }
            for (String structure : GhostTerminal.STRUCTURES) {
                String name = text(helper, lang, locale, KEY + "structure." + structure);
                helper.assertTrue(names.add(name), locale + " names two structures " + name);
                structures.put(name.toLowerCase(Locale.ROOT), structure);
            }
            String structureWord = text(helper, lang, locale, KEY + "command.structure");
            String village = text(helper, lang, locale, KEY + "structure.village");
            List<String> wrong = new ArrayList<>();
            check(wrong, GhostTerminal.toProtocol(structureWord + " " + village, commands, structures), "structure village");
            check(wrong, GhostTerminal.toProtocol(text(helper, lang, locale, KEY + "structure.fortress"), commands, structures),
                    "structure fortress");
            check(wrong, GhostTerminal.toProtocol(text(helper, lang, locale, KEY + "command.players"), commands, structures),
                    "players");
            check(wrong, GhostTerminal.toProtocol(text(helper, lang, locale, KEY + "command.stand") + " Alex", commands,
                    structures), "stand Alex");
            check(wrong, GhostTerminal.toProtocol("structure village", commands, structures), "structure village");
            helper.assertTrue(wrong.isEmpty(), locale + " typed words do not reach the protocol: " + wrong);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID, timeoutTicks = 20)
    public static void playersAnswerNamesTheirDimension(GameTestHelper helper) {
        String mod = ModList.get().getModContainerById(BdthAddon.MOD_ID).orElseThrow().getModInfo().getDisplayName();
        for (Map.Entry<ResourceLocation, String> place : Map.of(
                Level.OVERWORLD.location(), "Overworld",
                Level.NETHER.location(), "The Nether",
                Level.END.location(), "The End",
                BdthAddon.GHOST_ROOM.location(), "Ghost Room",
                ResourceLocation.withDefaultNamespace("deep_place"), "Minecraft Deep Place",
                ResourceLocation.fromNamespaceAndPath("nosuchmod", "lab_one"), "Nosuchmod Lab One",
                BdthAddon.id("spare_room"), mod + " Spare Room").entrySet()) {
            String shown = GhostComputerService.playerLine("Alex", place.getKey()).getString();
            helper.assertTrue(shown.equals("Alex - " + place.getValue()),
                    "The players answer reads " + shown + " for " + place.getKey());
        }
        for (String locale : List.of("en_us", "zh_cn", "zh_tw", "ru_ru")) {
            text(helper, lang(locale), locale, DimensionNames.key(BdthAddon.GHOST_ROOM.location()));
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID, timeoutTicks = 20)
    public static void ghostItemHintsReadOnTheTooltip(GameTestHelper helper) {
        for (GhostObjectType type : List.of(GhostObjectType.COMPUTER, GhostObjectType.BOOK, GhostObjectType.PISTOL,
                GhostObjectType.CHOCOLATE)) {
            List<Component> tooltip = new ArrayList<>();
            ItemStack stack = new ItemStack(BdthAddon.ghostItem(type));
            stack.getItem().appendHoverText(stack, Item.TooltipContext.EMPTY, tooltip, TooltipFlag.NORMAL);
            Component hint = tooltip.get(tooltip.size() - 1);
            helper.assertTrue(TextColor.fromLegacyFormat(ChatFormatting.GRAY).equals(hint.getStyle().getColor()),
                    type + "'s hint is drawn in " + hint.getStyle().getColor() + ", too dark on the tooltip");
        }
        helper.succeed();
    }

    private static void check(List<String> wrong, String got, String expected) {
        if (!got.equals(expected)) {
            wrong.add(got + " (expected " + expected + ")");
        }
    }

    private static String text(GameTestHelper helper, JsonObject lang, String locale, String key) {
        helper.assertTrue(lang.has(key) && !lang.get(key).getAsString().isBlank(), locale + " lacks " + key);
        return lang.get(key).getAsString();
    }

    private static JsonObject lang(String locale) {
        Path path = ModList.get().getModFileById(BdthAddon.MOD_ID).getFile()
                .findResource("assets", BdthAddon.MOD_ID, "lang", locale + ".json");
        try {
            return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        catch (IOException e) {
            throw new IllegalStateException("Could not read " + locale, e);
        }
    }
}
