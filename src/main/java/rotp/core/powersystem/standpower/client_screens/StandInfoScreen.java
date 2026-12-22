package rotp.core.powersystem.standpower.client_screens;

import rotp.core.client.ui.utils.CjkText;
import java.util.List;

import rotp.core.api.client.StandInfoBlocks;
import rotp.core.api.client.StandSkinViews;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.standskin.StandSkinsScreen;
import rotp.core.client.ui.ClassicLook;
import rotp.core.client.ui.StandStatsRenderer;
import rotp.core.client.ui.StandStatsRenderer.CosmeticStandStats;
import rotp.core.client.ui.StandStatsRenderer.HexagonStandStat;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuScreen;
import rotp.core.client.ui.screen_jojomenu.JojoMenuTabs;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.ui.screen_jojomenu.TabCategory;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.PaperConfirmScreen;
import rotp.core.client.ui.utils.PaperInk;
import rotp.core.client.ui.utils.ResetConfirmScreen;
import rotp.core.client.ui.utils.ResetConfirmation;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.ScrollingText;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.client.util.functions.ShortenText;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.JojoModConfig;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.network.c2s.ClStandEjectPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.OOPMoment;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;

public class StandInfoScreen extends Screen implements IJojoMenuScreen {
	public static final ResourceLocation WINDOW = JojoMod.resLoc("textures/gui/paper_style/empty3.png");
	
	protected ResourceLocation texture;
	protected TabCategory category;
	protected Tab tab;
	
	protected StandPower standData;
	protected StandSkin standSkin;
	protected StandSkinsScreen.SkinView standRender;
	protected int tickCount = 0;
	public static int rand;
	// the description's box under the model, its floor where the text always ended (y + 220)
	private static final int DESCRIPTION_TOP = 160;
	private static final int DESCRIPTION_HEIGHT = 61;
	private static final int DESCRIPTION_WIDTH = 200;
	private final ScrollingText description = new ScrollingText(0, 0, DESCRIPTION_WIDTH + 10, DESCRIPTION_HEIGHT);
	private final ScrollGrip descriptionGrip = new ScrollGrip(description.scrolling, 6);
	private String descriptionShown;
	private final HoverTip hoverTip = HoverTip.onPaper();
	// the add-ons' blocks that show this frame: they place the model as well as themselves
	private List<StandInfoBlocks.Block> shownBlocks = List.of();
	// drawn by render over the page, which is drawn over the screen's own widgets
	private AbstractWidget ejectButton;

	public StandInfoScreen(TabCategory category, Tab tab) {
		this(category, tab,
				JojoMenuTabs.getPowerForMenu(PowerClass.STAND));
	}

	public StandInfoScreen(
			TabCategory category,
			Tab tab,
			StandPower standData) {
		super(Component.empty());
		this.category = category;
		this.tab = tab;
		this.standData = standData;
		this.texture = JojoMod.resLoc("textures/gui/paper_style/stand_stats.png");
		StandInfoScreen.rand = Math.abs(OOPMoment.RANDOM.nextInt());
	}
	
	@Override
	public void init() {
		super.init();
		if (standData != null && standData.hasPower()) {
			standSkin = StandSkinsLoader.getInstance().getSkin(standData);
			standRender = StandSkinViews.create(standData.getPowerType(), standSkin, null, 0, 0, 0, 0, 0, true);
		}
		Component ejectLabel = Component.translatable(StandEjectButton.TEXT + "button");
		int[] at = StandEjectButton.bounds(getWindowX(this), getWindowY(this), font.width(ejectLabel));
		ejectButton = addWidget(ClassicLook.on()
				? Button.builder(ejectLabel, button -> askEject()).bounds(at[0], at[1], at[2], at[3]).build()
				: new PaperKit.Action(at[0], at[1], at[2], at[3], ejectLabel, this::askEject));
		ejectButton.visible = ejectShown();
	}

