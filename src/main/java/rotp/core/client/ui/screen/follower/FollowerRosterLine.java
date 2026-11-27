package rotp.core.client.ui.screen.follower;

import java.util.ArrayList;
import java.util.List;

import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.OrderView;
import rotp.core.client.textsymbols.IconSymbols;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.client.GoldExperienceLifeformText;

import net.minecraft.network.chat.Component;

/**
 * What a row of the overall follower panel says under its name, as plain words in their colours (the time icon before a
 * time that counts down), and how its portrait's frame looks.
 */
final class FollowerRosterLine {
	private static final String TEXT = FollowerControls.TEXT;
	/** Between two parts of the line. */
	static final String SEPARATOR = " · ";

	record Segment(Component text, int color) {}

	/** The frame's white ring for a picked follower (1.16's chosen ring); a follower away from its owner sinks into its slot. */
	record Look(boolean chosenRing, boolean faded) {}

	private FollowerRosterLine() {}

	static Look look(boolean picked, boolean loaded) {
		return new Look(picked, !loaded);
	}

	/**
	 * Its age, how long it still counts (purple, with the time icon), "permanent", its orders with their countdown, that it
	 * follows, its mode; {@code elapsed} ticks after the row came.
	 */
	static List<Segment> segments(FollowerRow row, long elapsed, int strong, int soft) {
		List<Segment> segments = new ArrayList<>();
		if (row.age() >= 0) {
			segments.add(new Segment(Component.translatable(TEXT + "age", GoldExperienceLifeformText.age(row.age() + elapsed)),
					soft));
		}
		if (row.bondLeft() >= 0) {
			Component counts = Component.translatable(TEXT + "counts",
					GoldExperienceLifeformText.age(Math.max(0L, row.bondLeft() - elapsed)));
			segments.add(new Segment(Component.literal(IconSymbols.TIME + " ").append(counts), PaperKit.ACCENT));
		}
		if (row.permanent()) {
			segments.add(new Segment(Component.translatable(TEXT + "permanent"), PaperKit.INK_FAINT));
		}
		for (OrderView order : row.orders()) {
			segments.add(new Segment(FollowerControls.orderText(order, elapsed), strong));
		}
		if (row.follow()) {
			segments.add(new Segment(Component.translatable(TEXT + "following"), soft));
		}
		if (row.mode() != FollowerMode.IDLE) {
			segments.add(new Segment(Component.translatable(row.mode().translationKey()), soft));
		}
		return segments;
	}

	/**
	 * How many parts, {@code widths} wide, fit between {@code x} and {@code right}, each after the one before and a
	 * separator {@code separator} wide: the first that does not fit ends the line.
	 */
	static int fitting(int[] widths, int x, int right, int separator) {
		int at = x;
		int count = 0;
		for (int i = 0; i < widths.length; i++) {
			int start = i == 0 ? at : at + separator;
			if (start + widths[i] > right) {
				break;
			}
			at = start + widths[i];
			count++;
		}
		return count;
	}
}
