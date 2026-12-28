package rotp.addons.anubis.strike;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.api.BladeCoat;
import rotp.addons.anubis.api.LentInfusion;
import rotp.addons.anubis.api.Wielder;
import rotp.core.JojoModConfig;
import rotp.core.api.interplay.Elements;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandSpecials;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

final class MagiciansRedBond extends LentInfusion {
    private static final float FLAME_DAMAGE = 1;
    private static final float MAX_DAMAGE = 4;

    MagiciansRedBond() {
        super("flame", ModStands.MAGICIANS_RED.get(), BladeCoat.Kind.FLAME);
    }

    @Override
    protected float cost(StandPower power) {
        return power.getAbility("fireball").getStaminaCost(power);
    }

    @Override
    public float armourPassed() {
        return 0.15F;
    }

    @Override
    public void onStroke(Wielder wielder, LivingEntity struck) {
        if (!struck.fireImmune() && !PowerEffectImmunity.isImmune(struck, wielder.holder(), PowerEffectImmunity.Kind.STATE)) {
            DamageUtil.setOnFire(struck, 2 * StandSpecials.MR_BURN_SECONDS.ticksFor(wielder.body()), true);
        }
    }

    private static boolean hasIt(Wielder wielder) {
        return wielder.lent() && wielder.body() instanceof StandEntity stand && ModStands.MAGICIANS_RED.getId().equals(stand.getStandType());
    }

    @Override
    public void onBlow(Wielder wielder, LivingEntity struck) {
        if (!hasIt(wielder) || !(wielder.body() instanceof StandEntity stand) || !stand.canAttackEntity(struck)
                || PowerEffectImmunity.isImmune(struck, wielder.holder(), PowerEffectImmunity.Kind.VITALS)) {
            return;
        }
        float scale = JojoModConfig.getCommonConfigInstance(false).standDamageMultiplier.get().floatValue();
        var fire = Elements.source(struck, ModDamageTypes.STAND_FIRE, wielder.holder(), stand);
        DamageUtil.dealDamageAndSetOnFire(struck,
                target -> DamageUtil.hurtThroughInvulTicks(target, fire, Math.min(MAX_DAMAGE, FLAME_DAMAGE * scale)),
                StandSpecials.MR_BURN_SECONDS.ticksFor(stand), true);
    }
}