	private boolean ejectShown() {
		return StandEjectButton.shown(JojoModConfig.getCommonConfigInstance(true).playersCanEjectStandDisc.get(),
				standData != null && standData.hasPower(), standData != null && standData.getUser() == minecraft.player);
	}

	// the player's yes closes the menu, so that the answer shows on the action bar
	private void askEject() {
		ResourceLocation standId = standData.getStandInstance().map(StandInstance::getStandId).orElse(null);
		if (standId == null) {
			return;
		}
		Component title = Component.translatable(StandEjectButton.TEXT + "title");
		Component question = Component.translatable(StandEjectButton.TEXT + "confirm");
		Component yes = Component.translatable(StandEjectButton.TEXT + "confirm_button");
		ResetConfirmation.ask(answer -> minecraft.setScreen(ClassicLook.on()
						? new ResetConfirmScreen(this, title, question, yes, answer)
						: new PaperConfirmScreen(this, title, question, yes, answer)),
				() -> {
					minecraft.setScreen(null);
					PacketDistributor.sendToServer(new ClStandEjectPacket(standId));
				});
	}

	@Override
	public TabCategory getTabCategory() {
		return category;
	}

	@Override
	public Tab getTab() {
		return tab;
	}
	
	@Override
	public void tick() { this.tickCount++; }

