package rotp.addons.twoh.client.overwrite;

import java.util.Arrays;
import java.util.stream.IntStream;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMaterialAreaRuntimeGameTests;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.core.powersystem.PowerClass;

/** The radii the World tab offers for a rule, against what the Saint's Corpse allows and the server takes. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldRadiusGameTests {
    private WorldRadiusGameTests() {}

    @GameTest(template = "empty", batch = "twoh_own_world_rules")
    public static void onlyRadiiThatAPartAllowsAreOffered(GameTestHelper helper) {
        var author = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(author).setStand(TheWorldOverHeavenAddon.TWOH.get());
        TwohMaterialAreaRuntimeGameTests.giveFullCorpse(author);
        int widest = TwohCorpseLimits.worldRuleLimits(author).maxRadius();
        helper.assertTrue(Arrays.stream(WorldModel.RADII).allMatch(radius -> radius <= widest),
                "The page offers a radius beyond the " + widest + " blocks of the whole corpse");
        helper.assertTrue(IntStream.rangeClosed(0, 256).allMatch(radius -> TwohWorldRules.validRadius(radius)
                        == Arrays.stream(WorldModel.RADII).anyMatch(offered -> offered == radius)),
                "The server must take exactly the radii the page offers");
        helper.succeed();
    }
}
