package rotp.addons.speedking;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.BladeCoat;
import rotp.addons.anubis.api.BladeInfusions;
import rotp.addons.anubis.api.LentInfusion;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.speedking.ability.SpeedKingAbility;
import rotp.addons.speedking.entity.SpeedKingEntity;
import rotp.core.api.interplay.Elements;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.DamageUtil;

final class AnubisBond extends LentInfusion {
    private AnubisBond() {
        super("heat", SpeedKingAddon.SPEED_KING.get(), BladeCoat.Kind.HEAT);
    }

    static void register() {
        AnubisBond heat = new AnubisBond();
        BladeBonds.register(heat);
        BladeInfusions.register(heat);
    }

    @Override
    protected float cost(StandPower power) {
        return SpeedKingAbility.Mode.HEAT_INJECTION.staminaCost();
    }

    @Override
    public float armourPassed() {
        return 0.35F;
    }

    @Override
    public void onStroke(Wielder wielder, LivingEntity struck) {
        onBlow(wielder, struck);
    }

    @Override
    public void onBlow(Wielder wielder, LivingEntity struck) {
        if (!wielder.lent() || !(wielder.body() instanceof SpeedKingEntity stand)
                || !stand.canAttackEntity(struck)
                || PowerEffectImmunity.isImmune(struck, wielder.holder(), PowerEffectImmunity.Kind.VITALS)) {
            return;
        }
        var fire = Elements.source(struck, ModDamageTypes.STAND_FIRE, wielder.holder(), stand);
        DamageUtil.dealDamageAndSetOnFire(struck,
                target -> DamageUtil.hurtThroughInvulTicks(target, fire, SpeedKingService.INITIAL_INJECTION_DAMAGE),
                SpeedKingService.INJECTION_FIRE_SECONDS * 20, false);
    }
}
