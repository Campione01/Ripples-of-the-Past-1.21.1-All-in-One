package rotp.addons.twoh;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohCorpseMainGameTests {
    private TwohCorpseMainGameTests() {}

    @GameTest(template = "empty", batch = "twohCorpseMain")
    public static void a45CompleteCorpseScalesWritingAndPassiveIncome(GameTestHelper helper) {
        var holder = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(holder).setStand(TheWorldOverHeavenAddon.TWOH.get());
        boolean empowerment = TwohConfig.value(TwohConfig.CORPSE_EMPOWERMENT);
        double scale = TwohConfig.value(TwohConfig.CORPSE_POWER_SCALE);
        int baseMarks = TwohConfig.maxEntityMarks();
        int baseWrites = TwohConfig.maxOverwritesPerTarget();
        int baseInterval = TwohConfig.value(TwohConfig.SOUL_PASSIVE_INTERVAL_SECONDS);
        try {
            TwohConfig.CORPSE_EMPOWERMENT.set(true);
            TwohConfig.CORPSE_POWER_SCALE.set(2.0);
            TwohConfig.MAX_ENTITY_MARKS.set(32);
            TwohConfig.MAX_OVERWRITES_PER_TARGET.set(8);
            TwohConfig.SOUL_PASSIVE_INTERVAL_SECONDS.set(120);
            helper.assertValueEqual(OverwriteMarks.capacity(holder), 32, "A45 base mark capacity");
            helper.assertValueEqual(OverwriteStates.perTargetLimit(holder), 8, "A45 base write capacity");
            helper.assertValueEqual(TwohOverwriteRuntime.scaledChargeTicks(holder, 60), 60, "A45 base charge");
            if (!CorpsePower.hasD4cPublication()) {
                helper.succeed();
                return;
            }

            TwohCorpsePartIdsGameTests.publishHeldParts(holder, TwohCorpsePartIdsGameTests.FULL_CORPSE);
            helper.assertValueEqual(CorpsePower.parts(holder), 10, "A45 fixture did not acquire the whole corpse");
            helper.assertValueEqual(OverwriteMarks.capacity(holder), 112, "A45 mark capacity ignored the corpse");
            helper.assertValueEqual(OverwriteStates.perTargetLimit(holder), 18, "A45 write capacity ignored the corpse");
            helper.assertValueEqual(TwohOverwriteRuntime.scaledChargeTicks(holder, 60), 24, "A45 charge time ignored the corpse");
            long before = TwohSoulEnergy.get(holder);
            var tick = new PlayerTickEvent.Post(holder);
            for (int elapsed = 1; elapsed < 600; elapsed++) {
                TwohSoulEnergy.onPlayerTick(tick);
            }
            helper.assertValueEqual(TwohSoulEnergy.get(holder), before, "A45 passive income occurred before the floor");
            TwohSoulEnergy.onPlayerTick(tick);
            helper.assertValueEqual(TwohSoulEnergy.get(holder), before + 1, "A45 passive income ignored the corpse");
        } finally {
            TwohConfig.CORPSE_EMPOWERMENT.set(empowerment);
            TwohConfig.CORPSE_POWER_SCALE.set(scale);
            TwohConfig.MAX_ENTITY_MARKS.set(baseMarks);
            TwohConfig.MAX_OVERWRITES_PER_TARGET.set(baseWrites);
            TwohConfig.SOUL_PASSIVE_INTERVAL_SECONDS.set(baseInterval);
        }
        helper.succeed();
    }
}
