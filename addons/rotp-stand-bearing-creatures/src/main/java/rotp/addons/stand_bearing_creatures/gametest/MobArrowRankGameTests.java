package rotp.addons.stand_bearing_creatures.gametest;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.mechanics.virus.GenericMobStandGiver;
import rotp.core.api.stand.StandVirusMobGiverContext;

@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobArrowRankGameTests {
    private MobArrowRankGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void arrowRanksUseTheHighestBonusAndAnIndependentBase(GameTestHelper helper) {
        var level = helper.getLevel();
        LivingEntity cow = EntityType.COW.create(level);
        LivingEntity boss = EntityType.WARDEN.create(level);
        helper.assertTrue(cow != null && boss != null, "Missing Arrow rank fixtures");
        var wild = MobPowerConfig.PERCENTAGE_CHANCE_TO_GETTING_A_STAND_FOR_MOB;
        ModConfigSpec.IntValue arrow =
                MobPowerConfig.SPEC.getValues().get(List.of("Settings", "arrowAwakeningChance"));
        int wildBefore = wild.get();
        int arrowBefore = arrow != null ? arrow.get() : 5;
        try {
            wild.set(5);
            if (arrow != null) {
                arrow.set(5);
            }
            expectChance(helper, cow, 0, 0.05F);
            cow.addTag("rotp_mwp.rare");
            expectChance(helper, cow, 0, 0.10F);
            cow.addTag("rotp_mwp.elite");
            expectChance(helper, cow, 0, 0.15F);
            boss.addTag("rotp_mwp.elite");
            expectChance(helper, boss, 0, 0.25F);
            expectChance(helper, boss, 3, 0.20F);
            wild.set(0);
            expectChance(helper, cow, 0, 0.15F);
            helper.assertTrue(arrow != null, "The Arrow base must be separately configurable");
            arrow.set(95);
            expectChance(helper, boss, 0, 1.0F);
        }
        finally {
            wild.set(wildBefore);
            if (arrow != null) {
                arrow.set(arrowBefore);
            }
            cow.discard();
            boss.discard();
        }
        helper.succeed();
    }

    private static void expectChance(GameTestHelper helper, LivingEntity target, int amplifier, float expected) {
        float chance = new GenericMobStandGiver().survivalChance(new StandVirusMobGiverContext(
                MobsWithPowersAddon.id("generic_mobs"), target, ItemStack.EMPTY, null, amplifier, 0.0F));
        helper.assertTrue(Math.abs(chance - expected) < 1.0E-6F,
                target.getType() + " Arrow awakening chance was " + chance + ", expected " + expected);
    }
}
