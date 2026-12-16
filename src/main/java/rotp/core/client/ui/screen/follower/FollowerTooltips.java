package rotp.core.client.ui.screen.follower;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.OrderView;
import rotp.core.impl.stands.goldexperience.client.GoldExperienceLifeformsScreen;
import rotp.core.impl.stands.goldexperience.client.LifeformTooltip;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/**
 * The follower panels' row tooltips, vanilla's as the lifeform menu's: all the row cannot fit (its Stand, the points it
 * holds, its health, where it is, its orders, and what limits it).
 */
final class FollowerTooltips {
	private static final String TEXT = FollowerControls.TEXT;
	/** A row title's kind name, after its own name: vanilla's grey. */
	static final int KIND = 0xAAAAAA;

	private FollowerTooltips() {}

	/**
	 * A row's tooltip, {@code elapsed} ticks after the row came: its title, its Stand and Resolve, the life points it holds
	 * (a lifeform's: until it turns permanent, a gene copy's until it turns back), its health, {@code place}, its orders
	 * one a line, that it follows and its mode, and last what limits it: too far for orders, or, for a permanent
	 * lifeform, that its Remove only takes it off the panel.
	 */
	static List<Component> row(FollowerRow row, long elapsed, Component title, Function<ResourceLocation, Component> standName,
			Component place) {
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
		Component limit = limit(row);
		if (limit != null) {
			lines.add(limit);
		}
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

	/** What the row cannot do: a permanent lifeform may only be taken off the panel, one away takes no orders; else null. */
	@Nullable
	static Component limit(FollowerRow row) {
		if (row.permanent()) {
			return Component.translatable(TEXT + "forget.tooltip");
		}
		if (!row.loaded()) {
			return Component.translatable(TEXT + "tooltip.away");
		}
		return null;
	}

	/** The rows' tooltips in vanilla's colours, as the lifeform menu's: the title white, the rest grey. */
	static List<Component> colored(List<Component> lines) {
		List<Component> colored = new ArrayList<>(lines.size());
		for (int i = 0; i < lines.size(); i++) {
			colored.add(lines.get(i).copy().withStyle(i == 0 ? ChatFormatting.WHITE : ChatFormatting.GRAY));
		}
		return colored;
	}
}
