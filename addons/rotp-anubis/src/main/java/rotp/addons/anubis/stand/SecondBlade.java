package rotp.addons.anubis.stand;

import javax.annotation.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import rotp.addons.anubis.AnubisAddon;
import rotp.core.impl.stands.silverchariot.SilverChariotState;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Silver Chariot is a swordsman. A second blade makes it as fast as Star Platinum, and with this sword in hand it is not unarmed
 * when its rapier has been shot away: what the core takes from it then, it keeps. Server thread only.
 */
final class SecondBlade {
    private static final ResourceLocation SILVER_CHARIOT = core("silver_chariot");
    private static final ResourceLocation ID = AnubisAddon.id("second_blade");
    /** On top of its own speed of 14 to 17.5; Star Platinum has 18 to 23. */
    private static final double FASTER_SHARE = 0.32;
    /** The core's modifiers on a Silver Chariot without its rapier. */
    private static final ResourceLocation UNARMED_SPEED = core("silver_chariot_no_rapier_attack_speed");
    private static final ResourceLocation UNARMED_POWER = core("silver_chariot_no_rapier_damage");

    private SecondBlade() {}

    private static ResourceLocation core(String path) {
        return ResourceLocation.fromNamespaceAndPath("jojo_ripples", path);
    }

    static boolean isSilverChariot(StandEntity stand) {
        return SILVER_CHARIOT.equals(stand.getStandType());
    }

    /** Whether the Stand of somebody with this power is Silver Chariot, out or not. Null has none. */
    static boolean isSilverChariot(@Nullable StandPower power) {
        return power != null && power.hasPower() && SILVER_CHARIOT.equals(power.getPowerType().getId());
    }

    /** Whether a sword in this Stand's hand is its second blade: the rapier has not been shot away. */
    static boolean isBesideTheRapier(LivingEntity user, StandEntity stand) {
        return isSilverChariot(stand) && SilverChariotState.get(user).hasRapier();
    }

    /** Once a tick while it has the sword; nothing for any other Stand. */
    static void keep(StandEntity stand) {
        if (isSilverChariot(stand)) {
            keep(stand, Attributes.ATTACK_SPEED, FASTER_SHARE, UNARMED_SPEED);
            keep(stand, Attributes.ATTACK_DAMAGE, 0, UNARMED_POWER);
        }
    }

    private static void keep(StandEntity stand, Holder<Attribute> attribute, double moreShare, ResourceLocation unarmedId) {
        AttributeInstance instance = stand.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier unarmed = instance.getModifier(unarmedId);
        AttributeModifier own = new AttributeModifier(ID, moreShare - (unarmed == null ? 0 : unarmed.amount()),
                Operation.ADD_MULTIPLIED_BASE);
        if (!own.equals(instance.getModifier(ID))) {
            instance.addOrUpdateTransientModifier(own);
        }
    }

    static void lose(StandEntity stand) {
        lose(stand.getAttribute(Attributes.ATTACK_SPEED));
        lose(stand.getAttribute(Attributes.ATTACK_DAMAGE));
    }

    private static void lose(@Nullable AttributeInstance instance) {
        if (instance != null) {
            instance.removeModifier(ID);
        }
    }
}
