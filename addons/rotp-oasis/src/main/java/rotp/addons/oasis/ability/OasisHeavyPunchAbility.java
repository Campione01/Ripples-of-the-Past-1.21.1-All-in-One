package rotp.addons.oasis.ability;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.core.customobjects.explosion.CustomExplosion;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

/**
 * One wound-up blow of the wearer's own. All of it is the core's but the sound, for he is no Stand that cries out, and that it
 * leaves his own soft ground whole.
 */
public final class OasisHeavyPunchAbility extends StandEntityHeavyPunchAbility {
    public OasisHeavyPunchAbility(AbilityType<?> type, AbilityId id) {
        super(type, id);
        createActionObj = HeavyPunch::new;
        heavyPunchImpactSound(OasisAddon.HEAVY);
        heavyPunchCrySound(OasisAddon.NO_CRY);
        // as OasisPunchAbility
        standArmsForm(AutoSummonMode.DISABLED);
    }

    private static final class HeavyPunch extends StandEntityHeavyPunch {
        HeavyPunch(EntityActionType ability) {
            super(ability);
        }

        @Override
        protected void hitBlock(ActionTarget target, Level level, StandEntity stand, DamageSource source, float damage, float blastRadius) {
            if (!(stand instanceof OasisControllerEntity oasis) || !oasis.isInOwnGround()) {
                super.hitBlock(target, level, stand, source, damage, blastRadius);
                return;
            }
            // Follows StandEntityHeavyPunch.punchBlock as it runs while Stands may not break blocks; that switch cannot be answered here.
            Vec3 at = Vec3.atCenterOf(target.getBlockPos()).add(Vec3.atLowerCornerOf(target.getFace().getNormal()).scale(0.6));
            CustomExplosion.explode(new HeavyPunchExplosion(level, stand, target, stand.getLookAngle(),
                    stand.blockBlastSource(makeBlastDamageSource()), at.x, at.y, at.z, blastRadius, false, Explosion.BlockInteraction.KEEP)
                    .aoeDamage(calcExplosionDamage(stand)));
        }
    }
}
