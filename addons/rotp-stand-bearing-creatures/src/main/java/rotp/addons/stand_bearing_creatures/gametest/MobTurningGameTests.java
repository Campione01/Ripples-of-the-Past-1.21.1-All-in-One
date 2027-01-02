package rotp.addons.stand_bearing_creatures.gametest;

import java.util.List;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;

/** A creature that turns into another kind goes on with its Stand, next to the roll of its new body. */
@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobTurningGameTests {
    private static final String BATCH = "mwp_turning";
    /** A roll gives 0 to 3. */
    private static final int LEVEL_NO_ROLL_GIVES = 4;

    private MobTurningGameTests() {}

    // The game makes the piglin, tells of the turn and only then lets it into the level, where creatures are rolled.
    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aStruckPigBringsItsStandAndIsNotRolledAgain(GameTestHelper helper) {
        StandType stand = ModStands.CRAZY_DIAMOND.get();
        try (EveryRollGives config = new EveryRollGives(stand)) {
            Pig pig = helper.spawn(EntityType.PIG, new BlockPos(1, 2, 1));
            helper.assertTrue(has(pig, stand), "Setup: the pig rolled no Stand");
            StandPower.get(pig).setResolveLevel(LEVEL_NO_ROLL_GIVES);
            pig.thunderHit(helper.getLevel(), EntityType.LIGHTNING_BOLT.create(helper.getLevel()));
            List<ZombifiedPiglin> piglins = helper.getLevel().getEntitiesOfClass(ZombifiedPiglin.class,
                    pig.getBoundingBox().inflate(1.0));
            helper.assertTrue(pig.isRemoved() && piglins.size() == 1, "Setup: the pig became " + piglins);
            ZombifiedPiglin piglin = piglins.getFirst();
            helper.assertTrue(has(piglin, stand) && StandPower.get(piglin).getResolveLevel() == LEVEL_NO_ROLL_GIVES,
                    "The piglin's Stand is not as grown as the pig's: " + StandPower.get(piglin).getResolveLevel());
            helper.assertTrue(!MobPowerUtil.hasStand(pig), "The pig has kept its Stand");
            piglin.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aNewBodyThatRolledAStandKeepsThatOne(GameTestHelper helper) {
        StandType rolled = ModStands.CRAZY_DIAMOND.get();
        try (EveryRollGives config = new EveryRollGives(rolled)) {
            Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(1, 2, 1));
            helper.assertTrue(StandPowerTransitions.replace(StandPower.get(zombie), rolled.getId(),
                    new StandInstance(ModStands.STAR_PLATINUM.get())).applied(), "Setup: the zombie has not the other Stand");
            StandPower.get(zombie).setResolveLevel(LEVEL_NO_ROLL_GIVES);
            Drowned drowned = zombie.convertTo(EntityType.DROWNED, true);
            helper.assertTrue(has(drowned, rolled) && StandPower.get(drowned).getResolveLevel() < LEVEL_NO_ROLL_GIVES,
                    "The drowned has another Stand than the one it rolled");
            drowned.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aKindTheServerKeepsFromStandsGetsNoneByTurning(GameTestHelper helper) {
        StandType stand = ModStands.CRAZY_DIAMOND.get();
        try (EveryRollGives config = new EveryRollGives(stand)) {
            MobPowerConfig.USE_ENTITY_WHITELIST.set(false);
            MobPowerConfig.ENTITY_LIST.set(List.of(EntityType.getKey(EntityType.DROWNED).toString()));
            Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(1, 2, 1));
            helper.assertTrue(has(zombie, stand), "Setup: the zombie rolled no Stand");
            Drowned drowned = zombie.convertTo(EntityType.DROWNED, true);
            helper.assertTrue(drowned.isAddedToLevel() && !MobPowerUtil.hasStand(drowned),
                    "A kind on the server's list has a Stand by turning");
            drowned.discard();
        }
        helper.succeed();
    }

    private static boolean has(LivingEntity entity, StandType stand) {
        StandPower power = StandPower.get(entity);
        return power != null && power.getPowerType() == stand;
    }

    /** Each creature that joins rolls this Stand. The settings are changed in memory only, and put back. */
    private static final class EveryRollGives implements AutoCloseable {
        private final MobStandPoolGameTests.PoolConfig pool = new MobStandPoolGameTests.PoolConfig();
        private final double chance = MobPowerConfig.PERCENTAGE_CHANCE_TO_GETTING_A_STAND_FOR_MOB.get();
        private final boolean gate = MobPowerConfig.REQUIRE_STAND_ADVANCEMENT_TO_SPAWN_MOBS_WITH_POWERS.get();
        private final boolean whitelist = MobPowerConfig.USE_ENTITY_WHITELIST.get();
        private final List<? extends String> kinds = MobPowerConfig.ENTITY_LIST.get();

        EveryRollGives(StandType stand) {
            MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.set(List.of(stand.getId().toString()));
            MobPowerConfig.PERCENTAGE_CHANCE_TO_GETTING_A_STAND_FOR_MOB.set(100.0D);
            MobPowerConfig.REQUIRE_STAND_ADVANCEMENT_TO_SPAWN_MOBS_WITH_POWERS.set(false);
        }

        @Override
        public void close() {
            MobPowerConfig.PERCENTAGE_CHANCE_TO_GETTING_A_STAND_FOR_MOB.set(chance);
            MobPowerConfig.REQUIRE_STAND_ADVANCEMENT_TO_SPAWN_MOBS_WITH_POWERS.set(gate);
            MobPowerConfig.USE_ENTITY_WHITELIST.set(whitelist);
            MobPowerConfig.ENTITY_LIST.set(kinds);
            pool.close();
        }
    }
}
