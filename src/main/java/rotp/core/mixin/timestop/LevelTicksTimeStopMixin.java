package rotp.core.mixin.timestop;

import java.util.function.BiConsumer;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.core.api.time.TimeFlowFields;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.time.LevelTickRateState;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.CommandBlock;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;

/** A callback earlier in the same vanilla batch can start a stop after collection. Keep the original tick. */
@Mixin(LevelTicks.class)
public abstract class LevelTicksTimeStopMixin<T> {
	@WrapOperation(method = "runCollectedTicks", at = @At(value = "INVOKE",
			target = "Ljava/util/function/BiConsumer;accept(Ljava/lang/Object;Ljava/lang/Object;)V"))
	@SuppressWarnings("unchecked")
	private void jojo_ripples$beforeRun(BiConsumer<BlockPos, T> ticker, Object pos, Object type, Operation<Void> original,
			@Local ScheduledTick<T> tick) {
		ServerLevel level = ((LevelTickRateState.ScheduledTicks) this).jojo_ripples$tickLevel();
		if (level == null) {
			original.call(ticker, pos, type);
			return;
		}
		ChunkPos chunk = new ChunkPos(tick.pos());
		if (TimeFlowFields.isStill(level, chunk)
				|| !(type instanceof CommandBlock) && level.hasData(ModDataAttachmentTypes.TIME_STOP.get())
				&& level.getData(ModDataAttachmentTypes.TIME_STOP.get()).isTimeStopped(chunk)) {
			((LevelTicks<T>) (Object) this).schedule(tick);
			return;
		}
		original.call(ticker, pos, type);
	}
}
