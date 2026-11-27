package rotp.core.client.ui.screen.follower;

import javax.annotation.Nullable;

import rotp.core.api.creature.FollowerRow;
import rotp.core.client.textsymbols.IconSymbols;
import rotp.core.impl.stands.goldexperience.client.GoldExperienceLifeformText;
import rotp.core.impl.stands.goldexperience.client.LifeformPointsMeter;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The first row of a Stand-bearing follower's page: its Stand's own head and name, and under them, for a gene copy, the
 * time it has left and its points, for any other the Stand's Resolve.
 *
 * @param ticksLeft a gene copy's ticks left, counted on by the client since the row came; -1 for no copy
 */
public record FollowerStandLine(ResourceLocation standId, boolean geneCopy, long ticksLeft, int points, int resolve) {
	public static final String TEXT = FollowerControls.TEXT + "stand.";

	/** The row's Stand line, {@code elapsed} ticks after the row came; null for a follower without a Stand. */
	@Nullable
	public static FollowerStandLine of(FollowerRow row, long elapsed) {
		ResourceLocation standId = row.standId();
		if (standId == null) {
			return null;
		}
		long copyTicks = row.geneCopyTicksLeft();
		if (copyTicks >= 0) {
			return new FollowerStandLine(standId, true, Math.max(0L, copyTicks - Math.max(0L, elapsed)), row.lifeformPoints(),
					row.standResolveLevel());
		}
		return new FollowerStandLine(standId, false, -1L, row.lifeformPoints(), row.standResolveLevel());
	}

	/** "Gene · 0:42 left · 8 points", or "Stand Resolve 2". */
	public Component detail() {
		if (geneCopy) {
			return Component.literal(IconSymbols.TIME + " ").append(Component.translatable(TEXT + "gene_copy",
					GoldExperienceLifeformText.age(ticksLeft), LifeformPointsMeter.points(points)));
		}
		return Component.translatable(TEXT + "resolve", resolve);
	}
}
