package rotp.core.api.client.soul;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.SoulAscensionStyle;

import net.minecraft.resources.ResourceLocation;

/**
 * The look of soul descents (rotp.core.api.soul.SoulDescent) on this client, by their source: a source registers the
 * style its descents take, asked each time one is drawn; a source without one takes the player's own setting for the
 * golden ascension. Whatever the style, a look that cannot be drawn falls back: the realistic look to the pixel one, the
 * pixel look to the body shown at once.
 */
public final class SoulDescentStyles {
	public enum Style {
		PIXEL,
		REALISTIC
	}

	private static final Logger LOGGER = LogUtils.getLogger();
	private static final Map<ResourceLocation, Supplier<Style>> STYLES = new LinkedHashMap<>();
	private static final Set<ResourceLocation> FAILED = ConcurrentHashMap.newKeySet();

	private SoulDescentStyles() {}

	public static synchronized void register(ResourceLocation source, Supplier<Style> style) {
		Objects.requireNonNull(source, "source");
		Objects.requireNonNull(style, "style");
		if (STYLES.putIfAbsent(source, style) != null) {
			throw new IllegalStateException("Duplicate soul descent style: " + source);
		}
	}

	/** The style a descent from {@code source} takes now. */
	public static Style styleFor(ResourceLocation source) {
		return resolve(source, ownStyle());
	}

	/** The player's own setting for the golden ascension. */
	public static Style ownStyle() {
		ClientModSettings.Settings settings = ClientModSettings.getSettingsReadOnly();
		SoulAscensionStyle own = settings != null ? settings.soulAscensionStyle : SoulAscensionStyle.DEFAULT;
		return own == SoulAscensionStyle.REALISTIC ? Style.REALISTIC : Style.PIXEL;
	}

	/**
	 * The registered style of {@code source}; {@code own} without one, or when it fails (logged once) or answers nothing.
	 */
	@ApiStatus.Internal
	public static Style resolve(ResourceLocation source, Style own) {
		Supplier<Style> registered = registered(source);
		if (registered == null) {
			return own;
		}
		try {
			Style style = registered.get();
			return style != null ? style : own;
		}
		catch (RuntimeException e) {
			if (FAILED.add(source)) {
				LOGGER.error("Soul descent style of {} failed; the player's own style is used.", source, e);
			}
			return own;
		}
	}

	/**
	 * Whether a registered source's descents take the realistic look now, whatever the player's own setting: the look is
	 * then made ready ahead of them.
	 */
	@ApiStatus.Internal
	public static boolean anyRealistic() {
		for (ResourceLocation source : sources()) {
			if (resolve(source, Style.PIXEL) == Style.REALISTIC) {
				return true;
			}
		}
		return false;
	}

	@Nullable
	private static synchronized Supplier<Style> registered(ResourceLocation source) {
		return STYLES.get(source);
	}

	private static synchronized List<ResourceLocation> sources() {
		return List.copyOf(STYLES.keySet());
	}

	@ApiStatus.Internal
	public static synchronized void unregisterForTests(ResourceLocation source) {
		STYLES.remove(source);
	}
}
