package rotp.core.client.entityrender.stand.aura;

import rotp.core.client.entityrender.stand.StandOpacityPolicy;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandAuraSettings;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.world.entity.LivingEntity;

final class StandAuraColors {
    private StandAuraColors() {}

    static int forLiving(
            LivingEntity entity, Integer requestedColor) {
        if (requestedColor != null) {
            return requestedColor & 0xFFFFFF;
        }
        Integer own = own(ClientModSettings.getSettingsReadOnly().standAura,
                StandOpacityPolicy.isOwnStandUser(entity));
        if (own != null) {
            return own;
        }
        StandPower power = StandPower.get(entity);
        StandSkinsLoader loader = StandSkinsLoader.getInstance();
        StandSkin skin = power != null && loader != null
                ? loader.getSkin(power)
                : null;
        return skin != null
                ? skin.getColor() & 0xFFFFFF
                : StandAuraSettings.FALLBACK_COLOR;
    }

    /** @param skin the Stand is drawn in, null for none */
    static int forStand(
            StandEntity stand, StandSkin skin, Integer requestedColor) {
        if (requestedColor != null) {
            return requestedColor & 0xFFFFFF;
        }
        Integer own = own(ClientModSettings.getSettingsReadOnly().standAura,
                StandOpacityPolicy.isOwnStandUser(stand.getUser()));
        if (own != null) {
            return own;
        }
        return skin != null
                ? skin.getColor() & 0xFFFFFF
                : StandAuraSettings.FALLBACK_COLOR;
    }

    /** The colour the player chose, for their own Stand and body alone; null where the Stand's colour stays. */
    static Integer own(StandAuraSettings settings, boolean playersOwn) {
        return playersOwn && settings.colorSource == StandAuraSettings.ColorSource.CUSTOM
                ? settings.customColor
                : null;
    }
}
