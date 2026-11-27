package rotp.core.subsystems.timestop;

import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.stand.WorldEffects.Bounds;
import rotp.core.api.stand.WorldEffects.Effect;
import rotp.core.api.stand.WorldEffects.Magnitude;
import rotp.core.api.stand.WorldEffects.Type;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;

/** Publishes ordinary, active time stops from the queried dimension. */
public final class TimeStopWorldEffects {
	private static final int EXTRA_TICKS = 200;

	private TimeStopWorldEffects() {}

	public static void register() {
		WorldEffects.register(JojoMod.MOD_ID, TimeStopWorldEffects::list);
	}

	private static List<Effect> list(ServerLevel level) {
		return level.getExistingData(ModDataAttachmentTypes.TIME_STOP.get())
				.map(state -> state.getInstances().stream()
						.filter(stop -> stop.isActive() && !stop.absolute())
						.map(stop -> toEffect(state, stop)).toList())
				.orElseGet(List::of);
	}

	private static Effect toEffect(TimeStopState state, TimeStopState.Instance stop) {
		return new Effect(Long.toString(state.getMovementSegmentToken(stop)),
				state.getLivingEntityById(stop.userId()), Type.TIME_STOP,
				Component.translatable("effect.jojo_ripples.time_stop"),
				new Magnitude(stop.ticksLeft(), "ticks"),
				new Bounds(0, Math.min((long) stop.ticksLeft() + EXTRA_TICKS,
						TimeStopLifecycleEvent.MAX_TOTAL_TICKS)),
				by -> state.cancelWorldEffect(stop),
				(by, ticks) -> ticks == Math.rint(ticks) && state.alterWorldEffect(stop, ticks.intValue()));
	}
}
