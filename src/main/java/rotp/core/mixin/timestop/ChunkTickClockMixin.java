package rotp.core.mixin.timestop;

import java.util.Optional;
import java.util.function.Function;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.core.subsystems.timestop.TimeStopScheduledTickHold;

import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.ScheduledTick;

@Mixin(LevelChunkTicks.class)
public abstract class ChunkTickClockMixin<T> implements TimeStopScheduledTickHold.Queue<T> {
	@Unique private TimeStopScheduledTickHold<T> jojo_ripples$clock;

	@Override
	@SuppressWarnings("unchecked")
	public TimeStopScheduledTickHold<T> jojo_ripples$clock() {
		if (jojo_ripples$clock == null) {
			jojo_ripples$clock = new TimeStopScheduledTickHold<>((LevelChunkTicks<T>) (Object) this);
		}
		return jojo_ripples$clock;
	}

	@Inject(method = "removeIf", at = @At("RETURN"))
	private void jojo_ripples$forgetCancelledTicks(CallbackInfo ci) {
		if (jojo_ripples$clock != null) jojo_ripples$clock.prune();
	}

	@Inject(method = "poll", at = @At("RETURN"))
	private void jojo_ripples$onPoll(CallbackInfoReturnable<ScheduledTick<T>> cir) {
		if (jojo_ripples$clock != null && cir.getReturnValue() != null) {
			jojo_ripples$clock.removed(cir.getReturnValue());
		}
	}

	@Inject(method = "save(JLjava/util/function/Function;)Lnet/minecraft/nbt/ListTag;", at = @At("RETURN"))
	private void jojo_ripples$saveClock(long now, Function<T, String> name, CallbackInfoReturnable<ListTag> cir) {
		if (jojo_ripples$clock != null) jojo_ripples$clock.save(cir.getReturnValue(), now, name);
	}

	@Inject(method = "load", at = @At("RETURN"))
	private static <T> void jojo_ripples$loadClock(ListTag rows, Function<String, Optional<T>> parser, ChunkPos pos,
			CallbackInfoReturnable<LevelChunkTicks<T>> cir) {
		if (!rows.isEmpty()) TimeStopScheduledTickHold.clock(cir.getReturnValue()).load(rows, parser);
	}

	@Inject(method = "unpack", at = @At("RETURN"))
	private void jojo_ripples$restoreDeadlines(long now, CallbackInfo ci) {
		if (jojo_ripples$clock != null) jojo_ripples$clock.refresh(true);
	}
}
