package rotp.addons.bdth.ability;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import rotp.addons.bdth.data.GhostUserData;
import rotp.addons.bdth.menu.GhostPocketMenu;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;

/** Opens the user's own 27-slot ghost pocket. */
public final class PocketAbility extends GhostAbility {
    public PocketAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, 0);
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
        if (!level.isClientSide() && user instanceof ServerPlayer player) {
            GhostUserData data = GhostUserData.get(player);
            player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new GhostPocketMenu(id, inventory, data.getPocket()),
                    Component.translatable("container.burningdownthehouse.pocket")));
        }
    }
}
