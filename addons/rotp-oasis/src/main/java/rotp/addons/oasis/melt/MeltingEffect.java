package rotp.addons.oasis.melt;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;

/**
 * The effect on whoever is melted; its level is the step. What it takes from the attributes is never saved, so nobody keeps
 * that without the effect, and whoever is loaded or put back with the effect gets it with the effect's next tick.
 */
public final class MeltingEffect extends MobEffect {
    private static final int COLOR = 0xA79256;
    private static final ResourceLocation MODIFIER = OasisAddon.id("melting");

    public MeltingEffect() {
        super(MobEffectCategory.HARMFUL, COLOR);
        addAttributeModifier(Attributes.MAX_HEALTH, MODIFIER, -OasisSpec.MELT_HEALTH_SHARE_PER_STEP, Operation.ADD_MULTIPLIED_TOTAL);
        addAttributeModifier(Attributes.BLOCK_BREAK_SPEED, MODIFIER, -OasisSpec.MELT_MINING_SHARE_PER_STEP, Operation.ADD_MULTIPLIED_TOTAL);
    }

    @Override
    public void addAttributeModifiers(AttributeMap attributes, int amplifier) {
        createModifiers(amplifier, (attribute, modifier) -> {
            AttributeInstance instance = attributes.getInstance(attribute);
            if (instance != null && !modifier.equals(instance.getModifier(MODIFIER))) {
                instance.addOrUpdateTransientModifier(modifier);
            }
        });
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return true;
    }

    @Override
    public boolean applyEffectTick(LivingEntity body, int amplifier) {
        if (!body.level().isClientSide()) {
            addAttributeModifiers(body.getAttributes(), amplifier);
        }
        return true;
    }
}
