package rotp.addons.yellowtemperance.ability;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.yellowtemperance.YellowTemperanceAddon;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;

/**
 * 1.16 YellowTemperanceBlock.holdTick paid 10 every tick and let go once the bar was short of it. A vampire regenerates
 * more than that: taken before the regeneration of the same tick, the cost would make a full bar flicker.
 */
@GameTestHolder(YellowTemperanceAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class YellowTemperanceGuardStaminaGameTests {
    private static final float GUARD_STAMINA = 10.0F;

    private YellowTemperanceGuardStaminaGameTests() {}

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_guard_stamina")
    public static void theGuardIsTakenOnTheBarsOwnTickAndEndsOnAShortBar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "YTGuard"));
        Vec3 feet = YellowTemperanceDisguiseGameTests.sceneFeet(helper);
        user.setPos(feet.x, feet.y, feet.z);
        user.setNoGravity(true);
        level.addNewPlayer(user);
        StandPower power = PowerClass.STAND.attachGet(user);
        try {
            power.setStand(YellowTemperanceAddon.YELLOW_TEMPERANCE.get());
            power.skipProgression();
            float half = power.getMaxStamina() / 2;
            power.setStamina(half);
            BufferingState buffering = BufferingState.clickOnly();
            power.getAbility(YellowTemperanceAddon.BLOCK_NAME)
                    .onKeyPress(level, user, null, InputMethod.HOLD, 0.0F, buffering);
            helper.assertTrue(buffering.isActionSuccess, "Fixture: the guard did not start");
            EntityActionInstance guard = LivingComponentAction.getCurEntityAction(user, PowerClass.STAND);
            helper.assertTrue(guard != null && guard.getPhase() == ActionPhase.PERFORM && power.getStamina() == half,
                    "Fixture: the press alone holds no guard: " + guard);

            guard._tickAction();
            helper.assertTrue(power.getStamina() == half,
                    "The guard was taken before the bar's own tick: " + half + " -> " + power.getStamina());
            float gain = power.getStaminaTickGain();
            power.tick();
            helper.assertTrue(Math.abs(half + gain - GUARD_STAMINA - power.getStamina()) < 0.01F,
                    "The guard took " + (half + gain - power.getStamina()) + " of " + GUARD_STAMINA);

            power.setStamina(GUARD_STAMINA / 2);
            guard._tickAction();
            helper.assertTrue(power.getStamina() == 0.0F && guard.getPhase() != ActionPhase.PERFORM,
                    "1.16 let go of the guard on a bar short of its 10: phase " + guard.getPhase() + ", stamina "
                            + power.getStamina());
        }
        finally {
            if (power.hasPower() && power.isSummoned()) {
                power.getPowerType().forceUnsummon(user, power);
            }
            level.removePlayerImmediately(user, Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }
}
