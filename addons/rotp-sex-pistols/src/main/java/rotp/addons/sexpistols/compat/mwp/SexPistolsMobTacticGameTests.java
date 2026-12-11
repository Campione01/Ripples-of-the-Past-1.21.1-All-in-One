package rotp.addons.sexpistols.compat.mwp;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.sexpistols.SexPistolsCreatureKickGameTests.Fixture;
import rotp.addons.sexpistols.SexPistolsIds;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;

@GameTestHolder(SexPistolsIds.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SexPistolsMobTacticGameTests {
    @GameTest(template = "empty", templateNamespace = "rotp_addon_api_smoke", batch = "pistols_creature_selection")
    public static void tacticKicksOnlyTheNewestOwnArrowInFlight(GameTestHelper helper) {
        var tactic = installedTactic(helper);
        var scene = new Fixture(helper, EntityType.SKELETON);
        try {
            var older = scene.arrow(scene.owner, 9, 3, 0);
            var earlierId = scene.arrow(scene.owner, 2, 2, 0);
            var newest = scene.arrow(scene.owner, 2, 2, 0);
            var foreign = scene.arrow(scene.target, 0, 3, 0);
            var grounded = scene.arrow(scene.owner, 0, 4, 0);
            grounded.inGround = true;
            var stationary = scene.arrow(scene.owner, 0, 3, 1);
            stationary.setDeltaMovement(Vec3.ZERO);
            var outOfRange = scene.arrow(scene.owner, 0, 12, 12);
            helper.assertTrue(helper.getLevel().getEntitiesOfClass(AbstractArrow.class, scene.owner.getBoundingBox().inflate(16))
                    .contains(outOfRange), "Fixture out-of-range arrow must be within the query box");
            var fight = new MobStandTacticContext(scene.owner, scene.target, scene.power, true);
            helper.assertTrue(!tactic.think(new MobStandTacticContext(scene.owner, scene.target, scene.power, false))
                    && !tactic.think(new MobStandTacticContext(scene.owner, null, scene.power, true)),
                    "The tactic acted without combat and a target");
            helper.assertTrue(tactic.think(fight) && newest.getDeltaMovement().x > 1.0D,
                    "The tactic did not choose its newest in-range arrow in flight");
            helper.assertTrue(!tactic.think(fight), "The tactic kicked another shot while its newest arrow was still in flight");
            for (var skipped : List.of(older, earlierId, foreign, grounded, outOfRange)) {
                helper.assertTrue(skipped.getDeltaMovement().equals(Fixture.INITIAL_MOTION), "A skipped arrow was redirected");
            }
            helper.assertTrue(stationary.getDeltaMovement().equals(Vec3.ZERO), "A stationary arrow was redirected");
        }
        finally {
            scene.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "rotp_addon_api_smoke", batch = "pistols_creature_shooters")
    public static void meleeHolderNeedsABowOrCrossbow(GameTestHelper helper) {
        var tactic = installedTactic(helper);
        var scene = new Fixture(helper, EntityType.HUSK);
        try {
            var fight = new MobStandTacticContext(scene.owner, scene.target, scene.power, true);
            var arrow = scene.arrow(scene.owner, 0, 2, 0);
            helper.assertTrue(!tactic.think(fight) && arrow.getDeltaMovement().equals(Fixture.INITIAL_MOTION),
                    "A melee-only creature redirected an arrow");
            scene.owner.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
            helper.assertTrue(tactic.think(fight) && arrow.getDeltaMovement().x > 1.0D, "A mob holding a bow could not kick its arrow");
            arrow.discard();
            var bolt = scene.arrow(scene.owner, 0, 2, 0);
            scene.owner.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
            helper.assertTrue(tactic.think(fight) && bolt.getDeltaMovement().x > 1.0D, "A mob holding a crossbow could not kick its bolt");
        }
        finally {
            scene.close();
        }
        helper.succeed();
    }

    private static MobStandTactic installedTactic(GameTestHelper helper) {
        helper.assertTrue(ModList.get().isLoaded("rotp_mwp"), "MWP game-test runtime is missing");
        var tactic = MobStandTactics.forStand(SexPistolsIds.id(SexPistolsIds.SEX_PISTOLS_PATH));
        helper.assertTrue(tactic != null, "Sex Pistols did not register its tactic");
        return tactic;
    }
}