	@Override
	public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float p_283123_) {
		super.render(guiGraphics, mouseX, mouseY, p_283123_);

		int x = getWindowX(this);
		int y = getWindowY(this);
		int width = getWindowWidth();
		int height = getWindowHeight();
		BlitFloat.blit(guiGraphics.pose(), Minecraft.getInstance(), texture, 
				x, y, width, height, 0, 
				0, 0, width, height, 256, 256, 
				BlitFloat.NO_TINT);

		shownBlocks = StandInfoBlocks.visible();
		ejectButton.visible = ejectShown();
		if (standData != null && standData.hasPower()) {
			renderContents(standData, guiGraphics, mouseX, mouseY,
					minecraft.player, true, true, true);
		}
		renderBlocks(guiGraphics, x, y, mouseX, mouseY);
		ejectButton.render(guiGraphics, mouseX, mouseY, p_283123_);

		renderTabs(guiGraphics, this);
		renderTabTooltip(guiGraphics, this, mouseX, mouseY);
		hoverTip.render(guiGraphics, font, mouseX, mouseY);
	}

	// the add-ons' blocks about the player, cut at the area's edges
	private void renderBlocks(GuiGraphics guiGraphics, int x, int y, int mouseX, int mouseY) {
		List<StandInfoBlocks.Block> blocks = shownBlocks;
		if (blocks.isEmpty()) return;
		int[] heights = new int[blocks.size()];
		for (int i = 0; i < heights.length; i++) {
			heights[i] = blocks.get(i).height(StandInfoBlocks.WIDTH);
		}
		int[] tops = StandInfoBlocks.tops(heights);
		int left = x + StandInfoBlocks.X;
		int top = y + StandInfoBlocks.Y;
		int areaHeight = StandEjectButton.blocksHeight(ejectButton.visible);
		guiGraphics.enableScissor(left, top, left + StandInfoBlocks.WIDTH, top + areaHeight);
		for (int i = 0; i < heights.length && tops[i] < areaHeight; i++) {
			StandInfoBlocks.Block block = blocks.get(i);
			int blockTop = top + tops[i];
			int blockHeight = Math.min(heights[i], areaHeight - tops[i]);
			block.render(guiGraphics, font, left, blockTop, StandInfoBlocks.WIDTH, mouseX, mouseY);
			if (mouseX >= left && mouseX < left + StandInfoBlocks.WIDTH && mouseY >= blockTop && mouseY < blockTop + blockHeight) {
				List<Component> says = block.hover(mouseX, mouseY);
				if (!says.isEmpty()) {
					hoverTip.offer(says, left, blockTop, StandInfoBlocks.WIDTH, blockHeight, mouseX, mouseY, () -> says);
				}
			}
		}
		guiGraphics.disableScissor();
	}
	
	protected void renderContents(StandPower power, GuiGraphics guiGraphics, int mouseX, int mouseY,
			LivingEntity user, boolean knownStand, boolean knownUser, boolean knownStats) {
		PoseStack poseStack = guiGraphics.pose();
		
		int x = getWindowX(this);
		int y = getWindowY(this);
		int width = getWindowWidth();
		int height = getWindowHeight();
		
		StandType standType = power.getPowerType();
		StandStats stats = standType.getStandStats();
		float statLeveling = power.getStatsDevelopment();
		CosmeticStandStats override = CosmeticStandStats.getHandler(power);

		float[] statVal = new float[6];
		String[] statRank = new String[6];

		for (int i = 0; i < statVal.length; i++) {
			HexagonStandStat stat = HexagonStandStat.values()[i];
			statVal[i] = override.statConvertedValue(stat, power, stats, statLeveling);
			statRank[i] = override.statRankLetter(stat, power, statVal[i]);
		}

		// stand name and user
		Component standName = PaperInk.ink(Component.translatable("jojo_ripples.stand_stat.stand_name",
				knownStand ? nameOnWhite(override, power) : Component.translatable("multiplayer.status.unknown")), PaperInk.WINDOW);
		Component standUser = PaperInk.ink(Component.translatable("jojo_ripples.stand_stat.stand_user",
				knownUser ? user.getDisplayName() : Component.translatable("multiplayer.status.unknown")), PaperInk.WINDOW);
		int standNameX = x + (width - minecraft.font.width(standName)) / 2;
		int standUserX = x + (width - minecraft.font.width(standUser)) / 2;
		guiGraphics.drawString(minecraft.font, standName, standNameX, y + 9, 0xFF000000, false);
		guiGraphics.drawString(minecraft.font, standUser, standUserX, y + 20, 0xFF000000, false);

//		if (knownStand) {
//			GuiIcon standIcon = override.standIcon(power);
//			if (standIcon != null) {
//				standIcon.render(poseStack, x + statsWidth - 18 - width, standIconY);
//			}
//		}
//
//		if (knownUser) {
//			ClientUtil.renderEntityFace(poseStack, x + statsWidth - 18 - width, userIconY, user);
//		}

		// stand stats
		for (int i = 0; i < statRank.length; i++) {
			HexagonStandStat stat = HexagonStandStat.values()[i];
			String statRankLetter = knownStats ? statRank[i] : "?";

			Component statName = ((MutableComponent) ShortenText.shortenIfAble(stat.name));
			Component rank = Component.literal(statRankLetter).withStyle(ChatFormatting.BOLD);
			int statNameWidth = minecraft.font.width(statName);
			int letterWidth = minecraft.font.width(rank);
			int letterColor = 0xFF000000;
			
			int statBoxWidth = 74;
			int statBoxHeight = 14;
			
			float statCenterX = x + 41 + i % 3 * statBoxWidth;
			float statX = statCenterX - (statNameWidth + letterWidth) / 2;
			float statY = y + 35 + (i >= 3 ? 1 : 0) * statBoxHeight;
			float rankX = statX + statNameWidth;

			guiGraphics.drawString(minecraft.font, statName, 
					(int) statX, (int) statY, letterColor, false);
			
			switch (statRankLetter) {
			case "∅":
				letterWidth = 9;
				StandStatsRenderer.renderLetterFromTex(poseStack, letterColor, rankX, statY, 0, 504);
				break;
			case "∞":
				letterWidth = 9;
				StandStatsRenderer.renderLetterFromTex(poseStack, letterColor, rankX, statY, 12, 504);
				break;
			case StandStatsRenderer.REFERENCE_MARK:
				letterWidth = 9;
				StandStatsRenderer.renderLetterFromTex(poseStack, letterColor, rankX + 1f, statY, 24, 504);
				break;
			default:
				guiGraphics.drawString(minecraft.font, rank.getVisualOrderText(), 
						rankX, statY, 
						letterColor, false);
			}

			// stat name tooltip
			if (mouseX >= statCenterX - statBoxWidth / 2 && mouseX <= statCenterX + statBoxWidth / 2
					&& mouseY >= statY - (statBoxHeight - minecraft.font.lineHeight) / 2 && mouseY <= statY + (statBoxHeight + minecraft.font.lineHeight) / 2) {
				List<FormattedCharSequence> tooltip = override.statTooltip(stat, minecraft, power);
				minecraft.screen.setTooltipForNextRenderPass(tooltip);
				TooltipParams.set(TooltipParams.paperStyle(1));
			}
		}
		
		
		// stand model; the official page (the classic look) keeps it at the left, the blocks and the eject button in the free
		// part right of it
		if (standRender != null) {
			float partialTick = ClientUtil.partialTick(Minecraft.getInstance().getTimer(), true);
			standRender.renderInStandInfo(guiGraphics, mouseX, mouseY, tickCount + partialTick,
					StandInfoBlocks.modelLeft(x, width, ClassicLook.on() || !shownBlocks.isEmpty() || ejectButton.visible), y, 35);
		}
		
		
		// stand description (optional: ported add-ons never shipped one, and the raw key must not be shown)
		String descriptionKey = standData.getPowerType().getId().toLanguageKey("stand", "desc");
		if (Language.getInstance().has(descriptionKey)) {
			placeDescription(x, y);
			if (!descriptionKey.equals(descriptionShown)) {
				descriptionShown = descriptionKey;
				var lines = CjkText.split(minecraft.font, Component.translatable(descriptionKey), DESCRIPTION_WIDTH);
				// a short one sits on the box's floor, as it always did; a long one starts at the top and scrolls.
				// The offset is set after the text, as setText counts it above and below the lines.
				description.yOffset = 1;
				description.setText(lines);
				description.yOffset = Math.max(1, DESCRIPTION_HEIGHT - 1 - lines.size() * description.lineHeight);
				description.scrolling.setScrollOffset(0);
			}
			description.draw(description.xOffset, description.yOffset, guiGraphics, minecraft.font, 0xFF000000, false);
			description.drawSmallScrollBar(guiGraphics);
		}
		else {
			descriptionShown = null;
			descriptionGrip.bar(0, 0, 0, 0);
		}
	}

	// the name in the skin's colour for text on white, as the official page writes it (its StandNameSetColor)
	private static Component nameOnWhite(CosmeticStandStats override, StandPower power) {
		Component name = override.standName(power);
		StandSkin skin = StandSkinsLoader.getInstance().getSkin(power);
		return skin != null ? name.copy().withColor(skin.textOnWhite()) : name;
	}

	// the box keeps its place on the window as the window moves with the screen's size
	private void placeDescription(int x, int y) {
		description.x = x + 6;
		description.y = y + DESCRIPTION_TOP;
		descriptionGrip.bar(description.x + description.width - 3, description.y, 1, description.height)
				.area(description.x, description.y, description.x + description.width, description.y + description.height);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		hoverTip.cancel();
		if (clickTab(mouseX, mouseY, button, this)) return true;
		if (descriptionGrip.mouseClicked(mouseX, mouseY, button)) return true;
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		hoverTip.cancel();
		return descriptionGrip.mouseDragged(mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		boolean released = descriptionGrip.mouseReleased(button);
		return super.mouseReleased(mouseX, mouseY, button) || released;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		hoverTip.cancel();
		return descriptionShown != null && description.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
				|| super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		return descriptionShown != null && ScrollGrip.keyPressed(keyCode, descriptionGrip)
				|| super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Deprecated
	public static float spHairTmpCrutch(StandType standType) {
		return standType == ModStands.STAR_PLATINUM.get() ? 0 : -10;
	}

}
