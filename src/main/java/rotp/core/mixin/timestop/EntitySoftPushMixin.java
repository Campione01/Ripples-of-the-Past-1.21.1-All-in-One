package rotp.core.mixin.timestop;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.world.entity.Entity;
import rotp.core.JojoModConfig;
import rotp.core.JojoModConfig.FrozenEntityContact;
import rotp.core.subsystems.timestop.TimeStopState;

@Mixin(Entity.class)
public abstract class EntitySoftPushMixin {
	// Each direction of the vanilla contact applies its own impulse. Keep the impulse on the frozen entity.
	@WrapOperation(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;push(DDD)V"), require = 2)
	private void jojo_ripples$filterFrozenContact(Entity recipient, double x, double y, double z,
			Operation<Void> original, Entity other) {
		Entity self = (Entity) (Object) this;
		Entity contact = recipient == self ? other : self;
		if (!jojo_ripples$suppressesSoftPush(recipient, contact)) {
			original.call(recipient, x, y, z);
		}
	}

	@Unique
	private static boolean jojo_ripples$suppressesSoftPush(Entity recipient, Entity contact) {
		boolean client = recipient.level().isClientSide();
		return JojoModConfig.getCommonConfigInstance(client).frozenEntityContact.get() == FrozenEntityContact.NO_SOFT_PUSHBACK
				&& TimeStopState.hasTimeStopMovement(recipient)
				&& contact.isPushable() && !recipient.canCollideWith(contact) && !contact.canCollideWith(recipient)
				&& (client ? TimeStopState.shouldFreezeClientEntity(contact) : TimeStopState.shouldFreezeOnServer(contact));
	}
}
