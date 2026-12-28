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
     *
     * @param time the share of the price until it is undone, see {@link OverwriteCost#timeFactor}. A life is paid in full
     *             whatever the time, and so is what somebody can keep: an item, a block that has one, an object
     */
    public static Price vesselOrCreature(OverwriteCost costs, LivingKind source, double health, double maxHealth,
            ConversionResult result, double scarcity, double resultFactor, double time, double multiplier,
            @Nullable Price itemCreation) {
        Price body = body(costs, source, health, maxHealth, time, multiplier);
        if (result.itemStack().isPresent()) {
            if (itemCreation == null) throw new IllegalArgumentException("Missing item-creation price");
            return body.plus(itemCreation);
        }
        FormKind kind = switch (result.kind()) {
            case CREATURE -> FormKind.LIFE;
            case OBJECT -> FormKind.OBJECT;
            case ITEM -> FormKind.ITEM;
            case BLOCK -> FormKind.MATTER;
        };
        Price made = costs.form(FormKind.LIFE, kind, scarcity, 1, resultFactor, false, Price.FREE, 1, multiplier).creation();
        return body.plus(kind == FormKind.OBJECT ? made : made.times(time));
    }

    /**
     * A player in the form of a creature: never less than an ordinary one, for he plays it better; more where he flies with it.
     *
     * @param time as above
     */
    public static Price morph(OverwriteCost costs, LivingKind source, double health, double maxHealth,
            EntityType<?> result, boolean flies, double scarcity, double time, double multiplier) {
        double strength = strength(result);
        if (!(strength > 0) || !Double.isFinite(strength)) throw new IllegalArgumentException("Missing living result attributes");
        double form = (150 * Math.max(strength, 1) + 4 * scarcity + (flies ? 300 : 0)) * time * multiplier;
        return body(costs, source, health, maxHealth, time, multiplier).plus(new Price(form, form > 0));
    }

    /**
     * A being that walks about as a portal. Another's life is paid in full, the rest by the time it lasts.
     *
     * @param patch a small portal, twice the price of one block
     * @param time  the share of the price until it is undone, see {@link OverwriteCost#timeFactor}
     */
    public static Price portal(OverwriteCost costs, LivingKind source, double health, double maxHealth, double scarcity,
            boolean patch, double time, double multiplier) {
        boolean self = source == LivingKind.SELF;
        Price life = costs.lifePrice(source, self ? maxHealth : health, maxHealth, multiplier);
        Price portal = costs.form(FormKind.LIFE, FormKind.MATTER, scarcity, patch ? 2 : 1, 1, false, Price.FREE, 1, multiplier)
                .creation();
        Price worn = life.times(0.5).plus(portal).times(time);
        return self ? worn : life.plus(worn);
    }

    /**
     * In a breakable form a being's life lies in the writer's hand: the life, and half of one for the body. His own body is only the half.
     *
     * @param share what is paid of that half
     */
    private static Price body(OverwriteCost costs, LivingKind source, double health, double maxHealth, double share,
            double multiplier) {
        if (source == LivingKind.SELF) return costs.lifePrice(source, maxHealth, maxHealth, multiplier).times(0.5 * share);
        Price life = costs.lifePrice(source, health, maxHealth, multiplier);
        return life.plus(life.times(0.5 * share));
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
