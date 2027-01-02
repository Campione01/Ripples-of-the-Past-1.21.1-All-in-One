package rotp.addons.weatherreport.gametest;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.weatherreport.WeatherReportAddon;
import rotp.addons.weatherreport.ability.WeatherReportWindAbility;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Mode;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.gametest.GameTestClientLevel;
import rotp.core.gametest.GameTestClientPackets;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * 1.16 WeatherReportWind.standTickPerform pushed on both sides and sent nothing: a player's own client adds the wind to the
 * steps they make. A motion from the server took the place of those steps, so nobody could walk against the wind.
 */
@GameTestHolder("rotp_wr_reach")
@PrefixGameTestTemplate(false)
public final class WeatherReportWindPushGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final short KEY = 51;
    private static final Vec3 OWN_STEPS = new Vec3(0.05D, 0.0D, -0.2D);

    private WeatherReportWindPushGameTests() {}

    @GameTest(template = "empty", batch = "wr_wind_push", timeoutTicks = 40)
    public static void aPlayerIsPushedByTheirOwnClientOnTopOfTheirSteps(GameTestHelper helper) {
        // above the barriers around the plot
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 8, 1)));
        ServerPlayer user = GameTestPlayers.addServerPlayer(helper, "WindUser", at, packet -> {});
        ServerPlayer blown = null;
        try {
            StandPower power = PowerClass.STAND.attachGet(user);
            helper.assertTrue(StandPowerTransitions.insert(power,
                            new StandInstance(WeatherReportAddon.WEATHER_REPORT.get())).applied(),
                    "Fixture: could not give Weather Report");
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(WeatherReportAddon.WEATHER_REPORT.get().summon(user, power),
                    "Fixture: could not summon Weather Report");
            StandEntity stand = power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            blown = GameTestPlayers.addServerPlayer(helper, "WindBlown", stand.position().add(0.0D, 0.0D, 6.0D),
                    packet -> {});
            power.recomputeAvailableMoves();
            GameTestClientPackets.press(user, KEY, power.getAbility(WeatherReportAddon.WIND_NAME),
                    InputEventType.PRESS_HOLD);
            LivingComponentAction component = LivingComponentAction.getComponent(stand);
            EntityActionInstance wind = component.getAction();
            helper.assertTrue(wind instanceof WeatherReportWindAbility.WindAction, "Fixture: the key started " + wind);

            blown.hurtMarked = false;
            blown.setDeltaMovement(OWN_STEPS);
            for (int tick = 0; tick < 5 && blown.getDeltaMovement().equals(OWN_STEPS); tick++) {
                stand.tickCount++;
                component.tick();
            }
            helper.assertTrue(wind.getPhase() == ActionPhase.PERFORM, "Fixture: the wind does not blow");
            assertPushed(helper, stand, blown, "server");
            helper.assertTrue(!blown.hurtMarked, "The server sends the blown player a motion in place of their steps");

            blown.setDeltaMovement(OWN_STEPS);
            new GameTestClientLevel(helper.getLevel()).play(wind::actionTick, user, stand, blown);
            assertPushed(helper, stand, blown, "blown player's own client");
            LOGGER.info("R778_WR_WIND_PASS own_client ");
        }
        finally {
            GameTestPlayers.discardAfterFailedSetup(user);
            if (blown != null) {
                blown.discard();
            }
        }
        helper.succeed();
    }

    /** Only the server knows who is proof, and the player's own client blows them: it has to be told. */
    @GameTest(template = "empty", batch = "wr_wind_push", timeoutTicks = 40)
    public static void whoeverIsProofIsNotBlownByTheirOwnClientEither(GameTestHelper helper) {
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 8, 1)));
        ServerPlayer user = GameTestPlayers.addServerPlayer(helper, "ColdWindUser", at, packet -> {});
        ServerPlayer proof = null;
        try {
            StandPower power = PowerClass.STAND.attachGet(user);
            helper.assertTrue(StandPowerTransitions.insert(power,
                            new StandInstance(WeatherReportAddon.WEATHER_REPORT.get())).applied(),
                    "Fixture: could not give Weather Report");
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(WeatherReportAddon.WEATHER_REPORT.get().summon(user, power),
                    "Fixture: could not summon Weather Report");
            StandEntity stand = power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            Vec3 place = stand.position().add(0.0D, 0.0D, 6.0D);
            proof = GameTestPlayers.addServerPlayer(helper, "WindProof", place, packet -> {});
            Shield shield = new Shield(proof);
            try (var registration = PowerEffectImmunity.register(
                    WeatherReportAddon.id("gametest_wind_proof"), 100, shield)) {
                PowerEffectImmunity.protect(proof);
                proof.doTick();
                proof.setPos(place);
                power.recomputeAvailableMoves();
                GameTestClientPackets.press(user, KEY, power.getAbility(WeatherReportAddon.WIND_NAME),
                        InputEventType.PRESS_HOLD);
                LivingComponentAction component = LivingComponentAction.getComponent(stand);
                EntityActionInstance wind = component.getAction();
                helper.assertTrue(wind instanceof WeatherReportWindAbility.WindAction,
                        "Fixture: the key started " + wind);
                proof.setDeltaMovement(OWN_STEPS);
                blow(stand, component, wind);
                helper.assertTrue(wind.getPhase() == ActionPhase.PERFORM, "Fixture: the wind does not blow");
                proof.setDeltaMovement(OWN_STEPS);
                new GameTestClientLevel(helper.getLevel()).play(wind::actionTick, user, stand, proof);
                assertLeftAlone(helper, proof, shield, "wind on their own client");
                blow(stand, component, wind);
                assertLeftAlone(helper, proof, shield, "wind on the server");

                GameTestClientPackets.release(user, KEY);
                component.setAction(null, SyncType.NO_SYNC);
                GameTestClientPackets.press(user, KEY, power.getAbility(WeatherReportAddon.COLD_WIND_NAME),
                        InputEventType.PRESS_HOLD);
                EntityActionInstance cold = component.getAction();
                helper.assertTrue(cold instanceof WeatherReportWindAbility.WindAction && cold != wind,
                        "Fixture: the key started " + cold);
                blow(stand, component, cold);
                helper.assertTrue(cold.getPhase() == ActionPhase.PERFORM, "Fixture: the cold wind does not blow");
                assertLeftAlone(helper, proof, shield, "cold wind on the server");
                helper.assertTrue(!proof.hasEffect(ModStatusEffects.FREEZE), "The cold wind froze the proof player");
            }
            finally {
                PowerEffectImmunity.unprotect(proof);
            }
            LOGGER.info("R778_WR_WIND_PASS proof ");
        }
        finally {
            GameTestPlayers.discardAfterFailedSetup(user);
            if (proof != null) {
                proof.discard();
            }
        }
        helper.succeed();
    }

    private static void blow(StandEntity stand, LivingComponentAction component, EntityActionInstance wind) {
        for (int tick = 0; tick < 5 && (tick == 0 || wind.getPhase() != ActionPhase.PERFORM); tick++) {
            stand.tickCount++;
            component.tick();
        }
        stand.tickCount++;
        component.tick();
    }

    private static void assertLeftAlone(GameTestHelper helper, ServerPlayer proof, Shield shield, String what) {
        helper.assertTrue(proof.getDeltaMovement().equals(OWN_STEPS) && !proof.hurtMarked,
                "The " + what + " makes " + proof.getDeltaMovement() + " of the proof player's steps " + OWN_STEPS);
        helper.assertTrue(shield.answers == 0,
                "The " + what + " made the protection answer " + shield.answers + " times");
    }

    /** Turns away being moved and marked by others, and counts how often it had to answer. */
    private static final class Shield implements PowerEffectImmunity.Provider {
        private final Entity target;
        private int answers;

        private Shield(Entity target) {
            this.target = target;
        }

        @Override public Mode mode() { return Mode.VOID; }
        @Override public boolean protects(Entity entity) { return entity == target; }

        @Override
        public Verdict test(Query query) {
            return query.kind() == Kind.DISPLACEMENT || query.kind() == Kind.STATE ? Verdict.VOID : Verdict.PASS;
        }

        @Override
        public Verdict commit(Query query) {
            answers++;
            return test(query);
        }
    }

    private static void assertPushed(GameTestHelper helper, StandEntity stand, ServerPlayer blown, String side) {
        Vec3 push = stand.getLookAngle().normalize().scale(WeatherReportWindAbility.BASE_PUSH * stand.staminaCondition
                * 2.0D / blown.distanceTo(stand));
        helper.assertTrue(blown.getDeltaMovement().distanceTo(OWN_STEPS.add(push)) < 1.0E-6D, "The wind makes "
                + blown.getDeltaMovement() + " of the steps " + OWN_STEPS + " on the " + side + ", its push is " + push);
    }
}
