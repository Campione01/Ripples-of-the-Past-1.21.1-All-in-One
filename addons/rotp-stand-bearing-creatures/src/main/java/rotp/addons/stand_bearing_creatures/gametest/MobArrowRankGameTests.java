package rotp.addons.stand_bearing_creatures.gametest;

import java.util.Optional;

import com.electronwill.nightconfig.toml.TomlParser;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.event.MobPowerEvents;
import rotp.addons.stand_bearing_creatures.mechanics.virus.GenericMobStandGiver;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.stand.StandVirusMobGiverContext;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.standarrow.StandArrowItem;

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
        var arrow = MobPowerConfig.ARROW_AWAKENING_CHANCE;
        double wildBefore = wild.getAsDouble();
        double arrowBefore = arrow.getAsDouble();
        try {
            wild.set(0.5D);
            arrow.set(-1.0D);
            expectChance(helper, cow, 0, 0.005F);
            arrow.set(0.01D);
            expectChance(helper, cow, 0, 0.0001F);
            arrow.set(5.0D);
            expectChance(helper, cow, 0, 0.05F);
            cow.addTag("rotp_mwp.rare");
            expectChance(helper, cow, 0, 0.10F);
            cow.addTag("rotp_mwp.elite");
            expectChance(helper, cow, 0, 0.15F);
            boss.addTag("rotp_mwp.elite");
            expectChance(helper, boss, 0, 0.25F);
            expectChance(helper, boss, 3, 0.20F);
            wild.set(0.0D);
            expectChance(helper, cow, 0, 0.15F);
            arrow.set(95.0D);
            expectChance(helper, boss, 0, 1.0F);
        }
        finally {
            wild.set(wildBefore);
            arrow.set(arrowBefore);
            cow.discard();
            boss.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void wildHalfPercentRollsOnceOnFirstEligibleJoin(GameTestHelper helper) {
        var wild = MobPowerConfig.PERCENTAGE_CHANCE_TO_GETTING_A_STAND_FOR_MOB;
        var gate = MobPowerConfig.REQUIRE_STAND_ADVANCEMENT_TO_SPAWN_MOBS_WITH_POWERS;
        double before = wild.getAsDouble();
        boolean gated = gate.get();
        try (var pool = new MobStandPoolGameTests.PoolConfig()) {
            gate.set(false);
            // The first draws are 0.004997 and 0.005087, on opposite sides of 0.5%.
            wild.set(0.50D);
            expectJoin(helper, 5133L, true);
            expectJoin(helper, 5132L, false);
            wild.set(0.01D);
            expectJoin(helper, 5188L, true);
            wild.set(0.0D);
            expectJoin(helper, 5188L, false);
            wild.set(100.0D);
            expectJoin(helper, 0L, true);
        }
        finally {
            wild.set(before);
            gate.set(gated);
        }
        helper.succeed();
    }

    private static void expectJoin(GameTestHelper helper, long seed, boolean expected) {
        var mob = EntityType.PUFFERFISH.create(helper.getLevel());
        try {
            mob.getRandom().setSeed(seed);
            MobPowerEvents.onEntityJoin(new EntityJoinLevelEvent(mob, helper.getLevel()));
            helper.assertTrue(mob.getPersistentData().getBoolean(MobPowerUtil.PROCESSED_TAG)
                            && MobPowerUtil.hasStand(mob) == expected,
                    "Wrong wild Stand result for seed " + seed);
            if (!expected) {
                mob.getRandom().setSeed(5188L);
                MobPowerEvents.onEntityJoin(new EntityJoinLevelEvent(mob, helper.getLevel(), true));
                helper.assertFalse(MobPowerUtil.hasStand(mob), "The same mob rolled again");
            }
        }
        finally {
            mob.discard();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void integerChanceFilesKeepTheirPercentages(GameTestHelper helper) {
        var legacy = new TomlParser().parse("""
                [Settings]
                percentageChanceToGettingAStandForMob = 17
                arrowAwakeningChance = 63
                """);
        MobPowerConfig.SPEC.correct(legacy);
        var wild = MobPowerConfig.PERCENTAGE_CHANCE_TO_GETTING_A_STAND_FOR_MOB;
        var arrow = MobPowerConfig.ARROW_AWAKENING_CHANCE;
        helper.assertTrue(wild.getRaw(legacy, wild.getPath(), wild::getDefault) == 17.0D
                        && arrow.getRaw(legacy, arrow.getPath(), arrow::getDefault) == 63.0D,
                "Correcting old integer TOML changed the wild or Arrow chance");
        double wildBefore = wild.getAsDouble();
        double arrowBefore = arrow.getAsDouble();
        try {
            wild.set(0.505D);
            arrow.set(-1.0D);
            MobPowerConfig.SPEC.save();
            helper.assertTrue(wild.getAsDouble() == 0.51D && arrow.getAsDouble() == 0.51D,
                    "Reload must round to hundredths and copy the wild chance for -1");
        }
        finally {
            wild.set(wildBefore);
            arrow.set(arrowBefore);
            MobPowerConfig.SPEC.save();
        }
        helper.succeed();
    }

    // Half the size takes the virus twice as hard: of 17.8 health the strain takes 15 and leaves too much for the roll,
    // so the extra damage follows, which must not take the rest.
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void theExtraVirusDamageLeavesASmallMobItsRoll(GameTestHelper helper) {
        LivingEntity cow = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(cow != null, "Missing the small cow");
        try {
            cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
            cow.getAttribute(Attributes.SCALE).setBaseValue(0.5);
            cow.setHealth(17.8F);
            helper.assertTrue(StandArrowItem.onPiercedByArrow(cow, new ItemStack(ModItems.STAND_ARROW.get()),
                    helper.getLevel(), Optional.empty()), "The Arrow did not infect the cow");
            for (int tick = 0; tick < 10; tick++) {
                cow.getData(ModDataAttachmentTypes.DATA_EVENT_HELPER.get()).onTick();
            }
            helper.assertTrue(cow.isAlive() && cow.getHealth() < 2.5F && cow.hasEffect(ModStatusEffects.STAND_VIRUS),
                    "The small cow has " + cow.getHealth() + " health left before its roll");
        }
        finally {
            cow.discard();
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
