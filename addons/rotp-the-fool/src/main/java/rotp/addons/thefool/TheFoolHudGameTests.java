package rotp.addons.thefool;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.thefool.client.SandHudLayout;

/**
 * R774 P-FOOL-01/03: when the sand HUD shows, how it counts the armor down, and the clone and shortage texts; R775: the
 * sand number follows the bar numbers setting.
 */
@GameTestHolder(TheFoolAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TheFoolHudGameTests {
    private static final List<String> LOCALES = List.of("en_us", "zh_cn", "zh_tw", "ru_ru");

    private TheFoolHudGameTests() {}

    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 20)
    public static void sandHudHidesInCreativeAndCountsStartedSeconds(GameTestHelper helper) {
        helper.assertTrue(SandHudLayout.shown(true, false) && !SandHudLayout.shown(true, true)
                        && !SandHudLayout.shown(false, false), "the sand HUD shows in Creative or to a non-owner");
        helper.assertTrue(!SandHudLayout.full(false) && SandHudLayout.full(true),
                "before the summon the HUD is not just the sand count and bar");
        for (Map.Entry<Integer, Integer> tick : Map.of(0, 0, 1, 1, 19, 1, 20, 1, 21, 2, 200, 10).entrySet()) {
            helper.assertTrue(SandHudLayout.seconds(tick.getKey()) == tick.getValue(),
                    tick.getKey() + " armor ticks show " + SandHudLayout.seconds(tick.getKey()) + " s");
        }
        helper.succeed();
    }

    // R775 owner rule (12-16): the sand line names its bar and then shows the core's number for it (BarReadout), which
    // follows the player's bar numbers setting; with the numbers off the name has the line alone
    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 20)
    public static void sandNumberFollowsTheBarNumbersSetting(GameTestHelper helper) {
        helper.assertTrue(SandHudLayout.nameFits(100, 20, 41) && SandHudLayout.nameFits(65, 20, 41)
                        && !SandHudLayout.nameFits(64, 20, 41),
                "the sand line names its bar only with room for the name, a gap and the widest number");
        helper.assertTrue(SandHudLayout.nameFits(20, 20, 0) && !SandHudLayout.nameFits(19, 20, 0),
                "with the bar numbers off the name does not keep the number's room");
        helper.assertTrue(SandHudLayout.numberX(4, 20) == 4 + 20 + SandHudLayout.NUMBER_GAP,
                "the number starts a gap after the name");
        String hud = "rotp/addons/thefool/client/TheFoolClient";
        String readout = "rotp/core/client/ui/hud_power/BarReadout";
        String motion = "rotp/core/client/ui/hud_power/BarMotion";
        Set<String> client = constants(helper, hud);
        helper.assertTrue(client.contains(readout + ".visibility()L" + readout + "$Visibility;")
                        && client.contains(readout + ".alpha(L" + readout + "$Visibility;ZI)I")
                        && client.contains(motion + ".stillTicks()I")
                        && client.stream().anyMatch(ref -> ref.startsWith(readout + ".render(")),
                "the sand number is not the core's BarReadout under the bar numbers setting");
        helper.assertTrue(client.contains("\"rotp_the_fool.hud.sand.name\"") && !client.contains("\"rotp_the_fool.hud.sand\""),
                "the sand line still prints the number inside its text");
        helper.assertTrue(client.contains(motion + ".tick(FZ)V")
                        && constants(helper, hud + "$GameEvents").contains(hud + ".tickSandNumber()V"),
                "the sand number's motion does not step on the client tick, so a full reservoir's number never fades");
        helper.succeed();
    }

    // R775 owner request: the sand within reach is always shown, as two rows where one line has no room
    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 20)
    public static void theSandWithinReachPartsIntoHeldOverNearby(GameTestHelper helper) {
        Map<String, List<String>> rows = Map.of("en_us", List.of("Held 128", "nearby 4096"),
                "zh_cn", List.of("持有 128", "附近 4096"), "zh_tw", List.of("持有 128", "附近 4096"),
                "ru_ru", List.of("С собой 128", "рядом 4096"));
        for (String locale : LOCALES) {
            List<String> parted = SandHudLayout.sourceRows(lang(locale).get("rotp_the_fool.hud.sources").getAsString(), 128, 4096);
            helper.assertTrue(parted.equals(rows.get(locale)), locale + " parts into " + parted);
        }
        helper.assertTrue(SandHudLayout.sourceRows("%s held, %s nearby", 1, 2).equals(List.of("1 held", "2 nearby"))
                        && SandHudLayout.sourceRows("Near %2$s / held %1$s", 1, 2).equals(List.of("Near 2", "held 1"))
                        && SandHudLayout.sourceRows("Held %s nearby %s", 1, 2).equals(List.of("Held 1", "nearby 2"))
                        && SandHudLayout.sourceRows("Sand", 1, 2).equals(List.of("Sand")),
                "another language's order or marks part wrongly");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 20)
    public static void cloneNamesAndShortagesReadPlainly(GameTestHelper helper) {
        for (String locale : LOCALES) {
            JsonObject lang = lang(locale);
            for (String clone : List.of("sand_clone_animal", "sand_clone_animal_attack", "sand_clone_player",
                    "sand_clone_player_attack")) {
                for (String prefix : List.of("action.rotp_the_fool.", "rotp_the_fool.ability.")) {
                    if (!lang.has(prefix + clone)) {
                        continue;
                    }
                    String name = lang.get(prefix + clone).getAsString();
                    helper.assertTrue(!name.contains(") (") && !name.contains("）（"),
                            locale + " " + prefix + clone + " stacks brackets: " + name);
                }
            }
            String shortage = "rotp_the_fool.message.not_enough_sand_for";
            helper.assertTrue(lang.has(shortage) && !lang.get(shortage).getAsString().isBlank(),
                    locale + " has no ability sand shortage line");
        }
        helper.assertTrue(lang("zh_tw").get("rotp_the_fool.message.not_enough_stamina").getAsString().contains("耐力"),
                "zh_tw calls stamina something other than the core does");
        helper.succeed();
    }

    // a class file's method and field references (owner.name+descriptor) and strings ("text"), read without loading
    // it: the client classes are not there to load on a server
    private static Set<String> constants(GameTestHelper helper, String className) {
        String path = className + ".class";
        InputStream raw = TheFoolHudGameTests.class.getResourceAsStream("/" + path);
        if (raw == null) {
            raw = TheFoolHudGameTests.class.getClassLoader().getResourceAsStream(path);
        }
        helper.assertTrue(raw != null, "Missing class file " + path);
        Set<String> found = new HashSet<>();
        try (DataInputStream in = new DataInputStream(raw)) {
            helper.assertTrue(in.readInt() == 0xCAFEBABE, path + " is not a class file");
            in.readInt();
            int count = in.readUnsignedShort();
            String[] utf = new String[count];
            int[] tag = new int[count];
            int[] a = new int[count];
            int[] b = new int[count];
            for (int i = 1; i < count; i++) {
                tag[i] = in.readUnsignedByte();
                switch (tag[i]) {
                    case 1 -> utf[i] = in.readUTF();
                    case 3, 4 -> in.readInt();
                    case 5, 6 -> {
                        in.readLong();
                        i++;
                    }
                    case 7, 8, 16, 19, 20 -> a[i] = in.readUnsignedShort();
                    case 9, 10, 11, 12, 17, 18 -> {
                        a[i] = in.readUnsignedShort();
                        b[i] = in.readUnsignedShort();
                    }
                    case 15 -> {
                        in.readUnsignedByte();
                        a[i] = in.readUnsignedShort();
                    }
                    default -> throw new IOException("Unknown constant tag " + tag[i] + " in " + path);
                }
            }
            for (int i = 1; i < count; i++) {
                if (tag[i] == 8) {
                    found.add("\"" + utf[a[i]] + "\"");
                }
                else if (tag[i] >= 9 && tag[i] <= 11) {
                    found.add(utf[a[a[i]]] + "." + utf[a[b[i]]] + utf[b[b[i]]]);
                }
            }
        }
        catch (IOException e) {
            throw new IllegalStateException("Could not read " + path, e);
        }
        return found;
    }

    private static JsonObject lang(String locale) {
        Path path = ModList.get().getModFileById(TheFoolAddon.MOD_ID).getFile()
                .findResource("assets", TheFoolAddon.MOD_ID, "lang", locale + ".json");
        try {
            return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        catch (IOException e) {
            throw new IllegalStateException("Could not read " + locale, e);
        }
    }
}
