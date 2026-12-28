package rotp.addons.ger.gametest;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Client;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.LevelTimeRates;

/**
 * Rule G3 and the owner's exception for a rewind during an acceleration:
 * an acceleration keeps the day time through a rewind, unless the one who
 * accelerates stands inside the rewound area. Made in Heaven in the core's
 * terms: the level's time runs faster and its user is ahead of everyone in
 * his own time.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzDayTimeGameTests {
    private static final ResourceLocation RATES = GoldExperienceRequiemAddon.id("gametest_day_time");
    private static final float ACCELERATION = 4.0F;
    private static final long DAY_AT_MARK = 1_000L;
    private static final long DAY_AT_PRESS = 13_000L;
    private static final Set<UUID> AHEAD = ConcurrentHashMap.newKeySet();
    private static volatile boolean accelerating;
    private static boolean ratesRegistered;

    private GerRtzDayTimeGameTests() {}

    private static synchronized void registerRates() {
        if (ratesRegistered) {
            return;
        }
        ratesRegistered = true;
        EntityTimeRates.register(RATES, (entity, channel) ->
                channel == EntityTimeRates.Channel.BEING && AHEAD.contains(entity.getUUID())
                        ? ACCELERATION
                        : EntityTimeRates.NO_RATE);
        LevelTimeRates.register(RATES, (level, channel) ->
                channel == LevelTimeRates.Channel.TIME && accelerating
                        ? ACCELERATION
                        : LevelTimeRates.NO_RATE);
    }

    private static final class DayTime extends Sequence {
        private final boolean inside;
        private Actor owner;
        private Client ahead;
        private GerRtzUses uses;
        private long dayAtTheFirstUse = -1L;
        private long dayAfterTheZero = -1L;

        DayTime(GameTestHelper helper, boolean inside) {
            super(helper, inside ? "rtz-day/inside" : "rtz-day/outside", 100);
            this.inside = inside;
        }

        @Override
        boolean step() {
            if (owner == null) {
                registerRates();
                owner = scene.actor();
                ahead = scene.client(scene.origin.add(0, 0, 3));
                long dayBefore = scene.level.getDayTime();
                scene.level.setDayTime(DAY_AT_MARK);
                uses = new GerRtzUses(scene, owner);
                scene.listen(ZeroingEvent.class, event -> {
                    if (event.getUser() == owner.user()) {
                        dayAfterTheZero = scene.level.getDayTime();
                    }
                });
                UUID aheadId = ahead.player().getUUID();
                scene.onClose(() -> {
                    accelerating = false;
                    AHEAD.remove(aheadId);
                    scene.level.setDayTime(dayBefore);
                });
                return false;
            }
            if (!accelerating) {
                boolean begun = uses.begun();
                if (!begun) {
                    dayAtTheFirstUse = scene.level.getDayTime();
                }
                if (begun) {
                    AHEAD.add(ahead.player().getUUID());
                    accelerating = true;
                    if (!inside) {
                        Vec3 far = scene.origin.add(16.0D * (GerReturnToZeroAbility.CHUNK_RADIUS + 1), 0, 0);
                        ahead.player().setPos(far.x, far.y, far.z);
                    }
                    scene.level.setDayTime(DAY_AT_PRESS);
                    scene.premise(LevelTimeRates.rate(LevelTimeRates.Channel.TIME, scene.level) > 1.0F
                                    && EntityTimeRates.rate(EntityTimeRates.Channel.BEING, ahead.player())
                                            > EntityTimeRates.rate(EntityTimeRates.Channel.BEING, owner.user()),
                            "the level's time is accelerated by a player ahead of the Requiem user");
                }
                return false;
            }
            if (!uses.zeroed()) {
                return false;
            }
            scene.log("day time after the zero=" + dayAfterTheZero);
            if (inside) {
                helper.assertTrue(dayAfterTheZero == dayAtTheFirstUse,
                        scene.id + ": with the one who accelerates inside the area the day time is " + dayAfterTheZero
                                + ", not that of the first use, " + dayAtTheFirstUse);
            }
            else {
                helper.assertTrue(dayAfterTheZero >= DAY_AT_PRESS,
                        scene.id + ": with the one who accelerates outside the area the day time went back to "
                                + dayAfterTheZero);
            }
            return true;
        }
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_rtz_day_inside")
    public static void theDayTimeGoesBackWithTheAcceleratingUserInsideTheArea(GameTestHelper helper) {
        new DayTime(helper, true).start();
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_rtz_day_outside")
    public static void theDayTimeStaysWithTheAcceleratingUserOutsideTheArea(GameTestHelper helper) {
        new DayTime(helper, false).start();
    }
}
