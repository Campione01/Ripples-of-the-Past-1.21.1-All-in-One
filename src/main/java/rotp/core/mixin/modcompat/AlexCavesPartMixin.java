package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.entity.PartEntity;
import rotp.core.api.damage.LimitBreakingHits;

/** Alex's Caves limbs normally only send the client's melee message. Stand attacks originate on the server. */
@Pseudo
@Mixin(targets = {
		"com.github.alexmodguy.alexscaves.server.entity.util.ACMultipartEntity",
		"com.github.alexmodguy.alexscaves.server.entity.living.HullbreakerPartEntity",
		"com.github.alexmodguy.alexscaves.server.entity.living.MagnetronPartEntity",
		"com.github.alexmodguy.alexscaves.server.entity.living.SauropodPartEntity",
		"com.github.alexmodguy.alexscaves.server.entity.living.TremorzillaPartEntity"
}, remap = false)
abstract class AlexCavesPartMixin {
	@Inject(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", at = @At("HEAD"), cancellable = true, require = 0)
	private void jojo_ripples$serverHit(DamageSource source, float amount, CallbackInfoReturnable<Boolean> ci) {
		PartEntity<?> part = (PartEntity<?>) (Object) this;
		if (part.level().isClientSide() || !LimitBreakingHits.isStandModHit(source)) return;
		Entity parent = part.getParent();
		// A nonliving machine counts hits without a hurt cooldown. Leave the player's own
		// blow to its client message even when the melee source was converted by Armament.
		if (!(parent instanceof LivingEntity) && source.getDirectEntity() instanceof Player
				&& (source.is(DamageTypes.PLAYER_ATTACK) || source instanceof LimitBreakingHits.Attribution)) return;
		if (parent == null || part.isInvulnerableTo(source)) {
			ci.setReturnValue(false);
			return;
		}
		// These four parts extend PartEntity directly. Apply the limb's reduction before
		// the parent applies its own, just as the native relay does.
		String limb = part.getClass().getSimpleName();
		if (("SauropodPartEntity".equals(limb) || "TremorzillaPartEntity".equals(limb))
				&& source.getEntity() != null && parent.isAlliedTo(source.getEntity())) {
			ci.setReturnValue(false);
			return;
		}
		if (source.is(DamageTypeTags.IS_PROJECTILE)) {
			amount *= switch (limb) {
				case "HullbreakerPartEntity", "TremorzillaPartEntity" -> 0.35F;
				case "SauropodPartEntity" -> 0.33F;
				default -> 1F;
			};
		}
		ci.setReturnValue(parent.hurt(source, amount));
	}
}
