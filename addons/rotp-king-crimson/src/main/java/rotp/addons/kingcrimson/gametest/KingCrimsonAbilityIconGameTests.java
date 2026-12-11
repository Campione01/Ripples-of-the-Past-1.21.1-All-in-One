package rotp.addons.kingcrimson.gametest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.state.KingCrimsonReflexErase;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;

/**
 * UF4-CK-D05: the skills screen showed the missing texture for the two passive erases. An ability's icon is looked up
 * in the skin, then in King Crimson's default skin, then in the add-on's own textures/ability (AbilityIconSprites), so
 * each of King Crimson's own abilities needs one in either of the last two for every skin to show it. The two passive
 * erases' icons are drawn on each skin's own Time Erase icon (the review of 2026-12-09): every skin has its own copies
 * of them, the default skin's being those in textures/ability, or a skin shows the default skin's colours.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonAbilityIconGameTests {
    private static final String DEFAULT_SKIN = "kingcrimson";
    private static final String SKINS = "assets/" + KingCrimsonAddon.MOD_ID + "/stand_skins";
    private static final String SKIN_ICONS = "/assets/" + KingCrimsonAddon.MOD_ID + "/textures/ability/";
    private static final String DEFAULT_SKIN_ICONS = SKINS + "/" + DEFAULT_SKIN + SKIN_ICONS;
    private static final String SHARED_ICONS = "assets/" + KingCrimsonAddon.MOD_ID + "/textures/ability/";
    // King Crimson's default skin and skina to skino
    private static final int SKIN_COUNT = 16;

    private KingCrimsonAbilityIconGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "kc_ability_icons")
    public static void everyAbilityOfKingCrimsonHasAnIconInEverySkin(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(4, 4);
        ServerPlayer user = fixture.player("kc-icons", 1.5D, 2.0D, 1.5D);
        StandPower power = fixture.kingCrimson(user, 4);
        helper.runAfterDelay(1, () -> fixture.guarded(() -> {
            List<String> checked = new ArrayList<>();
            List<String> missing = new ArrayList<>();
            for (Ability ability : power.getMoveset().abilities.values()) {
                String name = ability.getBaseSpriteId().getPath();
                if (name.startsWith("kingcrimson_")) {
                    checked.add(name);
                    if (!hasFile(DEFAULT_SKIN_ICONS + name + ".png") && !hasFile(SHARED_ICONS + name + ".png")) {
                        missing.add(name);
                    }
                }
            }
            helper.assertTrue(checked.contains(KingCrimsonReflexErase.REFLEX)
                            && checked.contains(KingCrimsonReflexErase.LAST_CHANCE),
                    "Setup: the passive erases are not among the abilities checked: " + checked);
            helper.assertTrue(missing.isEmpty(), "No icon for " + missing + " of " + checked);
            List<String> skins = skins();
            helper.assertTrue(skins.size() == SKIN_COUNT && skins.contains(DEFAULT_SKIN),
                    "Setup: King Crimson's " + SKIN_COUNT + " skins were not found: " + skins);
            // by passive, the skins without their own copy: short enough for the failure's book with every one missing
            List<String> notOwn = new ArrayList<>();
            int count = 0;
            for (String passive : List.of(KingCrimsonReflexErase.REFLEX, KingCrimsonReflexErase.LAST_CHANCE)) {
                List<String> without = new ArrayList<>();
                for (String skin : skins) {
                    if (!hasFile(SKINS + "/" + skin + SKIN_ICONS + passive + ".png")
                            && !(skin.equals(DEFAULT_SKIN) && hasFile(SHARED_ICONS + passive + ".png"))) {
                        without.add(skin);
                    }
                }
                count += without.size();
                if (!without.isEmpty()) {
                    notOwn.add(passive + " in " + without);
                }
            }
            helper.assertTrue(notOwn.isEmpty(), "No copy of a skin's own for " + count + " of " + 2 * skins.size()
                    + " passive icons: " + String.join("; ", notOwn));
            fixture.succeed();
        }));
    }

    private static boolean hasFile(String path) {
        return Files.isRegularFile(ModList.get().getModFileById(KingCrimsonAddon.MOD_ID).getFile().findResource(path));
    }

    private static List<String> skins() {
        Path root = ModList.get().getModFileById(KingCrimsonAddon.MOD_ID).getFile().findResource(SKINS);
        try (var entries = Files.list(root)) {
            return entries.filter(Files::isDirectory).map(dir -> dir.getFileName().toString().replace("/", "")).sorted()
                    .toList();
        }
        catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
