package rotp.addons.weatherreport.gametest;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.weatherreport.WeatherReportAddon;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

/** The owner, 2026-12-31: a Stand steered from afar looks by its player alone, never by their body. */
@GameTestHolder("rotp_wr_reach")
@PrefixGameTestTemplate(false)
public final class WeatherReportSteeredGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final short KEY = 73;
    private static final float WEST = 90.0F;

    private WeatherReportSteeredGameTests() {}

    // No target from the client: the server's own look decides, and it must be the Stand's.
    @GameTest(template = "empty", batch = "wr_steered_gift", timeoutTicks = 40)
    public static void aSteeredStandGivesTheShieldToWhomItLooksAt(GameTestHelper helper) {
        ServerPlayer user = GameTestPlayers.addServerPlayer(helper, "SteersTheGift",
                Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 3, 1))), packet -> {});
        StandEntity stand = null;
        Cow west = EntityType.COW.create(helper.getLevel());
        Cow south = EntityType.COW.create(helper.getLevel());
        try {
            user.setNoGravity(true);
            StandPower power = PowerClass.STAND.attachGet(user);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(WeatherReportAddon.WEATHER_REPORT.get())).status()
                            == StandPowerTransitions.Status.APPLIED && WeatherReportAddon.WEATHER_REPORT.get().summon(user, power),
                    "Fixture: Weather Report was not summoned");
            stand = power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            stand.gradualSummonWeaknessTicks = 0;
            power.setStamina(power.getMaxStamina());
            steerWest(user, stand);
            add(helper, west, stand.getEyePosition().add(-4.0D, -0.7D, 0.0D));
            add(helper, south, user.getEyePosition().add(0.0D, -0.7D, 4.0D));

            LivingComponentAction.getComponent(user).entityAim.setTarget(ActionTarget.EMPTY);
            LivingComponentAction.getComponent(stand).entityAim.setTarget(ActionTarget.EMPTY);
            AvailableAbilities available = new AvailableAbilities();
            available.update(power, power.getMoveset());
            var gift = available.getContextVariationContainer(WeatherReportAddon.GIVE_CLOUD_SHIELD_NAME);
            helper.assertTrue(gift != null, "Fixture: the gift is not offered");
            if (AbilityInput.withConditionCheck(gift, user, InputMethod.CLICK)) {
                AbilityInput.keyPress(KEY, gift.ability, user, null, InputMethod.CLICK, 0.0F, BufferingState.clickCanBuffer(),
                        gift.ability.getAbilityId());
                AbilityInput.keyRelease(KEY, user);
                LivingComponentAction slot = LivingComponentAction.getComponent(user, PowerClass.STAND);
                for (int tick = 0; tick < 20 && slot.getAction() != null && !slot.getAction().isOver(); tick++) {
                    slot.tick();
                }
            }
            helper.assertTrue(west.hasEffect(WeatherReportAddon.CLOUD_SHIELD_EFFECT) && !south.hasEffect(WeatherReportAddon.CLOUD_SHIELD_EFFECT),
                    "The steered Stand looks at the cow in the west; shielded: west " + west.hasEffect(WeatherReportAddon.CLOUD_SHIELD_EFFECT)
                            + ", south, before the user, " + south.hasEffect(WeatherReportAddon.CLOUD_SHIELD_EFFECT));
            LOGGER.info("R778_WR_STEERED_PASS cloud_shield_gift ");
        }
        finally {
            if (stand != null && stand.isManuallyControlled()) {
                StandEntityManualControlToggle.off(helper.getLevel(), stand, false);
            }
            west.discard();
            south.discard();
            GameTestPlayers.discardAfterFailedSetup(user);
        }
        helper.succeed();
    }

    private static void add(GameTestHelper helper, Cow cow, Vec3 at) {
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(at);
        helper.assertTrue(helper.getLevel().addFreshEntity(cow), "Fixture: no cow");
    }

    // the user looks south; the Stand ten blocks above them is turned as its player's movement packet leaves it (this
    // module's sources may hold no reflection, which the packet's handler would need for its context)
    private static void steerWest(ServerPlayer user, StandEntity stand) {
        StandEntityManualControlToggle.on(user.serverLevel(), stand);
        Vec3 at = user.position().add(0.0D, 10.0D, 0.0D);
        stand.absMoveTo(at.x, at.y, at.z, WEST, 0.0F);
        stand.setYHeadRot(WEST);
    }
}
