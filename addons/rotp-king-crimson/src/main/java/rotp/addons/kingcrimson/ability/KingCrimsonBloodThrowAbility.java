package rotp.addons.kingcrimson.ability;

import java.util.List;

import javax.annotation.Nullable;

import rotp.core.client.input.controlscheme.VariationKeyName;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.HeldInput;

import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.KingCrimsonPhase5Spec;
import rotp.addons.kingcrimson.state.KingCrimsonBloodThrowService;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Blood Throw is the Variation press on the Time Erase Step slot. */
public final class KingCrimsonBloodThrowAbility extends Ability {
    public KingCrimsonBloodThrowAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId);
        cooldown(KingCrimsonPhase5Spec.BLOOD_THROW_COOLDOWN_SECONDS * 20);
    }

    @Override
    public int getCooldown(Power<?> context, int ticksHeld) {
        return KingCrimsonConfig.configuredCooldown(
                super.getCooldown(context, ticksHeld), KingCrimsonConfig.bloodThrowCooldownTicks());
    }

    // The service sets it with the rest of the price, and only for a throw that left his hand.
    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod inputMethod) {
        return false;
    }

    @Override
    public boolean endsOtherHoldOnPress() {
        return false;
    }

    @Override
    public boolean canSelectHotbarSlotAsVariation() {
        return true;
    }

    @Override
    public void appendWarnings(List<Component> tooltip, @Nullable Power<?> context, Player user) {
        tooltip.add(Component.translatable(getTranslationKey(".desc"), VariationKeyName.get()));
    }

    @Override
    public boolean isAbilityAvailable(Power<?> context) {
        return super.isAbilityAvailable(context)
                && context.getUser() instanceof Player player
                && !KingCrimsonAddon.temporalState(player).isSkipping(player.level().getGameTime());
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck stamina = StandAbilityStamina.check(context, KingCrimsonConfig.bloodThrowStamina());
        if (!stamina.isPositive()) {
            return stamina;
        }
        // The server alone knows where the eraser sees the other players.
        if (context.getUser() instanceof ServerPlayer player && !KingCrimsonBloodThrowService.hasTarget(player)) {
            return ConditionCheck.createNegative(
                    Component.translatable("rotp_kingcrimson.message.bloodthrow_no_target"));
        }
        return ConditionCheck.POSITIVE;
    }

    @Override
    public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf extraClientInput,
            InputMethod inputMethod, float clickHoldResolveTime, BufferingState bufferingState) {
        bufferingState.isActionSuccess = !level.isClientSide()
                && user instanceof ServerPlayer player
                && KingCrimsonBloodThrowService.throwAtAim(player);
        return null;
    }
}
