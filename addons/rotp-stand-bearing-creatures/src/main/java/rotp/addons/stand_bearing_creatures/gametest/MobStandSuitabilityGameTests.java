package rotp.addons.stand_bearing_creatures.gametest;

import java.util.ArrayList;
import java.util.List;

import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Spider;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.api.MobStandRollAdjusters;
import rotp.addons.stand_bearing_creatures.api.MobStandRollQuery;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;

/**
 * The suits check of a creature Stand adapter (R773 STANDPOOL): a random roll draws only among the Stands the creature's
 * body suits, as a spider must not get Khnum, whose disguise needs a villager-like body. A test adapter for Crazy Diamond
 * refuses spiders; Gold Experience is the one other Stand left in the pool where a draw is counted.
 */
@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobStandSuitabilityGameTests {
    private static final ResourceLocation CRAZY_DIAMOND = ResourceLocation.fromNamespaceAndPath("jojo_ripples",
            "crazy_diamond");
    private static final ResourceLocation OWNER = ResourceLocation.fromNamespaceAndPath("rotp_mwp_test", "suits");

    private MobStandSuitabilityGameTests() {}

    private static final class NoSpiders implements MobStandTactic {
        @Override
        public boolean think(MobStandTacticContext context) {
            return false;
        }

        @Override
        public boolean suits(LivingEntity creature) {
            return !(creature instanceof Spider);
        }
    }

    private static Mob create(GameTestHelper helper, EntityType<? extends Mob> type) {
        Mob mob = type.create(helper.getLevel());
        helper.assertTrue(mob != null, "Setup: no " + type);
        return mob;
    }

    /** Every Stand of the default pool but these goes to blockedStandsForMobs. */
    private static void onlyInPool(StandType... kept) {
        List<String> keep = new ArrayList<>();
        for (StandType stand : kept) {
            keep.add(stand.getId().toString());
        }
        MobPowerConfig.BLOCKED_STANDS_FOR_MOBS.set(MobPowerUtil.randomStandPool().stream()
                .map(stand -> stand.getId().toString())
                .filter(id -> !keep.contains(id))
                .toList());
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_suits")
    public static void aStandTheBodyDoesNotSuitIsNeverDrawn(GameTestHelper helper) {
        Mob spider = create(helper, EntityType.SPIDER);
        Mob zombie = create(helper, EntityType.ZOMBIE);
        StandType crazyDiamond = ModStands.CRAZY_DIAMOND.get();
        StandType goldExperience = ModStands.GOLD_EXPERIENCE.get();
        MobStandTactic adapter = new NoSpiders();
        try (MobStandPoolGameTests.PoolConfig config = new MobStandPoolGameTests.PoolConfig()) {
            helper.assertTrue(MobStandTactics.register(CRAZY_DIAMOND, adapter), "Setup: Crazy Diamond had a tactic");
            onlyInPool(crazyDiamond, goldExperience);
            helper.assertTrue(MobPowerUtil.randomStandPool(zombie, MobStandSource.SPAWN)
                            .equals(MobPowerUtil.randomStandPool(zombie.getServer(), MobStandSource.SPAWN))
                            && MobPowerUtil.randomStandPool(zombie, MobStandSource.SPAWN).contains(crazyDiamond),
                    "A body the adapter suits lost Stands from its pool");
            helper.assertTrue(MobPowerUtil.randomStandPool(spider, MobStandSource.SPAWN).equals(List.of(goldExperience)),
                    "The spider's pool is not Gold Experience alone: "
                            + MobStandPoolGameTests.ids(MobPowerUtil.randomStandPool(spider, MobStandSource.SPAWN)));
            for (int roll = 0; roll < 40; roll++) {
                StandType drawn = MobPowerUtil.randomStand(spider, MobStandSource.SPAWN);
                helper.assertTrue(drawn == goldExperience, "A spider rolled " + drawn + ", not Gold Experience");
            }
        }
        finally {
            MobStandTactics.unregister(CRAZY_DIAMOND, adapter);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_suits")
    public static void withNoSuitableStandTheRollFallsBackAsFromAnEmptyPool(GameTestHelper helper) {
        Mob spider = create(helper, EntityType.SPIDER);
        Mob zombie = create(helper, EntityType.ZOMBIE);
        StandType crazyDiamond = ModStands.CRAZY_DIAMOND.get();
        MobStandTactic adapter = new NoSpiders();
        List<MobStandRollQuery> asked = new ArrayList<>();
        try (MobStandPoolGameTests.PoolConfig config = new MobStandPoolGameTests.PoolConfig()) {
            helper.assertTrue(MobStandTactics.register(CRAZY_DIAMOND, adapter), "Setup: Crazy Diamond had a tactic");
            onlyInPool(crazyDiamond);
            helper.assertTrue(MobPowerUtil.randomStand(zombie, MobStandSource.SPAWN) == crazyDiamond,
                    "Setup: a zombie with Crazy Diamond alone in the pool did not roll it");
            MobStandRollAdjusters.register(OWNER, query -> {
                asked.add(query);
                return null;
            });
            StandType drawn = MobPowerUtil.randomStand(spider, MobStandSource.SPAWN);
            helper.assertTrue(drawn == null, "A spider with no suitable Stand rolled " + drawn);
            helper.assertTrue(asked.size() == 1 && asked.get(0).rolled() == null && asked.get(0).mob() == spider,
                    "The adjusters were not asked once with the empty roll, as after an empty pool");
        }
        finally {
            MobStandTactics.unregister(CRAZY_DIAMOND, adapter);
            MobStandRollAdjusters.unregister(OWNER);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_suits")
    public static void aSuitsCheckThatThrowsKeepsTheStand(GameTestHelper helper) {
        Mob spider = create(helper, EntityType.SPIDER);
        StandType crazyDiamond = ModStands.CRAZY_DIAMOND.get();
        MobStandTactic adapter = new MobStandTactic() {
            @Override
            public boolean think(MobStandTacticContext context) {
                return false;
            }

            @Override
            public boolean suits(LivingEntity creature) {
                throw new IllegalStateException("a test suits check that fails");
            }
        };
        try (MobStandPoolGameTests.PoolConfig config = new MobStandPoolGameTests.PoolConfig()) {
            helper.assertTrue(MobStandTactics.register(CRAZY_DIAMOND, adapter), "Setup: Crazy Diamond had a tactic");
            helper.assertTrue(MobPowerUtil.randomStandPool(spider, MobStandSource.SPAWN).contains(crazyDiamond),
                    "A failing suits check took Crazy Diamond out of the roll");
        }
        finally {
            MobStandTactics.unregister(CRAZY_DIAMOND, adapter);
        }
        helper.succeed();
    }
}
