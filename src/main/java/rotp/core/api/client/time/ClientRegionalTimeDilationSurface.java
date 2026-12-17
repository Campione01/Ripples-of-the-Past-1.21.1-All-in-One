package rotp.core.api.client.time;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Narrow client surfaces that can consume a regional time-dilation factor. TIMER slows all of the local client's
 * ticks; PARTICLE and SOUND factors are against real time, so a particle only gets what the timer does not give it.
 */
@OnlyIn(Dist.CLIENT)
public enum ClientRegionalTimeDilationSurface {
	TIMER,
	PARTICLE,
	SOUND
}
