package rotp.addons.scarymonsters.ability;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import rotp.addons.scarymonsters.client.ChooseDinosaurScreen;
import rotp.addons.scarymonsters.network.DinosaurChoicesPayload;
import rotp.addons.scarymonsters.network.MakeDinosaurCostsPayload;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;

/**
 * Choose Dinosaur, the Variation of Make Dinosaur's slot (as Gold Experience's Choose Lifeform): the screen where its
 * user picks the kind each size class becomes. The press is replayed on the clients watching him too, so only his own
 * client opens it; the server sends his choices first.
 */
public final class ScaryChooseDinosaurAbility extends Ability {
    public ScaryChooseDinosaurAbility(AbilityType<?> type, AbilityId id) {
        super(type, id);
        usageGroup = AbilityUsageGroup.UTILITY;
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
        if (level.isClientSide()) {
            if (user instanceof Player player && player.isLocalPlayer()) ChooseDinosaurScreen.open();
        }
        else if (user instanceof ServerPlayer player) {
            DinosaurChoicesPayload.send(player);
            // design 0.6.4: each tab shows its cost and the user's count against its cap
            MakeDinosaurCostsPayload.send(player);
        }
    }
}
