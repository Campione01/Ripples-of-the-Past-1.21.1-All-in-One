package rotp.addons.tomboftheboom;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import rotp.addons.tomboftheboom.client.TombScreensClient;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;

/** The Variation of the disguise's slot: its user's client opens the face picker, whose choice has its own packets. */
final class ChooseDisguiseAbility extends Ability {
    static final String ID = "choose_disguise";

    ChooseDisguiseAbility(AbilityType<?> type, AbilityId id) {
        super(type, id);
        usageGroup = AbilityUsageGroup.UTILITY;
        spriteName = TombAbility.Move.DISGUISE.key;
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
        if (level.isClientSide() && user instanceof Player player && player.isLocalPlayer()) {
            TombScreensClient.openDisguisePicker();
        }
    }
}
