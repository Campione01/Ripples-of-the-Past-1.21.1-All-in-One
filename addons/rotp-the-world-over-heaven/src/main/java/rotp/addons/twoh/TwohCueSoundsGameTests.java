package rotp.addons.twoh;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohCueSoundsGameTests {
    private TwohCueSoundsGameTests() {}

    /** The offense, support and negate cues are sounds of their own: DIO's voice already speaks with the write. */
    @GameTest(template = "empty", batch = "twoh_cue_sounds")
    public static void categoryCuesAreOwnSoundsNotTheVoice(GameTestHelper helper) {
        JsonObject sounds;
        try (InputStream in = TheWorldOverHeavenAddon.class.getResourceAsStream("/assets/rotp_twoh/sounds.json")) {
            helper.assertTrue(in != null, "sounds.json is not on the class path");
            sounds = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Set<String> heard = new HashSet<>();
        for (String cue : List.of("twoh.overwrite_offense", "twoh.overwrite_support", "twoh.overwrite_negate")) {
            for (JsonElement sound : sounds.getAsJsonObject(cue).getAsJsonArray("sounds")) {
                String name = sound.isJsonPrimitive() ? sound.getAsString()
                        : sound.getAsJsonObject().get("name").getAsString();
                helper.assertFalse(name.contains("voice/"), cue + " plays a voice line: " + name);
                heard.add(name);
            }
        }
        helper.assertValueEqual(heard.size(), 3, "each category its own sound");
        helper.succeed();
    }
}
