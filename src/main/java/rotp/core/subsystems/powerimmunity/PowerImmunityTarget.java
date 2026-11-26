package rotp.core.subsystems.powerimmunity;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import rotp.core.api.power.PowerAbilityScope.Scope;

public interface PowerImmunityTarget {
    boolean rotp$isPowerEffectProtected();
    void rotp$protectPowerEffects(ResourceLocation owner);
    void rotp$unprotectPowerEffects(ResourceLocation owner);

    @Nullable GuardedMotion rotp$guardedMotion();
    GuardedMotion rotp$createGuardedMotion();

    final class GuardedMotion {
        @Nullable public HurtFrame hurt;
        @Nullable public HurtFrame knockback;
    }

    record HurtFrame(Scope scope, @Nullable HurtFrame previous) {}
}
