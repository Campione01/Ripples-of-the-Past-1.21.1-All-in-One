package rotp.core.mixin.timerate;

import java.util.Map;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.subsystems.time.LevelTickRateState;
import rotp.core.subsystems.time.NaturalFlora;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * The server level's side of the tick rates: random ticks, the delays of scheduled fluid and block ticks, and the extra
 * ticks of a non-living entity (its held-back ticks are refused in ServerLevelTimeStopTickMixin, after stopped time).
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelTickRateMixin implements LevelTickRateState.Holder {
	@Unique private LevelTickRateState jojo_ripples$tickRateState;

	@Override
	public LevelTickRateState jojo_ripples$tickRateState() {
		if (jojo_ripples$tickRateState == null) {
			jojo_ripples$tickRateState = new LevelTickRateState();
		}
		return jojo_ripples$tickRateState;
	}

	@WrapOperation(method = "explode", at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"))
	private Object jojo_ripples$deferPersonalStopExplosionMotion(Map<?, ?> impulses, Object player, Operation<Object> original) {
		// Explosion applies the impulse to the server entity. Send it at release instead of moving its client now.
		return player instanceof Entity entity && EntityTimeRates.isPersonallyFrozen(entity) ? null : original.call(impulses, player);
	}

	@Inject(method = "<init>", at = @At("RETURN"), require = 1)
	private void jojo_ripples$bindScheduledTickRates(CallbackInfo ci) {
		ServerLevel level = (ServerLevel) (Object) this;
		((LevelTickRateState.ScheduledTicks) level.getFluidTicks()).jojo_ripples$bindTickRate(level, LevelTimeRates.Channel.FLUID_TICKS);
		((LevelTickRateState.ScheduledTicks) level.getBlockTicks()).jojo_ripples$bindTickRate(level, LevelTimeRates.Channel.BLOCK_TICKS);
	}

	// Charge the regional budget only after the time-stop check at the method head has let the chunk tick.
	@ModifyVariable(method = "tickChunk", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerLevel;getProfiler()Lnet/minecraft/util/profiling/ProfilerFiller;"),
			argsOnly = true, index = 2, require = 1)
	private int jojo_ripples$scaleRandomTickSpeed(int randomTickSpeed, LevelChunk chunk) {
		ServerLevel level = (ServerLevel) (Object) this;
		int scaled = LevelTickRateState.randomTickSpeed(level, chunk, randomTickSpeed);
		NaturalFlora.randomTicksBegin(scaled, randomTickSpeed);
		return scaled;
	}

	// A section looks up a block once for each of its random ticks. Where another mod has changed that, every random tick of
	// a faster chunk passes for an extra one.
	@Inject(method = "tickChunk", at = @At(value = "INVOKE", target =
			"Lnet/minecraft/world/level/chunk/LevelChunkSection;getBlockState(III)Lnet/minecraft/world/level/block/state/BlockState;"),
			require = 0)
	private void jojo_ripples$nextRandomTick(LevelChunk chunk, int randomTickSpeed, CallbackInfo ci) {
		NaturalFlora.nextRandomTick();
	}

	@Inject(method = "tickChunk", at = @At("RETURN"), require = 1)
	private void jojo_ripples$randomTicksDone(LevelChunk chunk, int randomTickSpeed, CallbackInfo ci) {
		NaturalFlora.randomTicksEnd();
	}

	@Inject(method = "tickNonPassenger", at = @At("TAIL"), require = 1)
	private void jojo_ripples$runExtraEntityTicks(Entity entity, CallbackInfo ci) {
		LevelTickRateState.endEntityTick((ServerLevel) (Object) this, entity);
	}
}
