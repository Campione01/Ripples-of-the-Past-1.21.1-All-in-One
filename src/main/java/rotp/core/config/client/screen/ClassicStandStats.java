package rotp.core.config.client.screen;

import java.util.List;
import java.util.function.Function;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.FormattedCharSequence;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.StandStatsRenderer;
import rotp.core.client.ui.StandStatsRenderer.CosmeticStandStats;
import rotp.core.client.ui.StandStatsRenderer.HexagonStandStat;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.client.util.functions.RGBUtil;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandStats.StatWithValue;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.type.StandType;

/**
 * The Stands tab's hexagon and Stand name, as the official settings screen draws them (StandStatsHexagonForScrolleableList
 * and StandNameForScrolleableList, StandoByte, 47ca1ce1). The hexagon reads the stat fields as they are typed.
 */
final class ClassicStandStats {
	// the official renderer's opaque colours: this port's StandStatsRenderer keeps them without alpha
	private static final int WHITE = 0xFFFFFFFF;
	private static final int BLACK = 0xFF000000;

	private ClassicStandStats() {}

	static final class Hexagon extends ClassicWidgets.Piece {
		private final ResourceLocation standId;
		private final @Nullable StandType type;
		private final Function<StatWithValue, Double> shown;

		/** {@code shown} gives the value a stat field shows, or null for a stat the Stand has no field of. */
		Hexagon(ResourceLocation standId, @Nullable StandType type, Function<StatWithValue, Double> shown) {
			super(StandStatsRenderer.statsWidth, StandStatsRenderer.statsHeight);
			this.standId = standId;
			this.type = type;
			this.shown = shown;
		}

		private StandStats stats() {
			StandStats defaults = type != null ? type.getStandStats() : null;
			StandStats.Builder builder = new StandStats.Builder();
			for (StatWithValue stat : StatWithValue.values()) {
				Double value = shown.apply(stat);
				builder.fieldValue(stat, value != null ? value : defaults != null ? defaults.getValue(stat) : 0);
			}
			return builder.build();
		}

		// StandExpSummary.expSummary of every skill, none unlocked, as the official screen counts it
		private float devPotential() {
			if (type == null) {
				return 0;
			}
			int points = 0;
			int remaining = 0;
			for (StandUnlockableSkill skill : type.getUnlockableSkills().values()) {
				remaining++;
				try {
					points += skill.getDevPotentialCosmeticPoints(null, null, false);
				}
				catch (RuntimeException needsAPlayersPower) {
					// a skill that counts from the player's Stand adds nothing here
				}
			}
			if (points == 0) {
				return remaining == 0 ? 0 : 0.001f;
			}
			return (float) points / 300;
		}

		private void convert(CosmeticStandStats override, StandStats stats, float[] statVal, String[] statRank) {
			for (int i = 0; i < statVal.length; i++) {
				HexagonStandStat stat = HexagonStandStat.values()[i];
				statVal[i] = stat == HexagonStandStat.DEV_POTENTIAL ? devPotential() : override.statConvertedValue(stat, null, stats, 0);
				statRank[i] = override.statRankLetter(stat, null, statVal[i]);
			}
		}

		@Override
		public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			Minecraft mc = Minecraft.getInstance();
			CosmeticStandStats override = Access.override(standId);
			StandSkinsLoader skins = StandSkinsLoader.getInstance();
			StandSkin skin = skins != null ? skins.getDefaultSkin(standId) : null;
			int hexagonColor = skin != null ? FastColor.ARGB32.color(191, skin.getColor()) : FastColor.ARGB32.color(127, BLACK);
			StandStats stats = stats();

			float[] statVal = new float[6];
			String[] statRank = new String[6];
			try {
				convert(override, stats, statVal, statRank);
			}
			catch (RuntimeException needsAPlayersPower) {
				// an add-on's panel may read the player's Stand, which a settings screen has none of
				override = CosmeticStandStats.DEFAULT;
				convert(override, stats, statVal, statRank);
			}

			float xCenter = x + StandStatsRenderer.statsWidth / 2f;
			float yCenter = y + StandStatsRenderer.statsHeight / 2f;
			int w = StandStatsRenderer.statsWidth;
			int h = StandStatsRenderer.statsHeight;
			PoseStack poseStack = graphics.pose();
			poseStack.pushPose();

