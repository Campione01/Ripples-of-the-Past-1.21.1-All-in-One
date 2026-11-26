package rotp.core.mixin.power;

import java.util.HashSet;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import rotp.core.subsystems.powerimmunity.PowerImmunityTarget;

@Mixin(Entity.class)
public abstract class PowerImmunityEntityMixin implements PowerImmunityTarget {
    @Unique @Nullable private Set<ResourceLocation> rotp$powerProtectionOwners;
    @Unique @Nullable private GuardedMotion rotp$powerGuardedMotion;

    @Override
    public boolean rotp$isPowerEffectProtected() {
        return rotp$powerProtectionOwners != null;
    }

    @Override
    public void rotp$protectPowerEffects(ResourceLocation owner) {
        if (rotp$powerProtectionOwners == null) {
            rotp$powerProtectionOwners = new HashSet<>();
        }
        rotp$powerProtectionOwners.add(owner);
    }

    @Override
    public void rotp$unprotectPowerEffects(ResourceLocation owner) {
        if (rotp$powerProtectionOwners != null && rotp$powerProtectionOwners.remove(owner)
                && rotp$powerProtectionOwners.isEmpty()) {
            rotp$powerProtectionOwners = null;
            rotp$powerGuardedMotion = null;
        }
    }

    @Override
    @Nullable
    public GuardedMotion rotp$guardedMotion() {
        return rotp$powerGuardedMotion;
    }

    @Override
    public GuardedMotion rotp$createGuardedMotion() {
        if (rotp$powerGuardedMotion == null) {
            rotp$powerGuardedMotion = new GuardedMotion();
        }
        return rotp$powerGuardedMotion;
    }
}
