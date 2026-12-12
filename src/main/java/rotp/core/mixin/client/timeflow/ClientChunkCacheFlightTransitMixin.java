package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.ChunkPos;
import rotp.core.api.control.ClientFlightTransit;

@Mixin(ClientChunkCache.class)
public abstract class ClientChunkCacheFlightTransitMixin implements ClientFlightTransit.CacheView {
	@Unique private ChunkPos jojo_ripples$flightViewCenter = ChunkPos.ZERO;

	@Inject(method = "updateViewCenter", at = @At("RETURN"), require = 1)
	private void jojo_ripples$rememberFlightViewCenter(int x, int z, CallbackInfo ci) {
		jojo_ripples$flightViewCenter = new ChunkPos(x, z);
	}

	@Override
	public ChunkPos rotp$flightTransitViewCenter() {
		return jojo_ripples$flightViewCenter;
	}
}
