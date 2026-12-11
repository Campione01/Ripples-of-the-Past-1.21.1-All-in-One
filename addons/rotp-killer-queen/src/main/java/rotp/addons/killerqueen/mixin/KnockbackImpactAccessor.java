package rotp.addons.killerqueen.mixin;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import rotp.core.mechanics.KnockbackCollisionImpact;
import net.minecraft.world.entity.LivingEntity;

/**
 * Who flung a body: the core credits a flung body's crash to the body itself (1.16's EntityDamageSource), so Bites the
 * Dust reads the thrower from its impact. Null for an impact loaded from a save or brought back by a rewind.
 */
@Mixin(value = KnockbackCollisionImpact.class, remap = false)
public interface KnockbackImpactAccessor {
    @Accessor("attacker")
    @Nullable
    LivingEntity killerQueen$thrower();
}
