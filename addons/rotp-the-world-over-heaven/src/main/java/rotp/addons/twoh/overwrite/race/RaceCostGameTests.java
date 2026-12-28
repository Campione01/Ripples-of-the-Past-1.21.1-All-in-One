package rotp.addons.twoh.overwrite.race;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.race.RaceOrder.Operation;
import rotp.core.init.ModDamageTypes;
import rotp.core.util.functions.DamageUtil;

/** What race writes cost a creature, counted by how often this package opens its saved data. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RaceCostGameTests {
    private static final int TICKS = 20;

    private RaceCostGameTests() {}

    @GameTest(template = "empty")
    public static void aCreatureWithoutRaceDataIsLeftAlone(GameTestHelper helper) {
        var level = helper.getLevel();
        var zombie = new WatchedZombie(level);
        zombie.setPos(helper.absoluteVec(new Vec3(2.5, 2, 2.5)));
        helper.assertTrue(level.addFreshEntity(zombie), "Fixture: the creature did not join");
        TwohTestIsolation.of(helper).guard(zombie);
        try {
            RaceRecords.find(zombie, Operation.HAMON);
            helper.assertTrue(zombie.opened == 1, "Fixture: a look at a race record must be counted");
            zombie.opened = 0;
            for (int tick = 0; tick < TICKS; tick++) {
                level.tickNonPassenger(zombie);
            }
            helper.assertTrue(zombie.opened == 0, TICKS + " ticks opened the race data of a plain creature " + zombie.opened + " times");
            zombie.hurt(DamageUtil.make(level, ModDamageTypes.HAMON), 1);
            helper.assertTrue(zombie.opened == 0, "A Hamon hit opened the race data of a plain creature " + zombie.opened + " times");
        } finally {
            zombie.discard();
        }
        helper.succeed();
    }

    private static final class WatchedZombie extends Zombie {
        private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
        private int opened;

        private WatchedZombie(ServerLevel level) {
            super(EntityType.ZOMBIE, level);
        }

        @Override
        protected void registerGoals() {}

        @Override
        public CompoundTag getPersistentData() {
            Class<?> caller = WALKER.getCallerClass();
            if (caller != RaceCostGameTests.class && caller.getPackage() == RaceCostGameTests.class.getPackage()) {
                opened++;
            }
            return super.getPersistentData();
        }
    }
}
