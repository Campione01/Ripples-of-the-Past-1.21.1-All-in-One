package rotp.addons.d4c.effect;

import java.util.Set;

import rotp.addons.d4c.D4CAddon;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.EffectCure;

/**
 * The vessel of a manga-mode Love Train turning into the Corpse (SBR 74, 77-78): amplifier = stage - 1. Weaker blows
 * from the first stage, slower ones from the second, a steel-like shell (armor) from the third, and at the fourth no
 * movement or blows at all. It never deals damage. Neutral and without cures, so neither milk nor the harm Love Train
 * clears takes it away; the stage is set again from the exposure every second.
 */
public final class D4CMummificationEffect extends MobEffect {
    private static final double[] ATTACK = {-0.10D, -0.25D, -0.50D, -1.0D};
    private static final double[] ATTACK_SPEED = {0.0D, -0.20D, -0.40D, -1.0D};
    private static final double[] ARMOR = {0.0D, 0.0D, 4.0D, 4.0D};
    private static final double[] STILL = {0.0D, 0.0D, 0.0D, -1.0D};

    public D4CMummificationEffect() {
        super(MobEffectCategory.NEUTRAL, 0xB59A6A);
        addAttributeModifier(Attributes.ATTACK_DAMAGE, D4CAddon.id("mummification_attack"),
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, amplifier -> at(ATTACK, amplifier));
        addAttributeModifier(Attributes.ATTACK_SPEED, D4CAddon.id("mummification_attack_speed"),
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, amplifier -> at(ATTACK_SPEED, amplifier));
        addAttributeModifier(Attributes.ARMOR, D4CAddon.id("mummification_shell"),
                AttributeModifier.Operation.ADD_VALUE, amplifier -> at(ARMOR, amplifier));
        addAttributeModifier(Attributes.MOVEMENT_SPEED, D4CAddon.id("mummification_still"),
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, amplifier -> at(STILL, amplifier));
        addAttributeModifier(Attributes.JUMP_STRENGTH, D4CAddon.id("mummification_no_jump"),
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, amplifier -> at(STILL, amplifier));
    }

    private static double at(double[] values, int amplifier) {
        return values[Math.max(0, Math.min(values.length - 1, amplifier))];
    }

    @Override
    public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
    }
}
