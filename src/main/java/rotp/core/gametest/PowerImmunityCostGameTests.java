package rotp.core.gametest;

import java.util.Arrays;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.powerimmunity.PowerAbilityGuards;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PowerImmunityCostGameTests {
    private static final int ENTITIES = 200;
    private static final int WARMUP_TICKS = 40;
    private static final int SAMPLES = 200;
    private static final double GUARD_BUDGET_MICROS_PER_TICK = 50.0D;
    private static final double GUARD_CEILING_MICROS_PER_TICK = 250.0D;

    // A batch of its own: the field of invulnerable pigs reaches over the plots of the scenes beside it.
    @GameTest(template = "empty", batch = "immunity_guard_cost", timeoutTicks = 300)
    public static void unprotectedPowerGuardCostAcrossTwoHundredTicks(GameTestHelper helper) {
        var subjects = new Mob[ENTITIES];
        for (int i = 0; i < subjects.length; i++) {
            var subject = helper.spawn(EntityType.PIG, new BlockPos(i % 10, 2 + i / 100, (i / 10) % 10));
            subject.setNoAi(true);
            subject.setNoGravity(true);
            subject.setInvulnerable(true);
            subjects[i] = subject;
        }
        var stand = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
        helper.assertTrue(stand != null && StandPowerTransitions.insert(PowerClass.STAND.attachGet(subjects[0]),
                new StandInstance(stand)).applied(), "fixture Stand activation failed");
        PowerClass.PLAYER_POWER.attachGet(subjects[1]).setPowerType(ModPlayerPowers.HAMON.get());
        var setting = (ModConfigSpec.BooleanValue) JojoModConfig.COMMON_SPEC.getValues().get(List.of("powerAbilityGuards"));
        var on = new long[SAMPLES];
        var off = new long[SAMPLES];
        var slowPath = new long[1];
        for (int i = 0; i < WARMUP_TICKS + SAMPLES; i++) {
            int index = i - WARMUP_TICKS;
            helper.runAtTickTime(i + 1L, () -> {
                boolean previous = setting.get();
                long before = PowerAbilityGuards.guardSlowPath();
                try {
                    boolean reverse = (index & 1) != 0;
                    setting.set(reverse);
                    long first = exerciseTick(subjects);
                    setting.set(!reverse);
                    long second = exerciseTick(subjects);
                    if (index >= 0) {
                        on[index] = reverse ? first : second;
                        off[index] = reverse ? second : first;
                    }
                } finally {
                    setting.set(previous);
                }
                slowPath[0] += PowerAbilityGuards.guardSlowPath() - before;
                if (index == SAMPLES - 1) {
                    for (Mob subject : subjects) {
                        subject.discard();
                    }
                    report(helper, on, off, slowPath[0]);
                    helper.succeed();
                }
            });
        }
    }

    private static long exerciseTick(Mob[] subjects) {
        long start = System.nanoTime();
        PowerAbilityScope.run(subjects[0], PowerClass.STAND, JojoMod.resLoc("immunity_bench_stand"),
                () -> exercise(subjects, 0));
        PowerAbilityScope.run(subjects[1], PowerClass.PLAYER_POWER, JojoMod.resLoc("immunity_bench_hamon"),
                () -> exercise(subjects, 1));
        return System.nanoTime() - start;
    }

    private static void exercise(Mob[] subjects, int parity) {
        for (int i = parity; i < subjects.length; i += 2) {
            Mob subject = subjects[i];
            subject.setPos(subject.getX(), subject.getY(), subject.getZ());
            subject.setDeltaMovement(subject.getDeltaMovement());
            subject.push(0.0D, 0.0D, 0.0D);
            subject.setHealth(subject.getHealth());
        }
    }

    private static void report(GameTestHelper helper, long[] on, long[] off, long slowPath) {
        long[] pairs = new long[SAMPLES];
        for (int i = 0; i < SAMPLES; i++) {
            pairs[i] = on[i] - off[i];
        }
        Arrays.sort(pairs);
        double median = (pairs[SAMPLES / 2 - 1] + pairs[SAMPLES / 2]) / 2000.0D;
        double onMicros = Arrays.stream(on).average().orElseThrow() / 1000.0D;
        double offMicros = Arrays.stream(off).average().orElseThrow() / 1000.0D;
        JojoMod.LOGGER.info("O73 guard_cost entities={} ticks={} onMeanMicros={} offMeanMicros={} pairedMedianMicros={} slowPath={} budget={}",
                ENTITIES, SAMPLES, onMicros, offMicros, median, slowPath, GUARD_BUDGET_MICROS_PER_TICK);
        helper.assertTrue(slowPath == 0, "an unprotected entity reached the guard slow path");
        helper.assertTrue(median <= GUARD_CEILING_MICROS_PER_TICK, "guard overhead exceeded ceiling: " + median);
    }
}
