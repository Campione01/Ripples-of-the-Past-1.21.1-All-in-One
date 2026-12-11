package rotp.addons.scarymonsters.ability;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import rotp.addons.scarymonsters.client.DinosaurOrderScreen;
import rotp.addons.scarymonsters.network.DinosaurRosterPayload;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;

/**
 * Dinosaur Orders: the panel where the user gives his dinosaurs the core's orders (Scary's own until the core's
 * shared order screen). Its own slot, with no key of its own. The server sends the roster first; only the user's own
 * client opens the panel.
 */
public final class ScaryDinosaurOrdersAbility extends Ability {
    public ScaryDinosaurOrdersAbility(AbilityType<?> type, AbilityId id) {
        super(type, id);
        usageGroup = AbilityUsageGroup.UTILITY;
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
        if (level.isClientSide()) {
            if (user instanceof Player player && player.isLocalPlayer()) DinosaurOrderScreen.open();
        }
        else if (user instanceof ServerPlayer player) {
            DinosaurRosterPayload.send(player);
        }
    }
}
