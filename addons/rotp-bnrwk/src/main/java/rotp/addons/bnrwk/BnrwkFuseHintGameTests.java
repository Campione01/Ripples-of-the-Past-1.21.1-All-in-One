package rotp.addons.bnrwk;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.bnrwk.client.FuseHint;

/** A player with a clock pin on him is told how to hold its fuse, with his Use key, and then that he holds it. */
@GameTestHolder(BnrwkAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BnrwkFuseHintGameTests {
    private static final List<String> LOCALES = List.of("en_us", "zh_cn", "zh_tw", "ru_ru");

    private BnrwkFuseHintGameTests() {}

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 20)
    public static void anAttachedVictimIsToldHowToHoldTheFuse(GameTestHelper helper) {
        FuseHint.State none = FuseHint.State.NONE;
        FuseHint.State attached = FuseHint.state(true, false);
        FuseHint.State held = FuseHint.state(true, true);
        helper.assertTrue(FuseHint.state(false, false) == none && attached == FuseHint.State.ATTACHED
                && held == FuseHint.State.HELD, "states " + attached + " " + held);
        helper.assertTrue(FuseHint.show(none, attached, 0), "a pin that lands says how to hold it");
        helper.assertTrue(FuseHint.show(attached, held, 0), "holding the fuse is shown at once");
        helper.assertTrue(!FuseHint.show(attached, attached, 1), "the line is not sent again every tick");
        helper.assertTrue(FuseHint.show(attached, attached, FuseHint.REPEAT_TICKS),
                "the line is sent again before the action bar fades");
        helper.assertTrue(!FuseHint.show(attached, none, 100), "nothing is shown once the pin is gone");
        helper.assertTrue(FuseHint.ATTACHED_KEY.equals(FuseHint.key(attached))
                && FuseHint.HELD_KEY.equals(FuseHint.key(held)) && FuseHint.key(none) == null, "keys");
        for (String locale : LOCALES) {
            JsonObject lang = lang(locale);
            helper.assertTrue(lang.has(FuseHint.ATTACHED_KEY) && lang.get(FuseHint.ATTACHED_KEY).getAsString().contains("%s"),
                    locale + " has no fuse hint naming the Use key");
            helper.assertTrue(lang.has(FuseHint.HELD_KEY), locale + " has no held-fuse line");
        }
        helper.succeed();
    }

    private static JsonObject lang(String locale) {
        Path path = ModList.get().getModFileById(BnrwkAddon.MOD_ID).getFile()
                .findResource("assets", BnrwkAddon.MOD_ID, "lang", locale + ".json");
        try {
            return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        catch (IOException e) {
            throw new IllegalStateException("Could not read " + locale, e);
        }
    }
}
