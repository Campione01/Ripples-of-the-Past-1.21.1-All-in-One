package rotp.addons.ultimate_lifeform.action;

import rotp.core.api.stand.StandUserSize;
import rotp.core.impl.powers.pillarman.abilities.PillarmanSelfDetonationAbility.PillarmanExplosion;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;

/**
 * The core keeps the constructor of its explosion that takes the user's size to itself. As there, the size sets how far
 * the blast reaches, and the radius of the natural size how hard it hits at a given distance.
 */
final class UltimateSelfDetonation extends PillarmanExplosion {
    private final float baseRadius;
    private final float strength;

    UltimateSelfDetonation(Level level, LivingEntity user, DamageSource source, float baseRadius) {
        super(level, user, source, user.getX(), user.getY(), user.getZ(),
                baseRadius * StandUserSize.power(user).moveSizeScale(), true, Explosion.BlockInteraction.DESTROY);
        this.baseRadius = baseRadius;
        this.strength = StandUserSize.power(user).statScale();
    }

    @Override
    public float getEntityDamageAmount(Entity entity, double impact) {
        return (float) ((impact * impact + impact) / 2.0D * 7.0D * (baseRadius * 2.0D) + 1.0D) * strength;
    }
}
