package rotp.addons.highwaystar.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.highwaystar.HighwayStarAddon;
import rotp.addons.highwaystar.ability.HighwayStarDrainAbility;

/** R775 review row 6: the drain feeds its user from the damage that went in, not from a hit the target refused. */
@GameTestHolder(HighwayStarAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HighwayStarDrainGameTests {
    private HighwayStarDrainGameTests() {}

    @GameTest(template = "empty", templateNamespace = HighwayStarAddon.MOD_ID, timeoutTicks = 20)
    public static void theDrainFeedsOnlyOnDamageThatWentIn(GameTestHelper helper) {
        FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "DrainUser"));
        user.getFoodData().setFoodLevel(10);
        Cow guarded = helper.spawnWithNoFreeWill(EntityType.COW, 1, 2, 1);
        Cow open = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 3);
        guarded.setInvulnerable(true);
        guarded.invulnerableTime = 15;
        HighwayStarDrainAbility.DrainAction.drainFlesh(guarded, user, null, 2.0F, false);
        helper.assertTrue(user.getFoodData().getFoodLevel() == 10 && guarded.getHealth() == guarded.getMaxHealth()
                        && guarded.invulnerableTime == 15,
                "A drain the target refused fed the user to " + user.getFoodData().getFoodLevel()
                        + " or cleared its hurt cooldown (" + guarded.invulnerableTime + ")");
        HighwayStarDrainAbility.DrainAction.drainFlesh(open, user, null, 2.0F, false);
        helper.assertTrue(open.getHealth() < open.getMaxHealth() && user.getFoodData().getFoodLevel() == 12
                        && open.invulnerableTime == 0,
                "A drain that went in did not feed the user: food " + user.getFoodData().getFoodLevel());
        helper.succeed();
    }
}
