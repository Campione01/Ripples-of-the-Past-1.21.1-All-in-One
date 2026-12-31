package rotp.core.client.ui.hud_power;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudSpec;

/**
 * The layout id of an ability HUD element: the core's by the table of its elements, an add-on's as
 * {@code <its mod id>:<its name>} until the add-on gives it one of its own.
 */
final class HudElementIds {
	private static final Map<String, String> CORE = Map.ofEntries(
			Map.entry("controls", CoreHudLayout.SKILL_BAR),
			Map.entry("powerIcon", CoreHudLayout.POWER_ICON),
			Map.entry("resolve_bar", CoreHudLayout.RESOLVE),
			Map.entry("stamina_bar", CoreHudLayout.STAMINA),
			Map.entry("stamina_mini_bar", CoreHudLayout.STAMINA),
			Map.entry("energy_hamon", CoreHudLayout.POWER_ENERGY),
			Map.entry("energy_vampire", CoreHudLayout.POWER_ENERGY),
			Map.entry("energy_zombie", CoreHudLayout.POWER_ENERGY),
			Map.entry("energy_pillarman", CoreHudLayout.POWER_ENERGY),
			Map.entry("energy_held", CoreHudLayout.POWER_ENERGY),
			Map.entry("stand_range", CoreHudLayout.STAND_RANGE),
			Map.entry("stand_finisher", CoreHudLayout.STAND_FINISHER),
			Map.entry("stand_toggles", CoreHudLayout.STAND_TOGGLES),
			Map.entry("leap", CoreHudLayout.LEAP));
	private static final String UNKNOWN_MODULE = "unknown";
	private static final Map<Class<?>, String> MODULES = new ConcurrentHashMap<>();

	private HudElementIds() {}

	static String idOf(HudElement element) {
		String core = CORE.get(element.name);
		if (core != null && isCoreClass(element.getClass())) {
			return core;
		}
		return moduleOf(element) + ":" + path(element.name);
	}

	static String moduleOf(HudElement element) {
		Class<?> type = element.getClass();
		return isCoreClass(type) ? HudSpec.CORE : MODULES.computeIfAbsent(type, unused -> findModule(type, element.name));
	}

	private static boolean isCoreClass(Class<?> type) {
		return type.getName().startsWith("rotp.core.");
	}

	/** Lowercase, with what a resource path may not hold turned into underscores. */
	static String path(@Nullable String name) {
		if (name == null || name.isEmpty()) {
			return "element";
		}
		StringBuilder path = new StringBuilder(name.length());
		for (char c : name.toLowerCase(Locale.ROOT).toCharArray()) {
			boolean plain = c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_' || c == '.' || c == '-' || c == '/';
			path.append(plain ? c : '_');
		}
		return path.toString();
	}

	/** The mod whose jar holds the class; else the longest start of the element's name that is a loaded mod's id. */
	private static String findModule(Class<?> type, @Nullable String name) {
		try {
			String moduleName = type.getModule().getName();
			if (moduleName != null) {
				for (IModFileInfo file : ModList.get().getModFiles()) {
					if (moduleName.equals(file.getFile().getSecureJar().name()) && !file.getMods().isEmpty()) {
						return file.getMods().get(0).getModId();
					}
				}
			}
			String prefix = path(name);
			for (int end = prefix.length(); end > 0; end = prefix.lastIndexOf('_', end - 1)) {
				String candidate = prefix.substring(0, end);
				if (ModList.get().isLoaded(candidate)) {
					return candidate;
				}
			}
		}
		catch (RuntimeException noModList) {
			// outside a running game there is no mod list to ask
		}
		return UNKNOWN_MODULE;
	}
}
