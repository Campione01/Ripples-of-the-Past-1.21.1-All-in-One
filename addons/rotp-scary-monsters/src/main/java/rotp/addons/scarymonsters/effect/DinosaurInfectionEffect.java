package rotp.addons.scarymonsters.effect;

import java.util.Set;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.neoforge.common.EffectCure;

public final class DinosaurInfectionEffect extends MobEffect {
    public DinosaurInfectionEffect() {
        super(MobEffectCategory.HARMFUL, 0x5E953B, ParticleTypes.SPORE_BLOSSOM_AIR);
    }

    @Override
    public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance instance) {}
}
