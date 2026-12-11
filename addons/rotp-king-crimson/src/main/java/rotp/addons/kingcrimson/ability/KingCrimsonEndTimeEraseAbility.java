package rotp.addons.kingcrimson.ability;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.HeldInput;

public final class KingCrimsonEndTimeEraseAbility extends Ability {
    public static final String NAME = "kingcrimson_timeerase_end";

    public KingCrimsonEndTimeEraseAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId);
        isSubAbility = true;
        spriteName = NAME;
    }

    @Override
    public boolean isAbilityAvailable(Power<?> context) {
        return super.isAbilityAvailable(context) && context.getUser() instanceof Player player
                && KingCrimsonTemporalStateService.isErasing(player)
                && (!(player instanceof ServerPlayer serverPlayer) || KingCrimsonTemporalStateService.canUseLegacyEnd(serverPlayer))
                && !KingCrimsonAddon.temporalState(player).eraseKind().isPassive();
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod inputMethod) {
        return false;
    }

    @Override
    public boolean endsOtherHoldOnPress() {
        return false;
    }

    @Override
    public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf extraClientInput,
            InputMethod inputMethod, float clickHoldResolveTime, BufferingState bufferingState) {
        if (user instanceof ServerPlayer player && isAbilityAvailable(getUserPower(player))) {
            KingCrimsonTemporalStateService.endWithKey(player);
            bufferingState.setActionSuccess();
        }
        return null;
    }
}
