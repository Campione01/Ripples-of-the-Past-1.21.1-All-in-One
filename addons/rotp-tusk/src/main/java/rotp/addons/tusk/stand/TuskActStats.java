package rotp.addons.tusk.stand;

import java.util.List;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import rotp.addons.tusk.TuskAddon;
import rotp.core.init.ModEntityAttributes;

public final class TuskActStats {
    private static final ResourceLocation MODIFIER_ID = TuskAddon.id("act_stats");
    private static final List<Holder<Attribute>> ATTRIBUTES = List.of(
            ModEntityAttributes.STAND_STRENGTH,
            ModEntityAttributes.STAND_SPEED,
            ModEntityAttributes.STAND_EFFECTIVE_RANGE,
            ModEntityAttributes.STAND_MAX_RANGE,
            ModEntityAttributes.STAND_DURABILITY,
            ModEntityAttributes.STAND_PRECISION);
    private static final double[][] ACT_STATS = {
        { 3, 3, 2, 2, 12, 3 },
        { 5, 5, 5, 7, 10, 8 },
        { 7, 7, 5, 7, 7, 10 },
        { 16, 14, 8, 11, 16, 13 }
    };

    private TuskActStats() {}

    public static void apply(LivingEntity user) {
        boolean tusk = TuskAddon.isTuskUser(user);
        int act = tusk ? TuskAddon.act(user) : TuskAddon.ACT_1;
        for (int i = 0; i < ATTRIBUTES.size(); i++) {
            AttributeInstance attribute = user.getAttribute(ATTRIBUTES.get(i));
            if (attribute == null) {
                continue;
            }
            AttributeModifier existing = attribute.getModifier(MODIFIER_ID);
            if (!tusk) {
                if (existing != null) {
                    attribute.removeModifier(MODIFIER_ID);
                }
                continue;
            }
            double amount = ACT_STATS[act][i] - ACT_STATS[TuskAddon.ACT_4][i];
            if (existing != null && existing.amount() == amount) {
                continue;
            }
            attribute.removeModifier(MODIFIER_ID);
            attribute.addTransientModifier(new AttributeModifier(
                    MODIFIER_ID, amount, AttributeModifier.Operation.ADD_VALUE));
        }
    }
}
