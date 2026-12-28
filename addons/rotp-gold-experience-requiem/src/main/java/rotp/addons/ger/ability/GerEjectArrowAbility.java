package rotp.addons.ger.ability;

import rotp.addons.ger.evolution.GerEvolutionService;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.HeldInput;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public final class GerEjectArrowAbility extends Ability {
    public GerEjectArrowAbility(AbilityType<?> type, AbilityId id) {
        super(type, id);
    }

    @Override
    public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf extraClientInput,
            InputMethod inputMethod, float clickHoldResolveTime, BufferingState bufferingState) {
        bufferingState.isActionSuccess = level.isClientSide()
                || user instanceof ServerPlayer player && GerEvolutionService.requestEject(player);
        return null;
    }
}
