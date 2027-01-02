package rotp.addons.tomboftheboom;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.BladeCoat;
import rotp.addons.anubis.api.BladeInfusions;
import rotp.addons.anubis.api.LentInfusion;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.flight.FlightSetup;
import rotp.addons.anubis.strike.MoveAction;
import rotp.addons.anubis.strike.Stroke;
import rotp.core.api.interplay.Elements;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.util.functions.DamageUtil;

final class AnubisBond extends LentInfusion {
    private AnubisBond() {
        super("magnet", TombOfTheBoomAddon.STAND.get(), BladeCoat.Kind.FILINGS);
    }

    static void register() {
        AnubisBond magnet = new AnubisBond();
        BladeBonds.register(magnet);
        BladeInfusions.register(magnet);
        MagneticMetal.flyingBlade = FlightSetup.FLYING_BLADE.get();
    }

    @Override
    protected float cost(StandPower power) {
        return TombConfig.cost(TombAbility.Move.MARK);
    }

    static void aim(TombStandEntity stand, EntityActionInstance action) {
        LivingEntity user = stand.getUser();
        if (action.ability instanceof MoveAction move && move.id.equals(Stroke.DRAW_SLASH.shape().move())
                && user != null && BladeInfusions.runs(user)) {
            LivingEntity target = Magnetism.drawTarget(user, stand);
            if (target != null) action.standRotationTarget = new ActionTarget(target);
        }
    }

    @Override
    public void onStroke(Wielder wielder, LivingEntity struck) {
        contact(wielder, struck, false, 3);
    }

    @Override
    protected void combinedBlow(Wielder wielder, LivingEntity struck) {
        contact(wielder, struck, true, 3);
    }

    @Override
    public void onBlow(Wielder wielder, LivingEntity struck) {
        contact(wielder, struck, true, 1);
    }

    private static void contact(Wielder wielder, LivingEntity struck, boolean ordinary, int strength) {
        LivingEntity user = wielder.holder();
        if (!wielder.lent() || !(wielder.body() instanceof TombStandEntity stand) || !stand.canAttackEntity(struck)
                || TombCombat.protectedFromMob(user, struck)) return;
        boolean marked = Magnetism.isMarked(user, struck);
        Magnetism.touch(user, struck);
        if (!marked) return;

        var damage = Elements.source(struck, ModDamageTypes.STAND_ATTACK, user, stand);
        if (damage instanceof DamageSourceModified modified) {
            modified.jojo_ripples$setStandPower(stand.getUserPower());
            modified.jojo_ripples$modifyKnockback(0, 0);
        }
        if (ordinary && !PowerEffectImmunity.isImmune(struck, user, PowerEffectImmunity.Kind.VITALS)) {
            DamageUtil.hurtThroughInvulTicks(struck, damage, 1);
        }
        if (!PowerEffectImmunity.isImmune(struck, user, PowerEffectImmunity.Kind.CONTROL)) {
            MagneticMetal.pull(user, struck, stand.position().subtract(struck.position()).normalize().scale(strength * TombConfig.PAIR_POWER.get()));
        }
    }
}