			// circles
			BlitFloat.blit(poseStack, mc, StandStatsRenderer.STAND_STATS_UI, x, y, w, h, 0, 0, 0, w, h, 512, 512, WHITE);
			BlitFloat.blit(poseStack, mc, StandStatsRenderer.STAND_STATS_UI, x, y, w, h, 0, 0, 164, w, h, 512, 512, WHITE);
			BlitFloat.blit(poseStack, mc, StandStatsRenderer.STAND_STATS_UI, x, y, w, h, 0, 256, 164, w, h, 512, 512, WHITE);
			// rotating outer ring effect
			BlitFloat.blit(poseStack, mc, StandStatsRenderer.STAND_STATS_UI, x, y, w, h, 0, 0, 328, w, h, 512, 512, WHITE);
			BlitFloat.blit(poseStack, mc, StandStatsRenderer.STAND_STATS_UI, x, y, w, h, 0, 256, 328, w, h, 512, 512, WHITE);

			poseStack.pushPose();
			poseStack.translate(xCenter, yCenter, 0);
			// scale letters
			for (int i = 1; i < 6; i++) {
				if (StandStatsRenderer.STAT_LETTERS.size() <= i) {
					break;
				}
				graphics.drawString(mc.font, StandStatsRenderer.STAT_LETTERS.get(i), 3.5f, -18.5f - (i - 1) * 9f, WHITE, false);
			}
			poseStack.popPose();

			// stats hexagon
			for (int i = 0; i < statVal.length; i++) {
				statVal[i] = statVal[i] <= 1 ? statVal[i] * 4 : 4 + (statVal[i] - 1) * 3;
				if (statVal[i] > 0) {
					statVal[i] = Math.min(statVal[i] + 1, 20);
				}
				statVal[i] *= 3;
			}
			Access.hexagon(graphics, xCenter, yCenter, statVal, RGBUtil.argbInt(hexagonColor));

			// rank letters on the outer ring
			for (int i = 0; i < statRank.length; i++) {
				HexagonStandStat stat = HexagonStandStat.values()[i];
				float statX = xCenter + stat.x;
				float statY = yCenter + stat.y;
				String letter = statRank[i];
				Component rank = Component.literal(letter).withStyle(ChatFormatting.BOLD);
				int letterWidth = mc.font.width(rank);
				float rankX = statX - letterWidth / 2;
				switch (letter) {
					case "∅" -> StandStatsRenderer.renderLetterFromTex(poseStack, WHITE, rankX, statY, 0, 504);
					case "∞" -> StandStatsRenderer.renderLetterFromTex(poseStack, WHITE, rankX, statY, 12, 504);
					case StandStatsRenderer.REFERENCE_MARK -> StandStatsRenderer.renderLetterFromTex(poseStack, WHITE, rankX, statY, 24, 504);
					default -> graphics.drawString(mc.font, rank.getVisualOrderText(), rankX, statY, WHITE, false);
				}
				// stat name tooltip
				if (mouseX >= statX - letterWidth / 2 && mouseX <= statX + letterWidth / 2 && mouseY >= statY && mouseY <= statY + mc.font.lineHeight
						&& mc.screen != null) {
					List<FormattedCharSequence> tooltip = override.statTooltip(stat, mc, null);
					mc.screen.setTooltipForNextRenderPass(tooltip);
					TooltipParams.set(TooltipParams.paperStyle(1));
				}
			}
			poseStack.popPose();
		}
	}

	/** The Stand's name in its skin's colour, its icon before it. */
	static final class StandName extends ClassicWidgets.TextLine {
		private final @Nullable GuiIcon icon;

		StandName(Component name, int color, @Nullable GuiIcon icon) {
			super(name, ClassicWidgets.Align.LEFT, color);
			this.icon = icon;
		}

		static StandName of(Component name, ResourceLocation standId, @Nullable GuiIcon icon) {
			StandSkinsLoader skins = StandSkinsLoader.getInstance();
			StandSkin skin = skins != null ? skins.getDefaultSkin(standId) : null;
			return new StandName(name, skin != null ? skin.getColor() : ClassicWidgets.WHITE, icon);
		}

		@Override
		public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			PoseStack poseStack = graphics.pose();
			poseStack.pushPose();
			poseStack.translate(20, 4, 0);
			super.render(graphics, mouseX, mouseY, partialTick);
			poseStack.popPose();
			if (icon != null) {
				icon.render(poseStack, x, y);
			}
		}
	}

	// the renderer's own lookup of an add-on's stats panel and its hexagon fill, which it keeps to itself and its kin
	private static final class Access extends StandStatsRenderer {
		static CosmeticStandStats override(ResourceLocation standId) {
			return OVERRIDE_STAT.getOrDefault(standId, CosmeticStandStats.DEFAULT);
		}

		static void hexagon(GuiGraphics graphics, float xCenter, float yCenter, float[] r, int[] argb) {
			fillHexagon(graphics, xCenter, yCenter, r[0], r[1], r[2], r[3], r[4], r[5], argb[1], argb[2], argb[3], argb[0]);
		}
	}
}
