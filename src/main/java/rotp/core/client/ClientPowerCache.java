package rotp.core.client;

import java.util.Arrays;

import javax.annotation.Nullable;
import org.jetbrains.annotations.ApiStatus;

import rotp.core.client.input.StandVanillaClickInput;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.AvailableAbilities;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public class ClientPowerCache {

	@SubscribeEvent
	public static void onFrame(RenderFrameEvent.Pre event) {
		cache(Minecraft.getInstance());
	}
	
	private static void cache(Minecraft mc) {
		if (clearIfDisconnected(mc)) {
			return;
		}
		if (!mc.isPaused()) {
			clear();
			if (mc.player != null) {
				for (int i = 0; i < PowerClass.VALUES.length; i++) {
					PowerClass<?> powerClass = PowerClass.VALUES[i];
					// XXX only re-cache power when the object changes (it's not that often)
					Power<?> power = powerClass.get(mc.player);
					if (power != null) {
						powersCache[i] = power;
					}
				}
			}
		}
		
		if (mc.player != null) {
			for (int i = 0; i < PowerClass.VALUES.length; i++) {
				Power<?> power = powersCache[i];
				if (power != null) {
					availableAbilitiesCache[i] = power.updateAvailableMoves();
					StandVanillaClickInput.movesGiveWayToTheItem(power, availableAbilitiesCache[i]);
				}
			}
		}
	}

	private static boolean clearIfDisconnected(Minecraft mc) {
		if (mc.gameMode != null && mc.level != null && mc.player != null) {
			return false;
		}
		clear();
		return true;
	}

	private static void clear() {
		Arrays.fill(powersCache, null);
		Arrays.fill(availableAbilitiesCache, null);
	}
	
	@SuppressWarnings("unchecked")
	public static <P extends Power<P>> P getPower(PowerClass<P> powerClass) {
		return (P) powersCache[powerClass.ordinal()];
	}
	
	/**
	 * @param powerClass
	 * @param power Just in case, you don't have to provide it
	 */
	public static AvailableAbilities getAvailableAbilities(PowerClass<?> powerClass, @Nullable Power<?> power) {
		if (clearIfDisconnected(Minecraft.getInstance())) {
			return null;
		}
		int i = powerClass.ordinal();
		if (availableAbilitiesCache[i] == null && power != null) {
			powersCache[i] = power;
			availableAbilitiesCache[i] = power.updateAvailableMoves();
		}
		return availableAbilitiesCache[i];
	}
	
	public static AvailableAbilities getAvailableAbilities(PowerClass<?> powerClass) { return getAvailableAbilities(powerClass, null); }

	/**
	 * The client player's abilities computed again now. A screen that holds the abilities marks them inactive, and the
	 * marks stay in the per-tick cache until the powers' next tick: a press right after the screen closed met them.
	 */
	@ApiStatus.Internal
	public static void recomputeAvailableAbilities() {
		Minecraft mc = Minecraft.getInstance();
		if (clearIfDisconnected(mc)) {
			return;
		}
		for (int i = 0; i < PowerClass.VALUES.length; i++) {
			Power<?> power = PowerClass.VALUES[i].get(mc.player);
			if (power != null) {
				powersCache[i] = power;
				availableAbilitiesCache[i] = power.recomputeAvailableMoves();
				StandVanillaClickInput.movesGiveWayToTheItem(power, availableAbilitiesCache[i]);
			}
		}
	}

	@ApiStatus.Internal
	public static void refreshPower(Power<?> power) {
		if (clearIfDisconnected(Minecraft.getInstance())) {
			return;
		}
		int i = power.getPowerClass().ordinal();
		powersCache[i] = power;
		availableAbilitiesCache[i] = power.updateAvailableMoves();
	}

	private static Power<?>[] powersCache = new Power<?>[PowerClass.values().length];
	private static AvailableAbilities[] availableAbilitiesCache = new AvailableAbilities[PowerClass.values().length];
}
