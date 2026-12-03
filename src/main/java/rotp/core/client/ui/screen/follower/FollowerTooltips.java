package rotp.core.client.ui.screen.follower;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.OrderView;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.client.GoldExperienceLifeformsScreen;
import rotp.core.impl.stands.goldexperience.client.LifeformTooltip;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/**
 * The follower panels' tooltips, drawn on paper as the settings screen's and the lifeform menu's: the buttons' (in ink)
 * and a row's, which says all the row cannot fit (its Stand, the points it holds, its health, where it is, its orders, and
 * what a click does).
 */
final class FollowerTooltips {
	private static final String TEXT = FollowerControls.TEXT;

	private FollowerTooltips() {}

	/** A button's words in the paper's ink; the words' own colours stay. */
	static MutableComponent ink(Component text) {
		return Component.empty().withColor(PaperKit.INK & 0xFFFFFF).append(text);
	}

	/** The next tooltip drawn is the paper one. */
	static void paper() {
		TooltipParams.set(TooltipParams.paperStyle(1));
	}

	/**
	 * A row's tooltip, {@code elapsed} ticks after the row came: its title, its Stand and Resolve, the life points it holds
	 * (a lifeform's: until it turns permanent, a gene copy's until it turns back), its health, {@code place}, its orders
	 * one a line, that it follows and its mode, and last what a click does (pick, drop, nothing for one away) or, for a
	 * permanent lifeform, that it is view only.
	 */
	static List<Component> row(FollowerRow row, long elapsed, Component title, Function<ResourceLocation, Component> standName,
			Component place, boolean picked) {
		List<Component> lines = new ArrayList<>();
		lines.add(title);
		ResourceLocation stand = row.standId();
		if (stand != null) {
			lines.add(Component.translatable(TEXT + "tooltip.stand", standName.apply(stand), row.standResolveLevel()));
		}
		if (row.lifeformPoints() > 0 || row.geneCopyTicksLeft() >= 0 || row.permanent()) {
			long copyLeft = row.geneCopyTicksLeft() >= 0 ? Math.max(0L, row.geneCopyTicksLeft() - Math.max(0L, elapsed)) : -1L;
			boolean counts = row.bondLeft() >= 0 && !row.permanent();
			long countedLeft = Math.max(0L, row.bondLeft() - Math.max(0L, elapsed));
			lines.add(GoldExperienceLifeformsScreen.holdsLine(copyLeft, counts, countedLeft, row.lifeformPoints()));
		}
		if (row.maxHealth() > 0) {
			lines.add(Component.translatable(TEXT + "tooltip.health", LifeformTooltip.number(row.health()),
					LifeformTooltip.number(row.maxHealth())));
		}
		lines.add(place);
		for (OrderView order : row.orders()) {
			lines.add(FollowerControls.orderText(order, elapsed));
		}
		Component settings = settingsText(row);
		if (settings != null) {
			lines.add(settings);
		}
		lines.add(hint(row, picked));
		return lines;
	}

	// "Following · Fight", either alone, or nothing
	@Nullable
	private static Component settingsText(FollowerRow row) {
		Component mode = row.mode() != FollowerMode.IDLE ? Component.translatable(row.mode().translationKey()) : null;
		if (!row.follow()) {
			return mode;
		}
		MutableComponent text = Component.translatable(TEXT + "following");
		return mode != null ? text.append(FollowerRosterLine.SEPARATOR).append(mode) : text;
	}

	/** What a click on the row does: pick it or drop it; nothing for one away; a permanent lifeform's is view only. */
	static Component hint(FollowerRow row, boolean picked) {
		if (row.permanent()) {
			return Component.translatable(TEXT + "forget.tooltip");
		}
		if (!row.loaded()) {
			return Component.translatable(TEXT + "tooltip.away");
		}
		return Component.translatable(TEXT + (picked ? "tooltip.unpick" : "tooltip.pick"));
	}

	/** The rows' tooltips in the paper's colours: the title in ink, the rest softer, the hint faint. */
	static List<Component> colored(List<Component> lines) {
		List<Component> colored = new ArrayList<>(lines.size());
		for (int i = 0; i < lines.size(); i++) {
			int color = i == 0 ? PaperKit.INK : i == lines.size() - 1 ? PaperKit.INK_FAINT : PaperKit.INK_SOFT;
			colored.add(lines.get(i).copy().withColor(color & 0xFFFFFF));
		}
		return colored;
	}
}
