package rotp.core.mixin.timeflow;

import java.util.UUID;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;

import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.time.StandProjectileClock;
import rotp.core.api.power.PowerAbilityScope;

@Mixin(Projectile.class)
public abstract class ProjectileOwnerTimeMixin implements StandProjectileClock {
	@Unique private static final String jojo_ripples$STAND_TIME_USER = "JojoStandTimeUser";
	@Unique @Nullable private UUID jojo_ripples$standTimeUser;

	@Override
	@Nullable
	public UUID jojo_ripples$standTimeUser() {
		return jojo_ripples$standTimeUser;
	}

	@Inject(method = "setOwner", at = @At("TAIL"))
	private void jojo_ripples$recordStandClock(@Nullable Entity owner, CallbackInfo ci) {
		if (owner == null) {
			// The first lookup after loading can fail before the owner entity is available.
			return;
		}
		LivingEntity user = owner instanceof StandEntity stand ? stand.getUser() : null;
		var source = PowerAbilityScope.current();
		if (user != null) {
			jojo_ripples$standTimeUser = user.getUUID();
		}
		else if (source != null && source.powerClass() == PowerClass.STAND && source.user() == owner) {
			jojo_ripples$standTimeUser = owner.getUUID();
		}
		else if (!owner.getUUID().equals(jojo_ripples$standTimeUser)) {
			// A lookup of the same owner after loading keeps the saved clock. A different owner replaces it.
			jojo_ripples$standTimeUser = null;
		}
	}

	@Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
	private void jojo_ripples$saveStandClock(CompoundTag tag, CallbackInfo ci) {
		if (jojo_ripples$standTimeUser != null) {
			tag.putUUID(jojo_ripples$STAND_TIME_USER, jojo_ripples$standTimeUser);
		}
	}

	@Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
	private void jojo_ripples$loadStandClock(CompoundTag tag, CallbackInfo ci) {
		jojo_ripples$standTimeUser = tag.hasUUID(jojo_ripples$STAND_TIME_USER)
				? tag.getUUID(jojo_ripples$STAND_TIME_USER) : null;
	}
}
