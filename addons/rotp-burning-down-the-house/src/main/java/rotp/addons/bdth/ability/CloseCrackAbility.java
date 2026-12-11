package rotp.addons.bdth.ability;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import rotp.addons.bdth.room.GhostCracks;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;

/** Open Crack's Shift variation: closes the user's external crack, wherever it is. */
public final class CloseCrackAbility extends GhostAbility {
    public CloseCrackAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, 0);
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
        if (!level.isClientSide() && user instanceof ServerPlayer player) {
            GhostCracks.close(player);
        }
    }
}
