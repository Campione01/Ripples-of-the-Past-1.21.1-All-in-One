package rotp.core.api.creature;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import rotp.core.subsystems.creature.CoreBondProviders;

import net.minecraft.resources.ResourceLocation;

/**
 * The owner's view of his creatures (owner: 「被玩家創造的生物/轉化的恐龍在未永久存在前在黃體/駭人惡獸玩家眼裏自帶相應主題色輪廓且可穿牆顯示」):
 * a creature whose bond source has a theme colour here is drawn, for its owner only, with an outline of that colour
 * through walls while its bond lasts; while it hides (Disguise) its icon floats over its hiding place instead. Register
 * the colour of a bond source on both sides, before the creatures exist (the mod's constructor).
 */
public final class CreatureOutlines {
	/** Gold Experience's gold. */
	public static final int GOLD_EXPERIENCE_RGB = 0xF5C542;
	private static final Map<ResourceLocation, Integer> THEMES = new ConcurrentHashMap<>();

	static {
		registerTheme(CoreBondProviders.GOLD_EXPERIENCE, GOLD_EXPERIENCE_RGB);
	}

	private CreatureOutlines() {}

	/** @throws IllegalStateException for a bond source that has a colour already */
	public static void registerTheme(ResourceLocation bondSource, int rgb) {
		Objects.requireNonNull(bondSource, "bondSource");
		if (THEMES.putIfAbsent(bondSource, rgb & 0xFFFFFF) != null) {
			throw new IllegalStateException("Duplicate creature outline theme: " + bondSource);
		}
	}

	@Nullable
	public static Integer themeOf(ResourceLocation bondSource) {
		return THEMES.get(bondSource);
	}
}
