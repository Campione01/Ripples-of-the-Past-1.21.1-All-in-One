package rotp.addons.neo_stand.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.neo_stand.NeoStandAddon;
import rotp.addons.neo_stand.ability.DevolutionAbility;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

/** R778 B6: The World becomes Shadow The World only after a hold of three seconds; letting go before keeps it and costs nothing. */
@GameTestHolder(NeoStandSimulationGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class NeoStandDevolutionHoldGameTests {
    private static final String NAMESPACE = NeoStandSimulationGameTests.NAMESPACE;
    private static final short KEY = 241;
    private static final int LET_GO_AFTER_TICKS = DevolutionAbility.HOLD_TICKS - 20;
    private static final int SWAPPED_AFTER_TICKS = DevolutionAbility.HOLD_TICKS + 10;

    private NeoStandDevolutionHoldGameTests() {}

    @GameTest(template = "empty", templateNamespace = NAMESPACE, batch = "neojojostand_devolution_hold", timeoutTicks = 200)
    public static void devolutionWantsItsWholeHold(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(base);
        FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "neo-devolution"));
        user.moveTo(chunk.getMiddleBlockX() + 0.5D, base.getY() + 5.0D, chunk.getMiddleBlockZ() + 0.5D, 0.0F, 0.0F);
        user.setNoGravity(true);
        level.addNewPlayer(user);
        StandPower power = PowerClass.STAND.attachGet(user);
        Runnable close = () -> {
            AbilityInput.keyRelease(KEY, user);
            if (power.isSummoned()) {
                power.getPowerType().forceUnsummon(user, power);
            }
            level.removePlayerImmediately(user, Entity.RemovalReason.DISCARDED);
        };
        guarded(close, () -> {
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.THE_WORLD.get())).status()
                    == StandPowerTransitions.Status.APPLIED, "Setup: The World was not granted");
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(ModStands.THE_WORLD.get().summon(user, power), "Setup: The World was not summoned");
            power.getSummonedStandEntity().summonLockTicks = 0;
            helper.assertTrue(hold(helper, user, power), "The devolution's key was refused");
        });
        helper.runAfterDelay(LET_GO_AFTER_TICKS, () -> guarded(close, () -> {
            EntityActionInstance held = power.getSummonedStandEntity().getCurStandAction();
            helper.assertTrue(held != null && !held.isOver() && held.getPhase() == ActionPhase.BUTTON_CHARGE,
                    "Setup: the devolution is not held any more: " + held);
            AbilityInput.keyRelease(KEY, user);
            helper.assertTrue(held.isOver(), "The devolution let go goes on, in " + held.getPhase());
        }));
        helper.runAfterDelay(LET_GO_AFTER_TICKS + SWAPPED_AFTER_TICKS, () -> guarded(close, () -> {
            helper.assertTrue(NeoStandAddon.THE_WORLD.equals(standOf(power))
                            && !power.isAbilityOnCooldown(NeoStandAddon.DEVOLUTION)
                            && power.getStamina() == power.getMaxStamina(),
                    "Let go before its three seconds, the devolution left " + standOf(power) + ", cooldown "
                            + power.getAbilityCooldown(NeoStandAddon.DEVOLUTION) + ", stamina " + power.getStamina());
            helper.assertTrue(hold(helper, user, power), "The devolution's key was refused the second time");
        }));
        helper.runAfterDelay(LET_GO_AFTER_TICKS + 2 * SWAPPED_AFTER_TICKS, () -> {
            guarded(close, () -> helper.assertTrue(NeoStandAddon.SHADOW_THE_WORLD.equals(standOf(power)),
                    "Held for its three seconds, the devolution left " + standOf(power)));
            close.run();
            helper.succeed();
        });
    }

    private static ResourceLocation standOf(StandPower power) {
        return power.getStandInstance().map(StandInstance::getStandId).orElse(null);
    }

    // as ClAbilityInputPacket handles a held key: the key's resolved ability, its condition check, then the press
    private static boolean hold(GameTestHelper helper, FakePlayer user, StandPower power) {
        Ability base = power.getAbility(NeoStandAddon.DEVOLUTION);
        helper.assertTrue(base != null, "Setup: The World has no devolution");
        AbilityConditionCheck resolved = power.recomputeAvailableMoves().getContextVariationContainer(base);
        if (resolved == null || !AbilityInput.withConditionCheck(resolved, user, InputMethod.HOLD)) {
            return false;
        }
        FriendlyByteBuf input = new FriendlyByteBuf(Unpooled.buffer());
        try {
            BufferingState press = BufferingState.clickCanBuffer();
            AbilityInput.keyPress(KEY, resolved.ability, user, input, InputMethod.HOLD, 0.0F, press, base.abilityId);
            return press.isActionSuccess;
        }
        finally {
            input.release();
        }
    }

    private static void guarded(Runnable close, Runnable step) {
        try {
            step.run();
        }
        catch (RuntimeException | Error failure) {
            close.run();
            throw failure;
        }
    }
}
