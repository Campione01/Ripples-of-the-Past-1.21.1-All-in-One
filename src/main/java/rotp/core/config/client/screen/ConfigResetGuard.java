package rotp.core.config.client.screen;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen;
import rotp.core.client.ui.utils.ResetConfirmScreen;
import rotp.core.client.ui.utils.ResetConfirmation;
import rotp.core.core.JojoMod;
import rotp.core.mixin.client.gui.ConfigSectionScreenAccessor;

/**
 * The Reset button of NeoForge's settings page, on the page of a ROTP mod (the core or an add-on that depends on it): it
 * asks first, and the page is reset only on a yes. Other mods' pages are left as they are.
 */
public final class ConfigResetGuard {
	public static final String TITLE = "jojo_ripples.config.neoforge_reset.title";
	public static final String MESSAGE = "jojo_ripples.config.neoforge_reset.confirm";

	private static final Map<String, Boolean> KNOWN = new ConcurrentHashMap<>();

	private ConfigResetGuard() {}

	/** Replaces the page's Reset button, once made, by one that asks. */
	public static void guard(ConfigurationSectionScreen screen) {
		ConfigSectionScreenAccessor access = (ConfigSectionScreenAccessor) (Object) screen;
		Button original = access.rotp$resetButton();
		if (original == null || !isRotp(access.rotp$context().modId())) {
			return;
		}
		access.rotp$setResetButton(Button.builder(original.getMessage(), button -> ResetConfirmation.ask(
				answer -> Minecraft.getInstance().setScreen(new ResetConfirmScreen(screen,
						Component.translatable(TITLE), Component.translatable(MESSAGE), answer)),
				original::onPress)).tooltip(original.getTooltip()).width(original.getWidth()).build());
	}

	public static boolean isRotp(String modId) {
		return KNOWN.computeIfAbsent(modId, id -> isRotp(id, ConfigResetGuard::dependsOnCore));
	}

	/** The core itself, or a mod that depends on it. */
	public static boolean isRotp(String modId, Predicate<String> dependsOnCore) {
		return JojoMod.MOD_ID.equals(modId) || dependsOnCore.test(modId);
	}

	private static boolean dependsOnCore(String modId) {
		return ModList.get().getModContainerById(modId)
				.map(container -> container.getModInfo().getDependencies().stream()
						.anyMatch(dependency -> JojoMod.MOD_ID.equals(dependency.getModId())))
				.orElse(false);
	}
}
