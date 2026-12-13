package rotp.core.mixin.timerate;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.subsystems.time.LevelTickRateState;
import rotp.core.subsystems.timestop.TimeStopScheduledTickHold;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;

/** Visit only queues with pending work and reproject only when their effective clock changes. */
@Mixin(LevelTicks.class)
public abstract class LevelTicksRateMixin<T> implements LevelTickRateState.ScheduledTicks, TimeStopScheduledTickHold.Index {
	@Shadow @Final private Long2ObjectMap<LevelChunkTicks<T>> allContainers;
	@Shadow @Final private Long2LongMap nextTickForContainer;
	@Unique @Nullable private ServerLevel jojo_ripples$rateLevel;
	@Unique @Nullable private LevelTimeRates.Channel jojo_ripples$rateChannel;
	@Unique private float jojo_ripples$rate = 1;

	@Override
	public void jojo_ripples$bindTickRate(ServerLevel level, LevelTimeRates.Channel channel) {
		jojo_ripples$rateLevel = level;
		jojo_ripples$rateChannel = channel;
	}

	@Override
	@Nullable
	public ServerLevel jojo_ripples$tickLevel() {
		return jojo_ripples$rateLevel;
	}

	@Override
	public boolean jojo_ripples$isFluidTicks() {
		return jojo_ripples$rateChannel == LevelTimeRates.Channel.FLUID_TICKS;
	}

	@Override
	public void jojo_ripples$ratesChanged(boolean coverageChanged) {
		if (jojo_ripples$rateLevel == null) return;
		float rate = LevelTimeRates.rate(jojo_ripples$rateChannel, jojo_ripples$rateLevel);
		// An opaque scope can change its membership without replacing the Field record.
		if (!coverageChanged && rate == jojo_ripples$rate && !TimeFlowFields.hasFields(jojo_ripples$rateLevel.getServer())) return;
		jojo_ripples$rate = rate;
		for (long key : nextTickForContainer.keySet().toLongArray()) {
			LevelChunkTicks<T> ticks = allContainers.get(key);
			if (ticks != null && ticks.peek() != null) TimeStopScheduledTickHold.clock(ticks).refresh(false);
		}
	}

	@ModifyVariable(method = "schedule", at = @At("HEAD"), argsOnly = true, require = 1)
	private ScheduledTick<T> jojo_ripples$scaleDelay(ScheduledTick<T> tick) {
		LevelChunkTicks<T> ticks = allContainers.get(ChunkPos.asLong(tick.pos()));
		return ticks == null ? tick : TimeStopScheduledTickHold.clock(ticks).schedule(tick);
	}
}
