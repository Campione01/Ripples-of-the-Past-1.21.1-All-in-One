package rotp.core.mixin.client.phantom;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.LevelEntityGetter;
import rotp.core.client.phantom.PhantomContext;
import rotp.core.client.phantom.PhantomMomentsClient;

/**
 * The level of the client while the phantoms of a moment are handled: an entity a packet of its clip makes goes to the
 * moment's phantoms and not into the level, a removal takes a phantom and never the entity of the world that has its id,
 * and lookups answer with the phantoms first. Dead while the core's flag is false.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelPhantomMixin {
	@Inject(method = "addEntity(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$phantomAdd(Entity entity, CallbackInfo ci) {
		if (!PhantomContext.active) {
			return;
		}
		if (PhantomMomentsClient.adopt(entity)) {
			ci.cancel();
		}
	}

	@Inject(method = "removeEntity(ILnet/minecraft/world/entity/Entity$RemovalReason;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$phantomRemove(int entityId, Entity.RemovalReason reason, CallbackInfo ci) {
		if (!PhantomContext.active) {
			return;
		}
		PhantomMomentsClient.discard(entityId);
		ci.cancel();
	}

	@Inject(method = "getEntities()Lnet/minecraft/world/level/entity/LevelEntityGetter;", at = @At("RETURN"), cancellable = true)
	private void jojo_ripples$phantomEntities(CallbackInfoReturnable<LevelEntityGetter<Entity>> cir) {
		if (!PhantomContext.active) {
			return;
		}
		cir.setReturnValue(PhantomMomentsClient.over(cir.getReturnValue()));
	}
}
