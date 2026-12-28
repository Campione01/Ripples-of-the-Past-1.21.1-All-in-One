package rotp.addons.anubis.api;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.grip.GripView;
import rotp.addons.anubis.grip.Grips;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

/** An infusion paid for in stamina by the user of the Stand holding the blade. */
public abstract class LentInfusion implements BladeInfusion, BladeBond {
    private final String name;
    private final StandType type;
    private final BladeCoat coat;

    protected LentInfusion(String name, StandType type, BladeCoat.Kind kind) {
        this.name = name;
        this.type = type;
        this.coat = new BladeCoat(kind);
    }

    @Override
    public final String name() {
        return name;
    }

    @Override
    public final boolean isThere(LivingEntity holder) {
        StandPower power = StandPower.get(holder);
        if (power == null || power.getPowerType() != type) return false;
        StandEntity stand = power.getSummonedStandEntity();
        if (stand == null || !stand.isAlive()) return false;
        if (holder.level().isClientSide()) {
            GripView view = GripView.of(holder);
            return view != null && view.lentTo().isPresent();
        }
        Grip grip = Grips.of(holder);
        return grip != null && grip.loan() != null && grip.loan().stand().equals(stand.getUUID());
    }

    /** Both effects on one contact. A stronger version of an existing effect can apply it once here. */
    protected void combinedBlow(Wielder wielder, LivingEntity struck) {
        onBlow(wielder, struck);
        onStroke(wielder, struck);
    }

    protected abstract float cost(StandPower power);

    @Override
    public final boolean canPay(LivingEntity holder) {
        StandPower power = StandPower.get(holder);
        return power != null && power.getPowerType() == type && StandAbilityStamina.canPay(power, cost(power));
    }

    @Override
    public final boolean pay(Wielder wielder) {
        StandPower power = StandPower.get(wielder.holder());
        return canPay(wielder.holder()) && power.consumeStamina(StandAbilityStamina.effectiveCost(power, cost(power)));
    }

    @Override
    public final BladeCoat coat(Wielder wielder) {
        return coat;
    }
}
