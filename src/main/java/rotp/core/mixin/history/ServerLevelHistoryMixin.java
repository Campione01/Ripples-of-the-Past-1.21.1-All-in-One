package rotp.core.mixin.history;

import java.util.stream.Stream;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.subsystems.history.session.EntityLedger;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/**
 * The entities of a newly generated chunk join as any new entity does. The world-history service has to tell them
 * from entities created by the game after a mark: they are part of the terrain, which a rewind leaves.
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelHistoryMixin {

	@Inject(method = "addWorldGenChunkEntities", at = @At("HEAD"))
	private void jojo_ripples$generatedEntitiesBegin(Stream<Entity> entities, CallbackInfo ci) {
		EntityLedger.generated++;
	}

	@Inject(method = "addWorldGenChunkEntities", at = @At("RETURN"))
	private void jojo_ripples$generatedEntitiesEnd(Stream<Entity> entities, CallbackInfo ci) {
		if (EntityLedger.generated > 0) {
			EntityLedger.generated--;
		}
	}
}
