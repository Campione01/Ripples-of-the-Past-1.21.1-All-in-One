package rotp.addons.twoh.overwrite.conversion;

import javax.annotation.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.FormKind;
import rotp.addons.twoh.overwrite.OverwriteCost.LivingKind;
import rotp.addons.twoh.overwrite.OverwriteCost.Price;

public final class ConversionPrices {
    private ConversionPrices() {}

    /**
     * The caller supplies the real item-creation quote for an item or a block with an item.
     * Entity creation uses the realm factor. The living erase term remains at its normal price.
     */
    public static Price vesselOrCreature(OverwriteCost costs, LivingKind source, double health, double maxHealth,
            ConversionResult result, double scarcity, double resultFactor, double realmFactor, double multiplier,
            @Nullable Price itemCreation) {
        Price erase = costs.eraseLiving(source, health, maxHealth, multiplier);
        if (result.itemStack().isPresent()) {
            if (itemCreation == null) throw new IllegalArgumentException("Missing item-creation price");
            return erase.plus(itemCreation);
        }
        FormKind kind = switch (result.kind()) {
            case CREATURE -> FormKind.LIFE;
            case OBJECT -> FormKind.OBJECT;
            case ITEM -> FormKind.ITEM;
            case BLOCK -> FormKind.MATTER;
        };
        return costs.form(FormKind.LIFE, kind, scarcity, 1, resultFactor, false, erase, realmFactor, multiplier).total();
    }

    public static Price morph(OverwriteCost costs, LivingKind source, double maxHealth, boolean self,
            EntityType<?> result, double scarcity, double multiplier) {
        double strength = strength(result);
        if (!(strength > 0) || !Double.isFinite(strength)) throw new IllegalArgumentException("Missing living result attributes");
        double raw = (150 * costs.livingFactor(source, maxHealth, self) + 300 * Math.max(strength, 1.0 / strength)
                + 4 * scarcity) * multiplier;
        return new Price(raw, raw > 0);
    }

    @SuppressWarnings("unchecked")
    private static double strength(EntityType<?> result) {
        var supplier = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) result);
        if (supplier == null || !supplier.hasAttribute(Attributes.MAX_HEALTH)) return 0;
        return Math.sqrt(supplier.getValue(Attributes.MAX_HEALTH) / 20)
                * (1 + value(supplier, Attributes.ARMOR) / 40)
                * (1 + value(supplier, Attributes.ATTACK_DAMAGE) / 40);
    }

    private static double value(net.minecraft.world.entity.ai.attributes.AttributeSupplier supplier, Holder<Attribute> attribute) {
        return supplier.hasAttribute(attribute) ? supplier.getValue(attribute) : 0;
    }
}
