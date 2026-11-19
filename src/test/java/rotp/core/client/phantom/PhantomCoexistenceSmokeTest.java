package rotp.core.client.phantom;

import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.resources.ResourceLocation;
import rotp.core.api.client.time.ClientEntityClockRates;

/**
 * The core's phantom moments beside another pipeline of phantoms (King Crimson's Epitaph): a clip runs no mod's payload,
 * and a phantom, which has its subject's id, is on no add-on's clock while the core's flag is set.
 */
public final class PhantomCoexistenceSmokeTest {
	private PhantomCoexistenceSmokeTest() {}

	public static void run() {
		check(!PhantomMomentsClient.replays(ClientboundCustomPayloadPacket.class),
				"a mod's payload in a clip would run inside the core's phantom flag");
		check(PhantomMomentsClient.replays(ClientboundSetTimePacket.class), "a game packet of a clip was left out");
		check(PhantomMomentsClient.replays(ClientboundTeleportEntityPacket.class), "a teleport of a clip was left out");

		ClientEntityClockRates.register(ResourceLocation.fromNamespaceAndPath("rotp_test", "phantom_coexistence"),
				entity -> 0.25F);
		check(ClientEntityClockRates.rate(null) == 0.25F, "the test clock rate was not answered");
		PhantomContext.active = true;
		try {
			check(ClientEntityClockRates.rate(null) == 1.0F, "a phantom of a moment took an add-on's clock rate");
			check(ClientEntityClockRates.onClock(null, 10.5F) == 10.5F, "a phantom of a moment left the vanilla clock");
		}
		finally {
			PhantomContext.active = false;
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
