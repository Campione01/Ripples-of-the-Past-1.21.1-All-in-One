package rotp.addons.gratefuldead.gametest;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.gratefuldead.GratefulDeadAddon;
import rotp.addons.gratefuldead.ability.AgingAbility;

@GameTestHolder(GratefulDeadAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GratefulDeadAnimationGameTests {
    private GratefulDeadAnimationGameTests() {}

    @GameTest(template = "empty")
    public static void registeredSpeedMatchesNextAlbum(GameTestHelper helper) {
        helper.assertTrue(GratefulDeadAddon.THE_GRATEFUL_DEAD.get().getStandStats().speed() == 8.0D,
                "Grateful Dead must have speed 8");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void touchAndAuraPoseTheStandFromTheUsersActionSlot(GameTestHelper helper) {
        var moves = GratefulDeadAddon.THE_GRATEFUL_DEAD.get().getBaseMoveset();
        for (String name : List.of(GratefulDeadAddon.AGING_TOUCH, GratefulDeadAddon.AGING_AURA,
                GratefulDeadAddon.AGING_SELF, GratefulDeadAddon.REMOVE_AGING,
                GratefulDeadAddon.REMOVE_SELF_AGING, GratefulDeadAddon.REMOVE_ALL_AGING)) {
            AgingAbility ability = (AgingAbility) moves.getAbility(name);
            var action = ability.initActionOnAbilityUse(helper.getLevel(), null, null, null);
            boolean poses = name.equals(GratefulDeadAddon.AGING_TOUCH) || name.equals(GratefulDeadAddon.AGING_AURA);
            var clip = action.getEntityAnim();
            helper.assertTrue(action.posesItsStand() == poses
                            && (poses ? clip != null && "aging".equals(clip.name()) && !clip.isIdle() : clip == null),
                    name + " has the wrong Stand pose or clip");
        }
        helper.succeed();
    }
}
