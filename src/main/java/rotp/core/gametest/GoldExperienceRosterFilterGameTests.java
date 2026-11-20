package rotp.core.gametest;

import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoldExperienceRosterFilterGameTests {
    private static final String STAND_TURTLE = "jojo_ripples:coco_jumbo_turtle#stand";

    private GoldExperienceRosterFilterGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void geRosterRejectsAStandBearingCreature(GameTestHelper helper) {
        var level = helper.getLevel();
        var user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
        var subtype = GoldExperienceLifeforms.subtypeFromId(STAND_TURTLE).orElseThrow();
        var seen = subtype.create(level);
        try {
            var state = GoldExperienceLifeformState.get(user);
            state.learnLifeformsForEntity(seen, level);
            helper.assertTrue(!state.hasMetLifeform(STAND_TURTLE),
                    "The encounter admitted the Stand-bearing Coco Jumbo");
            helper.assertTrue(GoldExperienceLifeforms.createEntity(subtype, level, user) == null,
                    "Create accepted the Stand-bearing Coco Jumbo");
        }
        finally {
            seen.discard();
            user.discard();
        }
        helper.succeed();
    }
}
