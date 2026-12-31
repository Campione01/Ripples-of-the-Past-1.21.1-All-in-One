package rotp.core.impl.powers.hamon.sunburst.client;

import java.io.IOException;
import java.io.UncheckedIOException;

import rotp.core.core.JojoMod;

import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

/** The plans for both arm widths, read and worked out beside the render thread when the resources load. */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class SunburstPlans extends SimplePreparableReloadListener<SunburstPlan[]> {
	private static SunburstPlan[] plans;

	private SunburstPlans() {}

	static SunburstPlan of(boolean slim) {
		return plans[slim ? 1 : 0];
	}

	@SubscribeEvent
	public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
		event.registerReloadListener(new SunburstPlans());
	}

	@Override
	protected SunburstPlan[] prepare(ResourceManager resources, ProfilerFiller profiler) {
		try {
			return new SunburstPlan[] { SunburstPlan.load(resources, false), SunburstPlan.load(resources, true) };
		}
		catch (IOException failure) {
			throw new UncheckedIOException("Could not read how an undead body cracks", failure);
		}
	}

	@Override
	protected void apply(SunburstPlan[] read, ResourceManager resources, ProfilerFiller profiler) {
		plans = read;
		// the bodies' own pictures belong to the old ones
		SunburstVisual.clear();
	}
}
