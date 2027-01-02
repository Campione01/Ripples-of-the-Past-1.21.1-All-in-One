package rotp.addons.oasis.gametest;

import static rotp.addons.oasis.OasisAddon.MOD_ID;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.entity.SuitsInWorld;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

/** The suits a world knows of: nobody missing, nobody left, each by itself. */
@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class SuitsInWorldGameTests {
    private SuitsInWorldGameTests() {}

    @GameTest(template = "empty", batch = "oasis_suits_set", timeoutTicks = 60)
    public static void twoOfOneIdAreTwo(GameTestHelper helper) {
        SuitsInWorld suits = new SuitsInWorld();
        OasisControllerEntity first = controller(helper, 7);
        OasisControllerEntity second = controller(helper, 7);
        OasisControllerEntity third = controller(helper, 8);
        helper.assertTrue(suits.isEmpty() && suits.now().isEmpty(), "It is not empty at first");
        suits.add(first);
        suits.add(first);
        suits.add(second);
        suits.add(third);
        helper.assertTrue(are(suits.now(), first, second, third), "Joined twice, or out of order");
        // The one that leaves takes only itself, however late it does.
        suits.remove(first);
        helper.assertTrue(are(suits.now(), second, third), "It took the one of the same id along");
        suits.remove(first);
        helper.assertTrue(are(suits.now(), second, third), "Leaving twice took another");
        for (OasisControllerEntity suit : suits.now()) {
            suits.remove(suit);
        }
        helper.assertTrue(suits.isEmpty(), "Somebody is left");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "oasis_suits_world", timeoutTicks = 200)
    public static void aSuitComesAndGoesWithItsWearer(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        SuitsInWorld here = SuitsInWorld.of(s.level);
        SuitsInWorld there = SuitsInWorld.of(s.level.getServer().getLevel(Level.NETHER));
        OasisControllerEntity[] worn = new OasisControllerEntity[1];
        s.at(0, () -> {
            s.check(here.isEmpty(), "Another suit is still known here");
            s.user.summon();
        });
        s.at(3, () -> {
            worn[0] = s.user.stand();
            s.check(are(here.now(), worn[0]), "The suit is not known");
            s.check(here != there && there.isEmpty(), "It is known in another world");
            OasisAddon.OASIS.get().forceUnsummon(s.user.player, s.user.power());
        });
        s.at(6, () -> {
            s.check(here.isEmpty(), "The suit is taken off and still known");
            s.user.summon();
        });
        s.at(9, () -> {
            s.check(are(here.now(), s.user.stand()) && s.user.stand() != worn[0], "Put on again it is not known");
            helper.succeed();
        });
    }

    /** In the core's arms' mode a click would put the suit on for one blow, and take the wearer's own hands away with nothing in their place. */
    @GameTest(template = "empty", batch = "oasis_suits_arms", timeoutTicks = 200)
    public static void noArmsComeWithoutTheSuit(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        s.at(0, () -> {
            List<String> arms = s.user.power().getMoveset().abilities.values().stream()
                    .filter(move -> move instanceof StandEntityAbility own && own.armsForm(s.user.power(), s.user.player) != null)
                    .map(Ability::name).toList();
            s.check(arms.isEmpty(), "By the arms alone: " + arms);
            helper.succeed();
        });
    }

    private static OasisControllerEntity controller(GameTestHelper helper, int id) {
        OasisControllerEntity suit = OasisAddon.CONTROLLER.get().create(helper.getLevel());
        suit.setId(id);
        return suit;
    }

    // Not by equals, which knows ids alone.
    private static boolean are(List<OasisControllerEntity> suits, OasisControllerEntity... expected) {
        if (suits.size() != expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if (suits.get(i) != expected[i]) {
                return false;
            }
        }
        return true;
    }
}
