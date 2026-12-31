package rotp.core.client;

import rotp.core.api.power.NativeGifts;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;

/** Client: for whom the world is drawn as under Night Vision without the effect. */
public final class NightVisionView {
	private NightVisionView() {}

	/**
	 * Whether {@code being} sees in the dark by its own nature. The player at this client also sees with the eyes of whoever
	 * they watch as a spectator. The effect itself is not asked.
	 */
	public static boolean seesInTheDark(LivingEntity being) {
		Minecraft minecraft = Minecraft.getInstance();
		return NativeGifts.seesInTheDark(being)
				|| being == minecraft.player && minecraft.getCameraEntity() instanceof LivingEntity watched
						&& NativeGifts.seesInTheDark(watched);
	}
}
