package rotp.core.client.ui.screen_jojomenu;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

import javax.annotation.Nullable;

import rotp.core.client.ui.utils.PaperInk;
import rotp.core.impl.powers.hamon.HamonData;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;

/**
 * Tab-name tooltip lines of the JoJo menu (1.16 HamonScreen tab tooltips).
 * No client classes here, so gametests can call it.
 */
public final class JojoMenuTabTooltips {
	public static final String TECHNIQUE_AVAILABLE_KEY = "hamon.technique_available";
	public static final int NAME_WIDTH = 170;
	public static final int EXTRA_LINE_WIDTH = 100;

	private JojoMenuTabTooltips() {}

	// black name (Tooltip.splitTooltip width), a coloured part of it inked for the paper, then each extra line split at
	// 100 px like 1.16
	public static <T> List<T> lines(Component name, List<Component> extraLines,
			BiFunction<Component, Integer, List<T>> split) {
		Component black = PaperInk.ink(name.copy().withStyle(ChatFormatting.BLACK), PaperInk.SHEER_TOOLTIP);
		List<T> lines = new ArrayList<>(split.apply(black, NAME_WIDTH));
		for (Component line : extraLines) {
			lines.addAll(split.apply(line, EXTRA_LINE_WIDTH));
		}
		return lines;
	}

	/**
	 * The same lines for vanilla's dark tooltip, as a Hamon window shows them (1.16 HamonScreen): the name in the tooltip's
	 * own white, and a line inked for the paper in the light tone of its colour.
	 */
	public static <T> List<T> vanillaLines(Component name, List<Component> extraLines,
			BiFunction<Component, Integer, List<T>> split) {
		List<T> lines = new ArrayList<>(split.apply(name, NAME_WIDTH));
		for (Component line : extraLines) {
			lines.addAll(split.apply(onDark(line), EXTRA_LINE_WIDTH));
		}
		return lines;
	}

	// the paper's inks that vanish on a dark tooltip: black as white, dark grey as 1.16's grey; any other line as it is
	static Component onDark(Component line) {
		TextColor color = line.getStyle().getColor();
		if (TextColor.fromLegacyFormat(ChatFormatting.BLACK).equals(color)) {
			return line.copy().withStyle(ChatFormatting.WHITE);
		}
		if (TextColor.fromLegacyFormat(ChatFormatting.DARK_GRAY).equals(color)) {
			return line.copy().withStyle(ChatFormatting.GRAY);
		}
		return line;
	}

	// 1.16 HamonTechniqueManager.canLearnNewTechniqueSkill: a free slot whose level is reached
	public static boolean canLearnNewTechniqueSkill(@Nullable HamonData data) {
		if (data == null) {
			return false;
		}
		int learned = data.getLearnedTechniqueSkillCount();
		return learned < HamonData.techniqueSlotsCount() && data.hasTechniqueLevel(learned);
	}

	// 1.16 HamonTechniqueTabGui: italic gray on a dark tooltip; dark gray reads on the paper one
	public static List<Component> hamonTechniqueLines(@Nullable HamonData data) {
		if (!canLearnNewTechniqueSkill(data)) {
			return List.of();
		}
		return List.of(Component.translatable(TECHNIQUE_AVAILABLE_KEY)
				.withStyle(ChatFormatting.ITALIC, ChatFormatting.DARK_GRAY));
	}
}
