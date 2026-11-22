package rotp.core.mixin.fate;

import java.util.UUID;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.entity.projectile.Projectile;

/** Who made it, as it keeps it: its owner's UUID even when the owner is gone from its level (a fate's attacker). */
@Mixin(Projectile.class)
public interface ProjectileOwnerFateAccessor {

	@Nullable
	@Accessor("ownerUUID")
	UUID jojo_ripples$fateOwnerUuid();
}
