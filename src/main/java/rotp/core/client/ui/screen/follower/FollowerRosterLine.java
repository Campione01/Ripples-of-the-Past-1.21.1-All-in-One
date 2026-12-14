package rotp.core.client.ui.screen.follower;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.OrderView;
import rotp.core.client.textsymbols.IconSymbols;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.impl.stands.goldexperience.client.GoldExperienceLifeformText;
import rotp.core.impl.stands.goldexperience.client.GoldExperienceLifeformsScreen;
import rotp.core.impl.stands.goldexperience.client.LifeformPointsMeter;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * What a row of the overall follower panel says under its name, as plain words in their colours (the time icon before a
 * time that counts down), and how its slot looks.
 */
final class FollowerRosterLine {
	private static final String TEXT = FollowerControls.TEXT;
	/** Between two parts of the line. */
	static final String SEPARATOR = " · ";

	record Segment(Component text, int color) {}

	private FollowerRosterLine() {}

	/**
	 * A row's Hamon slot: gold while picked, open while it takes orders, closed for one that cannot (away from its owner,
	 * or a permanent lifeform, view only).
	 */
	static HamonWindow.Slot slot(boolean picked, boolean orderable) {
		return !orderable ? HamonWindow.Slot.CLOSED : picked ? HamonWindow.Slot.CHOSEN : HamonWindow.Slot.OPEN;
	}

	/**
	 * Its age; for a gene copy the time until it turns back into its item, else how long it still counts (in
	 * {@code accent}, with the time icon, and the life points it holds); "permanent"; a Stand-bearer's Resolve (a gene
	 * copy's is in its tooltip); its orders (with their named mode) and countdown, that it follows, its mode;
	 * {@code elapsed} ticks after the row came.
	 */
	static List<Segment> segments(FollowerRow row, long elapsed, int strong, int soft, int accent) {
		List<Segment> segments = new ArrayList<>();
		if (row.age() >= 0) {
			segments.add(new Segment(Component.translatable(TEXT + "age", GoldExperienceLifeformText.age(row.age() + elapsed)),
					soft));
		}
		Component time = timeText(row, elapsed);
		if (time != null) {
			segments.add(new Segment(time, accent));
		}
		if (row.permanent()) {
			segments.add(new Segment(Component.translatable(TEXT + "permanent"), soft));
		}
		if (row.standId() != null && row.geneCopyTicksLeft() < 0) {
			segments.add(new Segment(Component.translatable(FollowerStandLine.TEXT + "resolve", row.standResolveLevel()), soft));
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
	 * The time a row still runs, with the time icon: a gene copy's "gene · 0:42 left · 8 pts" (the lifeform menu's words),
	 * any other bond with an end "counts 4:50", with its life points when it holds some; null for a bond without an end.
	 */
	@Nullable
	static Component timeText(FollowerRow row, long elapsed) {
		if (row.geneCopyTicksLeft() >= 0) {
			String left = GoldExperienceLifeformText.age(Math.max(0L, row.geneCopyTicksLeft() - Math.max(0L, elapsed)));
			return GoldExperienceLifeformsScreen.holdsText("menu.copy", left, row.lifeformPoints(), true);
		}
		if (row.bondLeft() < 0) {
			return null;
		}
		MutableComponent text = Component.literal(IconSymbols.TIME + " ").append(Component.translatable(TEXT + "counts",
				GoldExperienceLifeformText.age(Math.max(0L, row.bondLeft() - Math.max(0L, elapsed)))));
		if (row.lifeformPoints() > 0) {
			text.append(SEPARATOR).append(LifeformPointsMeter.points(row.lifeformPoints()));
		}
		return text;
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
