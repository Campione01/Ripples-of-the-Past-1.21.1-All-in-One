package rotp.core.client.phantom;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.api.phantom.PhantomMoment;

/** The moments the local player is shown, as phantoms (the client half of rotp.core.api.phantom.PhantomMoments). */
@OnlyIn(Dist.CLIENT)
public final class PhantomMomentsClient {
	private PhantomMomentsClient() {}

	/** From the network handler, on the client thread. */
	public static void accept(PhantomMoment moment, ResourceLocation look, int leadTicks) {
	}
}
