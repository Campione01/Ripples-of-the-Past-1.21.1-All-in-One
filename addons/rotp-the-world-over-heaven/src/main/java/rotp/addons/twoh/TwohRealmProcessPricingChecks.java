package rotp.addons.twoh;

import java.util.Set;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.api.timestop.TimeStopOvertimePolicy;
import rotp.core.event.ModEventHooks;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;

final class TwohRealmProcessPricingChecks {
    private static final Vec3 ARROW_MOTION = new Vec3(0.45, 0.1, 0);

    private TwohRealmProcessPricingChecks() {}

    static void insideLiveRealm(GameTestHelper helper, TwohMockPlayer owner, StandEntity stand) {
        var session = TwohRealm.ownSessionId(owner).orElseThrow();
        var initial = TwohSoulEnergy.get(owner);
        try {
            var shield = prepare("negate_attacks", owner, stand, owner, false);
            assertQuote(helper, shield, 0, "O48 realm inviolability opening quote");
            startInviolability(helper, owner, shield);
            advanceInviolability(owner, 5);
            helper.assertTrue(TwohInviolability.process(owner) != null, "O48 realm inviolability stopped unexpectedly");
            helper.assertValueEqual(TwohSoulEnergy.get(owner), 99L,
                    "O48 realm inviolability carries the opening fraction and five upkeep payments");
            TwohInviolability.clear(owner);

            var arrow = arrow(helper, owner, stand);
            try {
                assertQuote(helper, prepare("proj_redirect", owner, stand, arrow, false), 1,
                        "O48 realm projectile redirect quote");
                assertQuote(helper, prepare("proj_stasis", owner, stand, arrow, true), 3,
                        "O48 permanent projectile stasis quote");
                freezeInRealm(helper, owner, stand, arrow);
                helper.assertValueEqual(TwohSoulEnergy.get(owner), 99L, "O48 realm projectile stasis debit");
                var arena = TwohRealm.geometry(owner.server, session).orElseThrow();
                helper.assertTrue(NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(arrow)).isCanceled(),
                        "O48 projectile stasis did not hold its target inside the realm");
                arrow.setPos(arena.centre().add(arena.radius() + 1, 1, 0));
                helper.assertTrue(!TwohRealm.isInSession(arrow, session), "O48 fixture arrow is still in the arena");
                helper.assertTrue(!NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(arrow)).isCanceled()
                                && TwohProjectileStasis.state(arrow) == null && ARROW_MOTION.equals(arrow.getDeltaMovement()),
                        "O48 projectile stasis survived leaving its realm");
            } finally {
                discardArrow(arrow);
            }
            StandPower.get(owner).setStamina(StandPower.get(owner).getMaxStamina());
            assertTimeStopPayment(helper, owner, 100, "O48 realm time-stop first overtime debit");
        } finally {
            TwohInviolability.clear(owner);
            TwohSoulEnergy.set(owner, initial);
        }
    }

    private static TwohProjectileOverwrites.Plan prepare(String operation, TwohMockPlayer owner, StandEntity stand,
            Entity target, boolean permanent) {
        OverwriteOperationDefinition definition = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id(operation));
        return TwohProjectileOverwrites.prepare(owner, stand, target, definition, definition.defaultMagnitude(),
                definition.defaultOption(), "", permanent, player -> TwohCorpseLimits.forParts(definition.id(), Set.of()));
    }

    private static void assertQuote(GameTestHelper helper, TwohProjectileOverwrites.Plan plan, long cost, String message) {
        helper.assertValueEqual(plan.code(), Code.OK, message + " eligibility");
        helper.assertValueEqual(plan.cost(), cost, message);
    }

    private static void startInviolability(GameTestHelper helper, TwohMockPlayer owner, TwohProjectileOverwrites.Plan plan) {
        TwohSoulEnergy.set(owner, 100);
        helper.assertTrue(TwohSoulEnergy.trySpend(owner, plan.cost()) && TwohProjectileOverwrites.apply(owner, plan)
                && TwohInviolability.process(owner) != null, "O48 inviolability could not start its real process");
    }

    private static void advanceInviolability(TwohMockPlayer owner, int seconds) {
        var clock = owner.server.getWorldData().overworldData();
        long now = clock.getGameTime();
        try {
            for (int second = 1; second <= seconds; second++) {
                clock.setGameTime(now + 20L * second);
                TwohInviolability.tick(owner);
            }
        } finally {
            clock.setGameTime(now);
        }
    }

    private static Arrow arrow(GameTestHelper helper, TwohMockPlayer owner, StandEntity stand) {
        var arrow = new Arrow(EntityType.ARROW, owner.serverLevel());
        arrow.setPos(stand.position().add(0, 1, 1));
        arrow.setDeltaMovement(ARROW_MOTION);
        helper.assertTrue(owner.serverLevel().addFreshEntity(arrow), "O48 fixture could not add its vanilla arrow");
        return arrow;
    }

    private static void freezeInRealm(GameTestHelper helper, TwohMockPlayer owner, StandEntity stand, Arrow arrow) {
        var plan = prepare("proj_stasis", owner, stand, arrow, false);
        assertQuote(helper, plan, 1, "O48 realm projectile stasis quote");
        TwohSoulEnergy.set(owner, 100);
        helper.assertTrue(TwohSoulEnergy.trySpend(owner, plan.cost()) && TwohProjectileOverwrites.apply(owner, plan),
                "O48 realm projectile stasis could not commit");
        var state = TwohProjectileStasis.state(arrow);
        helper.assertTrue(state != null && state.realm().equals(TwohRealm.ownSessionId(owner)) && state.soulsPaid() == 1,
                "O48 projectile stasis did not bind the paid state to the live session");
    }

    private static void discardArrow(Arrow arrow) {
        var state = TwohProjectileStasis.state(arrow);
        if (state != null) TwohProjectileStasis.restore(arrow, state.id());
        arrow.discard();
    }

    private static void assertTimeStopPayment(GameTestHelper helper, TwohMockPlayer owner, long firstBalance, String message) {
        var level = owner.serverLevel();
        var state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        var power = StandPower.get(owner);
        var ability = (TimeStopAbility) power.getAbility(TimeStopLearning.TIME_STOP);
        int duration = TimeStopLearning.getTimeStopTicks(power);
        var instance = TimeStopState.Instance.of(owner.getId(), duration, duration, owner.chunkPosition(), 1, owner,
                "the_world_time_stop");
        try {
            helper.assertTrue(ability != null && ability.isAbilityUnlocked(power)
                            && state.commitPreStart(ModEventHooks.onTimeStopPreStart(level, instance), ability, 0, 0, null),
                    "O48 fixture could not start the ordinary time stop");
            TwohSoulEnergy.set(owner, 100);
            advanceTimeStop(state, duration);
            helper.assertTrue(TwohTimeStop.runningProcessId(owner) >= 0, "O48 fixture did not purchase overtime");
            helper.assertValueEqual(TwohSoulEnergy.get(owner), firstBalance, message);
            if (TwohRealm.isInOwnRealm(owner)) {
                advanceTimeStop(state, 4 * TimeStopOvertimePolicy.EXTENSION_TICKS);
                helper.assertValueEqual(TwohSoulEnergy.get(owner), 99L, "O48 realm time-stop carries five fractional payments");
            }
        } finally {
            state.removeInstance(owner.getId());
        }
    }

    private static void advanceTimeStop(TimeStopState state, int ticks) {
        for (int tick = 0; tick < ticks; tick++) state.tickLifecycle();
    }
}
