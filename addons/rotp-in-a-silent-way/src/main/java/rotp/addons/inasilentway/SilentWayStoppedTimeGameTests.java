package rotp.addons.inasilentway;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModStatusEffects;

/** Owner, 2026-12-31: a sound does not go off while a stop of time holds whoever put it there. */
@GameTestHolder(InASilentWayAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SilentWayStoppedTimeGameTests {
    private SilentWayStoppedTimeGameTests() {}

    @GameTest(template = "empty", batch = "silent_way_still", setupTicks = 1)
    public static void aFrozenUsersSoundDoesNotGoOff(GameTestHelper helper) {
        try (var scene = new SoundPaymentGameTests.Scene(helper)) {
            scene.prepare(helper, SoundKind.BURN);
            Cow carrier = helper.spawnWithNoFreeWill(EntityType.COW, 5, 2, 2);
            Cow struck = helper.spawnWithNoFreeWill(EntityType.COW, 7, 2, 2);
            helper.assertTrue(SoundTraps.onBody(scene.user, carrier) && SoundTraps.carrier(carrier) != null,
                    "Fixture: the carrier has no sound on it");
            carrier.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200));
            var stop = GameTestTimeStops.hold(helper, carrier.chunkPosition(), 3, 200);
            try {
                helper.assertTrue(StoppedTime.holds(scene.user) && StoppedTime.movesIn(carrier),
                        "Fixture: the stop holds the wrong ones");
                struck.hurt(carrier.damageSources().mobAttack(carrier), 1);
                helper.assertTrue(struck.getHealth() < struck.getMaxHealth() && !struck.isOnFire(),
                        "The frozen user's sound went off; health " + struck.getHealth());
            }
            finally {
                stop.release();
            }
            struck.invulnerableTime = 0;
            struck.hurt(carrier.damageSources().mobAttack(carrier), 1);
            helper.assertTrue(struck.isOnFire(), "The sound did not go off as time resumed");
            carrier.discard();
            struck.discard();
        }
        helper.succeed();
    }
}
