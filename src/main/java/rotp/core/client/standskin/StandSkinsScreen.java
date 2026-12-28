package rotp.core.client.standskin;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;
import org.joml.Quaternionf;
import org.lwjgl.glfw.GLFW;

import rotp.core.api.client.StandSkinViews;
import rotp.core.client.ClientProxy;
import rotp.core.client.entityanim.PreFrameEntityAnimCalc;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.SampledClip;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.client.entityrender.stand.StandEntityRenderer.MenuType;
import rotp.core.client.input.InputHandler;
import rotp.core.client.ui.ClassicLook;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuScreen;
import rotp.core.client.ui.screen_jojomenu.JojoMenuTabs;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.ui.screen_jojomenu.TabCategory;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.ui.utils.PaperInk;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.tooltip.MultiLineScreenTooltip;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.config.client.StandSkinPresets;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.core.JojoMod;
import rotp.core.network.c2s.ClSetStandSkinPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.client_screens.StandInfoScreen;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.enums.Direction2D;
import rotp.core.util.functions.MathUtil;
import rotp.core.compat.v1_21_4.GuiScissor;
import com.google.common.collect.Streams;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.network.PacketDistributor;

public class StandSkinsScreen extends Screen implements IJojoMenuScreen {
	static final ResourceLocation TEXTURE_BG = ResourceLocation.fromNamespaceAndPath(
			JojoMod.MOD_ID, "textures/gui/paper_style/stand_skins_bg.png");
	static final ResourceLocation TEXTURE_ELEMENTS = ResourceLocation.fromNamespaceAndPath(
			JojoMod.MOD_ID, "textures/gui/paper_style/stand_skins_ui.png");
	static final String PRESETS = "jojo_ripples.skin_presets.";
	
	private static class SkinBoxes {
		static GuiIcon[] TOP = new GuiIcon[] {
				new GuiIcon(TEXTURE_ELEMENTS,	6,		19,		64, 90,		512, 512),
				new GuiIcon(TEXTURE_ELEMENTS,	75,		19,		64, 95,		512, 512),
				new GuiIcon(TEXTURE_ELEMENTS,	144,	19,		64, 100,	512, 512),
		};
		static GuiIcon[] EVEN = new GuiIcon[] {
				new GuiIcon(TEXTURE_ELEMENTS,	6,		112,	64, 106,	512, 512),
				new GuiIcon(TEXTURE_ELEMENTS,	75,		117,	64, 99,		512, 512),
				new GuiIcon(TEXTURE_ELEMENTS,	144,	122,	64, 92,		512, 512),
		};
		static GuiIcon[] ODD = new GuiIcon[] {
				new GuiIcon(TEXTURE_ELEMENTS,	6,		223,	64, 92,		512, 512),
				new GuiIcon(TEXTURE_ELEMENTS,	75,		221,	64, 99,		512, 512),
				new GuiIcon(TEXTURE_ELEMENTS,	144,	219,	64, 106,	512, 512),
		};
		static GuiIcon[] EVEN_BOTTOM = new GuiIcon[] {
				new GuiIcon(TEXTURE_ELEMENTS,	213,	112,	64, 106,	512, 512),
				new GuiIcon(TEXTURE_ELEMENTS,	282,	117,	64, 101,	512, 512),
				new GuiIcon(TEXTURE_ELEMENTS,	351,	122,	64, 96,		512, 512),
		};
		static GuiIcon[] ODD_BOTTOM = new GuiIcon[] {
				new GuiIcon(TEXTURE_ELEMENTS,	213,	223,	64, 102,	512, 512),
				new GuiIcon(TEXTURE_ELEMENTS,	282,	221,	64, 104,	512, 512),
				new GuiIcon(TEXTURE_ELEMENTS,	351,	219,	64, 106,	512, 512),
		};
	}
	
	private static final int WINDOW_WIDTH = IJojoMenuScreen.DEFAULT_WIDTH;
	private static final int WINDOW_HEIGHT = IJojoMenuScreen.DEFAULT_HEIGHT;
	private static final int WINDOW_INSIDE_X = 7;
	private static final int WINDOW_INSIDE_WIDTH = WINDOW_WIDTH - WINDOW_INSIDE_X - 22;
	private static final int WINDOW_INSIDE_Y = 20;
	private static final int WINDOW_INSIDE_HEIGHT = WINDOW_HEIGHT - WINDOW_INSIDE_Y - 7;
	// the official tab (the classic look) keeps the skin's name line above the boxes
	private static final int CLASSIC_INSIDE_Y = 24;

	private static int insideY() {
		return ClassicLook.on() ? CLASSIC_INSIDE_Y : WINDOW_INSIDE_Y;
	}

	private static int insideHeight() {
		return ClassicLook.on() ? WINDOW_HEIGHT - CLASSIC_INSIDE_Y - 7 : WINDOW_INSIDE_HEIGHT;
	}

	private static final int SKINS_IN_ROW = 3;
	
	private static ResourceLocation latestStand = null;
	private static int latestScroll;
	// the Stand last browsed, shown first when the browsing opens again
	@Nullable
	private static ResourceLocation lastBrowsed;
	
	@Nullable
	private StandPower standCap;
	// browsing: the Stands in a column beside the window, a skin picked ahead for each (StandSkinPresets)
	private boolean browsing;
	// opened to browse (no Stand, or from the settings): the column stays
	private final boolean browseOnly;
	@Nullable
	private StandType shownStand;
	private final Tab tab;
	@Nullable
	private final Screen lastScreen;
	@Nullable
	private StandBrowseList standList;
	private static final int TOGGLE_SIZE = 16;
	private List<SkinView> skins;
	private int tickCount = 0;
	private int scroll;
	private List<SkinView> skinsVisible;
	
	@Nullable
	private SkinFullView skinFullView;
	// the skin the arrow keys are on; -1 until one is pressed
	private int keyboardSkin = -1;
	private final ScrollGrip grip = new ScrollGrip(new ScrollGrip.Target() {
		@Override
		public double amount() {
			return scroll;
		}

		@Override
		public double max() {
			return getMaxScroll();
		}

		@Override
		public double viewport() {
			return insideHeight();
		}

		@Override
		public void scrollTo(double amount) {
			setScroll((int) Math.round(amount));
		}
	}, 18);

	public StandSkinsScreen(StandPower power) {
		this(power, false, JojoMenuTabs.STAND_SKINS, null);
	}

	private StandSkinsScreen(@Nullable StandPower power, boolean browseOnly, Tab tab, @Nullable Screen lastScreen) {
		super(CommonComponents.EMPTY);
		this.browseOnly = browseOnly;
		this.browsing = browseOnly;
		this.tab = tab;
		this.lastScreen = lastScreen;
		if (!browseOnly) {
			setStandCap(power);
			return;
		}
		this.standCap = power;
		StandType own = ownStand();
		List<StandType> stands = StandBrowseList.stands();
		StandType first = stands.stream().filter(stand -> stand.getId().equals(lastBrowsed)).findFirst()
				.orElse(own != null ? own : stands.isEmpty() ? null : stands.get(0));
		showSkinsOf(first);
	}

	/**
	 * Every Stand's skins, to pick one ahead for each (StandSkinPresets), the Stands in a column beside the window with the
	 * player's own first. {@code power}: the player's Stand power, null with no player; {@code lastScreen}: where Escape
	 * goes back to, null to close.
	 */
	public static StandSkinsScreen browse(@Nullable StandPower power, Tab tab, @Nullable Screen lastScreen) {
		return new StandSkinsScreen(power, true, tab, lastScreen);
	}

	/** The name of the browsing's page and of the ways to it. */
	public static Component presetsTitle() {
		return Component.translatableWithFallback(PRESETS + "title", "Stand Skin Presets");
	}

	/** An icon for the ways to the browsing: one Stand's after another. */
	@Nullable
	public static GuiIcon browseIcon() {
		return StandBrowseList.cycledIcon();
	}
	
	public static void openScreen() {
		PowerClass.STAND.getOptional(ClientProxy.getClientPlayer()).ifPresent(playerStand -> {
			if (playerStand.hasPower()) {
				StandSkinsScreen screen = new StandSkinsScreen(playerStand);
				Minecraft.getInstance().setScreen(screen);
			}
		});
	}
	
	private void setStandCap(StandPower standCap) {
		this.standCap = standCap;
		showSkinsOf(standCap.getPowerType());
	}

	private void showSkinsOf(@Nullable StandType standType) {
		this.shownStand = standType;
		if (standType == null) {
			this.skins = new ArrayList<>();
			setScroll(0);
			return;
		}
		List<StandSkin> skins = StandSkinsLoader.getInstance().getStandSkinsView(standType.getId());
		int rowsCount = (skins.size() - 1) / SKINS_IN_ROW + 1;
		this.skins = Streams.mapWithIndex(skins.stream(), (skin, index) -> {
					int row = (int) (index / SKINS_IN_ROW);
					int column = (int) (index % SKINS_IN_ROW);
					int rowHeight = SkinView.boxHeight + 12;
					int x = column * (SkinView.boxWidth + 4);
					int y = row * rowHeight;
					int yOffset = 0;
					if (row % 2 == 1) {
						if (column == 0) yOffset = -10;
						else if (column == 1) yOffset = -5;
					}
					else if (row > 0) {
						if (column == 0) yOffset = -2;
						else if (column == 1) yOffset = -4;
						else if (column == 2) yOffset = -6;
					}
					return StandSkinViews.create(standType, skin, this, x, y + yOffset, y, row, column, row == rowsCount - 1);
				})
				.collect(Collectors.toList());
		setScroll(0);
	}
	
	@Override
	public void init() {
		if (standList == null) {
			standList = new StandBrowseList(this, font);
			standList.refresh(ownStand());
		}
		addRenderableWidget(standList.search);
		layoutList();
		if (browsing && shownStand != null) {
			standList.keepInSight(shownStand);
		}
	}
	
	@Override
	public TabCategory getTabCategory() {
		return tab.getCategory();
	}
	
	@Override
	public Tab getTab() {
		return tab;
	}

	@Override
	public List<TabCategory> activeCategories() {
		// the title screen has no player for the power categories to ask
		return minecraft.player != null ? TabCategory.getActiveCategories() : List.of(JojoMenuTabs.CATEGORY_SETTINGS);
	}

	private int columnWidth() {
		return browsing ? StandBrowseLayout.width(width) : 0;
	}

	@Override
	public int getWindowX(Screen screen) {
		return StandBrowseLayout.frameX(width, columnWidth());
	}

	@Override
	public int getWindowWidth() {
		return StandBrowseLayout.frameWidth(columnWidth());
	}

	private void layoutList() {
		if (standList != null) {
			standList.layout(getWindowX(this), getWindowY(), columnWidth(), WINDOW_HEIGHT, browsing);
		}
	}

	@Nullable
	private StandType ownStand() {
		return standCap != null && standCap.hasPower() ? standCap.getPowerType() : null;
	}

	// another Stand than his own: its boxes show and set the skin picked ahead
	private boolean browsesAnother() {
		return browsing && shownStand != null && shownStand != ownStand();
	}

	/** Shows this Stand's skins (a row of the browsing's column). */
	void showStand(StandType stand) {
		lastBrowsed = stand.getId();
		if (stand != shownStand) {
			skinFullView = null;
			keyboardSkin = -1;
			showSkinsOf(stand);
		}
	}

	private void toggleList() {
		browsing = !browsing;
		skinFullView = null;
		keyboardSkin = -1;
		StandType own = ownStand();
		if (browsing) {
			standList.refresh(own);
		}
		else {
			setFocused(null);
			if (own != null && shownStand != own) {
				showSkinsOf(own);
			}
		}
		layoutList();
		if (browsing && shownStand != null) {
			standList.keepInSight(shownStand);
		}
	}

	// with a Stand, from the Stand's tabs: the button that shows the other Stands beside the window, or hides them
	private boolean showsToggle() {
		return !browseOnly && ownStand() != null;
	}

	private boolean overToggle(double mouseX, double mouseY) {
		int x = getWindowX() + WINDOW_WIDTH - 21;
		int y = getWindowY() + 3;
		return showsToggle() && mouseX >= x && mouseX < x + TOGGLE_SIZE && mouseY >= y && mouseY < y + TOGGLE_SIZE;
	}

	private void renderToggle(GuiGraphics gui, int mouseX, int mouseY) {
		if (!showsToggle()) {
			return;
		}
		int x = getWindowX() + WINDOW_WIDTH - 21;
		int y = getWindowY() + 3;
		boolean hot = overToggle(mouseX, mouseY);
		if (ClassicLook.on()) {
			if (hot || browsing) {
				gui.fill(x, y, x + TOGGLE_SIZE, y + TOGGLE_SIZE, hot ? 0x30000000 : 0x20000000);
			}
		}
		else {
			PaperKit.pressable(gui, x, y, TOGGLE_SIZE, TOGGLE_SIZE, browsing ? PaperKit.Press.SUNKEN : PaperKit.Press.RAISED, hot);
		}
		GuiIcon icon = browseIcon();
		if (icon != null) {
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			icon.render(gui.pose(), x + 2, y + 2, 12, 12, 0xFFFFFFFF);
			RenderSystem.disableBlend();
		}
	}

	/** The window's paper as wide as asked, its left and right edges: the Stands' column. */
	static void renderPanel(GuiGraphics gui, int x, int y, int width, int height) {
		int left = width / 2;
		int right = width - left;
		BlitFloat.blit(gui.pose(), Minecraft.getInstance(), TEXTURE_BG,
				x, y, left, height, 0,
				0, 0, left, height, 256, 256,
				BlitFloat.NO_TINT);
		BlitFloat.blit(gui.pose(), Minecraft.getInstance(), TEXTURE_BG,
				x + left, y, right, height, 0,
				WINDOW_WIDTH - right, 0, right, height, 256, 256,
				BlitFloat.NO_TINT);
	}

	/** The skin picked for this Stand while it is one of its loaded skins; else none, and the mod's default is worn. */
	static Optional<ResourceLocation> loadedPick(ResourceLocation standId) {
		return StandSkinPresets.of(standId).filter(pick -> StandSkinsLoader.getInstance().getStandSkinsView(standId).stream()
				.anyMatch(skin -> skin.skinId.equals(pick)));
	}

	private static Component noneText() {
		return Component.translatableWithFallback(PRESETS + "none", "None (mod default)");
	}

	// another Stand's line above the boxes: the skin picked for it, or none
	private Component pickLine() {
		Optional<ResourceLocation> pick = loadedPick(shownStand.getId());
		Component name = pick.isPresent()
				? displayNameOnWhite(StandSkinsLoader.getInstance().getSkinFromId(shownStand.getId(), pick))
				: noneText();
		return Component.translatableWithFallback(PRESETS + "preset", "Preset: %s", name);
	}

	private static Component displayNameOnWhite(StandSkin skin) {
		return skin.displayName().copy().withColor(skin.textOnWhite());
	}
	
	@Override
	public void tick() {
		tickCount++;
	}

	@Override
	public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
		if (!browsing && !standCap.hasPower()) {
			onClose();
			return;
		}
		partialTick = ClientUtil.partialTick(Minecraft.getInstance().getTimer(), true);
		layoutList();
		
		renderBackground(gui, mouseX, mouseY, partialTick);
		renderWindow(gui);
		renderContents(gui, mouseX, mouseY, partialTick);
		if (browsing) {
			standList.render(gui, mouseX, mouseY, shownStand, ownStand());
		}
		renderToggle(gui, mouseX, mouseY);
		
		renderTabs(gui, this);
		boolean classic = ClassicLook.on();
		if (classic || browsesAnother()) {
			renderSkinNameLine(gui);
		}
		renderTabTooltip(gui, this, mouseX, mouseY);
		// the skin's name, then who made it
		getSkinAt(mouseX, mouseY).ifPresent(view -> {
			List<FormattedCharSequence> lines = classic ? classicTooltip(view.skin) : new ArrayList<>();
			if (!classic) {
				lines.add(view.skin.displayName().copy().withStyle(ChatFormatting.BLACK).getVisualOrderText());
				view.skin.authorsLine().ifPresent(line -> lines.add(line.copy().withStyle(ChatFormatting.DARK_GRAY).getVisualOrderText()));
			}
			if (browsing && view.skin.isDefault) {
				// while browsing, the default skin's box is the way back to no pick
				lines.add(noneText().copy().withStyle(ChatFormatting.DARK_GRAY).getVisualOrderText());
			}
			TooltipParams.set(TooltipParams.paperStyle(1));
			setTooltipForNextRenderPass(lines);
		});
		Component name = browsing ? standList.hoverName(mouseX, mouseY) : null;
		if (overToggle(mouseX, mouseY)) {
			name = Component.translatableWithFallback(PRESETS + "other_stands", "Other Stands");
		}
		if (name != null) {
			TooltipParams.set(TooltipParams.paperStyle(1));
			setTooltipForNextRenderPass(CjkText.split(minecraft.font, name, 160));
		}

		for (Renderable renderable : renderables) {
			renderable.render(gui, mouseX, mouseY, partialTick);
		}
	}

	// the official tab's line above the boxes: the skin in full view, else the one he wears, named in its colour; another
	// Stand's page names the skin picked for it (this port's look shows that line alone)
	private void renderSkinNameLine(GuiGraphics gui) {
		Component skinName;
		if (browsesAnother() && (skinFullView == null || !ClassicLook.on())) {
			skinName = pickLine();
		}
		else {
			StandSkin curSkin = skinFullView != null ? skinFullView.skin : StandSkinsLoader.getCurSkin();
			if (curSkin == null) {
				return;
			}
			skinName = curSkin.displayName().copy().withColor(curSkin.textOnWhite());
			if (skinFullView == null) {
				skinName = Component.translatable("jojo_ripples.current_skin", skinName);
			}
		}
		int x = getWindowX();
		int y = getWindowY();
		int width = WINDOW_WIDTH;
		List<FormattedCharSequence> split = CjkText.split(minecraft.font, PaperInk.ink(skinName, PaperInk.WINDOW), width - 10);
		int yStart = y + 12 - (int) (split.size() * 4.5);
		for (int i = 0; i < split.size(); i++) {
			FormattedCharSequence line = split.get(i);
			int lineWidth = minecraft.font.width(line);
			gui.drawString(minecraft.font, line, x - lineWidth / 2 + width / 2, yStart + i * 9, 0xFF000000, false);
		}
	}

	// the official tab's hover box: the name in the skin's colour, then its description and who made it
	private static List<FormattedCharSequence> classicTooltip(StandSkin skin) {
		Component name = PaperInk.ink(skin.displayName().copy().withColor(skin.textOnWhite()), PaperInk.TOOLTIP);
		Component desc = skin.description();
		Component authors = skin.getAuthors().isEmpty() ? null
				: Component.translatable("jojo_ripples.asset_credits", String.join(", ", skin.getAuthors()));
		Tooltip tooltip;
		if (desc == null && authors == null) {
			tooltip = Tooltip.create(name);
		}
		else if (desc == null) {
			tooltip = new MultiLineScreenTooltip(name, Component.literal(" "), authors);
		}
		else if (authors == null) {
			tooltip = new MultiLineScreenTooltip(name, desc);
		}
		else {
			tooltip = new MultiLineScreenTooltip(name, desc, Component.literal(" "), authors);
		}
		return new ArrayList<>(tooltip.toCharSequence(Minecraft.getInstance()));
	}

	// his own Stand's box of the skin he wears; another Stand's box of the skin picked for it, the default one for none
	private boolean isSkinSelected(StandSkin skin) {
		if (!browsesAnother()) {
			return standCap.getStandInstance().map(StandInstance::getSelectedSkin)
					.map(selected -> selected.equals(skin.nonDefaultId)).orElse(false);
		}
		return loadedPick(skin.standTypeId).equals(skin.nonDefaultId);
	}
	
//	private void renderBgPattern(GuiGraphics matrixStack) {
//		RenderSystem.pushMatrix();
//		RenderSystem.translatef(getWindowX() + 4, getWindowY() + 4, 0);
//		minecraft.getTextureManager().bind(TEXTURE_BG);
//		
//		int x = getWindowX() + WINDOW_INSIDE_X;
//		int y = getWindowY() + WINDOW_INSIDE_Y;
//		ClientUtil.enableGlScissor(x, y, WINDOW_INSIDE_WIDTH, WINDOW_INSIDE_HEIGHT);
//		int l = -scroll % 16;
//		for (int i1 = -1; i1 <= 12; ++i1) {
//			for (int j1 = -1; j1 <= 11; ++j1) {
//				blit(matrixStack, 5 + 16 * i1, l + 16 * j1, 0.0F, 0.0F, 16, 16, 16, 16);
//			}
//		}
//		ClientUtil.disableGlScissor();
//		
//		RenderSystem.popMatrix();
//	}

	private void renderWindow(GuiGraphics gui) {
		int x = getWindowX();
		int y = getWindowY();
		int width = WINDOW_WIDTH;
		int height = WINDOW_HEIGHT;
		BlitFloat.blit(gui.pose(), Minecraft.getInstance(), TEXTURE_BG, 
				x, y, width, height, 0, 
				0, 0, width, height, 256, 256, 
				BlitFloat.NO_TINT);
	}
	
	private void renderContents(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
		int x = getWindowX() + WINDOW_INSIDE_X;
		int y = getWindowY() + insideY();
		int insideHeight = insideHeight();
		float ticks = tickCount + partialTick;
		gui.pose().pushPose();
		gui.pose().translate(x, y, 0);
		GuiScissor.enableScissor(gui, 0, 0, WINDOW_INSIDE_WIDTH, insideHeight);
		if (skinFullView != null) {
			skinFullView.render(gui, mouseX, mouseY, ticks);
		}
		else {
			gui.pose().translate(0, -scroll, 0);
			Optional<SkinView> hoveredSkin = getSkinAt(mouseX, mouseY);
			for (SkinView skin : skinsVisible) {
				skin.render(gui, mouseX, mouseY, ticks, isLit(skin, hoveredSkin));
			}

			for (SkinView skin : skinsVisible) {
				skin.renderAdditional(gui, mouseX, mouseY, ticks, isLit(skin, hoveredSkin));
			}
		}
		gui.disableScissor();
		gui.pose().popPose();
		if (skinFullView == null && !ClassicLook.on()) {
			// the paper bar in the window's right margin
			grip.bar(x + WINDOW_INSIDE_WIDTH + 5, y, PaperKit.SCROLL_BAR_WIDTH, insideHeight)
					.area(x, y, x + WINDOW_INSIDE_WIDTH, y + insideHeight)
					.renderPaper(gui, mouseX, mouseY);
		}
		else {
			grip.bar(0, 0, 0, 0);
		}
	}

	// the box under the mouse, or the one the arrow keys are on, shows the skin's own colour
	private boolean isLit(SkinView skin, Optional<SkinView> hoveredSkin) {
		return hoveredSkin.map(hovered -> skin == hovered).orElse(false)
				|| keyboardSkin >= 0 && keyboardSkin < skins.size() && skins.get(keyboardSkin) == skin;
	}
	
	private Optional<SkinView> getSkinAt(int mouseX, int mouseY) {
		if (skinFullView != null) return Optional.empty();
		
		int x = mouseX - (getWindowX() + WINDOW_INSIDE_X);
		int y = mouseY - (getWindowY() + insideY());
		if (
				x >= 0 && x <= WINDOW_INSIDE_WIDTH &&
				y >= 0 && y <= insideHeight()) {
			int yWithScroll = y + scroll;
			
			return skins.stream().filter(skin -> 
			x		   > skin.x && x		   <= skin.x + SkinView.boxWidth && 
			yWithScroll > skin.standY && yWithScroll <= skin.standY + SkinView.boxHeight)
					.findFirst();
		}
		else {
			return Optional.empty();
		}
	}
	
	private boolean isSkinBoxVisible(SkinView skin) {
		int y = skin.y - scroll;
		return y + SkinView.boxHeight >= 0 && y < insideHeight();
	}
	
	// the skins window, right of the Stands' column while browsing
	private int getWindowX() { return getWindowX(this) + getWindowWidth() - WINDOW_WIDTH; }
	private int getWindowY() { return (height - WINDOW_HEIGHT) / 2; }
	
	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int mouseButton) {
		if (clickTab(mouseX, mouseY, mouseButton, this)) return true;
		if (mouseButton == GLFW.GLFW_MOUSE_BUTTON_1 && overToggle(mouseX, mouseY)) {
			toggleList();
			return true;
		}
		if (browsing && standList.mouseClicked(mouseX, mouseY, mouseButton)) return true;
		if (skinFullView == null && grip.mouseClicked(mouseX, mouseY, mouseButton)) return true;

		Optional<SkinView> hoveredBox = getSkinAt((int) mouseX, (int) mouseY);
		if (skinFullView == null) {
			switch (mouseButton) {
				case GLFW.GLFW_MOUSE_BUTTON_1:
					if (hoveredBox.isPresent()) {
						setFocused(null);
						selectSkin(hoveredBox.get().skin);
						return true;
					}
					break;
				case GLFW.GLFW_MOUSE_BUTTON_2:
					return hoveredBox.map(skinBox -> {
						setFullViewSkin(skinBox);
						return true;
					}).orElse(false);
			}
		}
		
		return super.mouseClicked(mouseX, mouseY, mouseButton);
	}
	
	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double xOffset, double yOffset) {
		if (super.mouseScrolled(mouseX, mouseY, xOffset, yOffset)) {
			return true;
		}
		
		if (browsing && standList.mouseScrolled(mouseX, mouseY, yOffset)) {
			return true;
		}
		double scrollDelta = xOffset != 0 ? xOffset : yOffset;
		if (skinFullView != null) {
			return skinFullView.mouseScrolled(mouseX, mouseY, xOffset, yOffset);
		}
		else {
			addScroll((int) (-scrollDelta * 10));
		}
		
		return false;
	}
	
	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int mouseButton, double dragX, double dragY) {
		if (grip.mouseDragged(mouseY, mouseButton) || browsing && standList.mouseDragged(mouseY, mouseButton)
				|| super.mouseDragged(mouseX, mouseY, mouseButton, dragX, dragY)) {
			return true;
		}
		
		if (skinFullView != null) {
			return skinFullView.mouseDragged(mouseX, mouseY, mouseButton, dragX, dragY);
		}
		
		return false;
	}
	
	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		// the search has the keys while it is typed in, but Escape and the page keys
		if (standList != null && standList.search.visible && standList.search.isFocused() && keyCode != GLFW.GLFW_KEY_ESCAPE) {
			return keyCode != GLFW.GLFW_KEY_HOME && keyCode != GLFW.GLFW_KEY_END && ScrollGrip.keyPressed(keyCode, grip, standList.grip())
					|| super.keyPressed(keyCode, scanCode, modifiers);
		}
		if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
			if (skinFullView != null) {
				selectSkin(skinFullView.skin);
				return true;
			}
			else if (keyboardSkin >= 0 && keyboardSkin < skins.size()) {
				selectSkin(skins.get(keyboardSkin).skin);
				return true;
			}
		}

		else {
			Direction2D arrowKey = InputHandler.getArrowKey(keyCode);
			if (arrowKey != null) {
				if (skinFullView != null) {
					return skinFullView.keyPressed(arrowKey);
				}
				else if (!skins.isEmpty()) {
					keyboardSkin = keyboardSkin < 0 ? 0 : Mth.clamp(keyboardSkin + switch (arrowKey) {
						case RIGHT -> 1;
						case LEFT -> -1;
						case DOWN -> SKINS_IN_ROW;
						case UP -> -SKINS_IN_ROW;
					}, 0, skins.size() - 1);
					keepInSight(skins.get(keyboardSkin));
					return true;
				}
			}
			else if (skinFullView == null && ScrollGrip.keyPressed(keyCode, grip, browsing ? standList.grip() : null)) {
				return true;
			}
		}

		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int mouseButton) {
		boolean released = grip.mouseReleased(mouseButton);
		if (standList != null && standList.mouseReleased(mouseButton)) {
			released = true;
		}
		return super.mouseReleased(mouseX, mouseY, mouseButton) || released;
	}

	private void keepInSight(SkinView skin) {
		if (skin.y < scroll) {
			setScroll(skin.y);
		}
		else if (skin.y + SkinView.boxHeight > scroll + insideHeight()) {
			setScroll(skin.y + SkinView.boxHeight - insideHeight());
		}
	}
	
	@Override
	public void onClose() {
		if (skinFullView != null) {
			setFullViewSkin(null);
		}
		else if (lastScreen != null) {
			minecraft.setScreen(lastScreen);
		}
		else {
			super.onClose();
		}
	}
	
	// his own Stand puts the skin on at once; any pick is also the one a Stand gained puts on (StandSkinPresets)
	private void selectSkin(StandSkin skin) {
		StandType own = ownStand();
		if (own != null && own.getId().equals(skin.standTypeId)) {
			PacketDistributor.sendToServer(new ClSetStandSkinPacket(skin.nonDefaultId, skin.standTypeId));
		}
		StandSkinPresets.choose(skin.standTypeId, skin.nonDefaultId);
	}
	
	private void addScroll(int scroll) {
		setScroll(this.scroll + scroll);
	}
	
	private void setScroll(int scroll) {
		this.scroll = Mth.clamp(scroll, 0, getMaxScroll());
		this.skinsVisible = skins.stream()
				.filter(this::isSkinBoxVisible)
				.collect(Collectors.toList());
	}
	
	public int getMaxScroll() {
		int rowsCount = (skins.size() - 1) / SKINS_IN_ROW + 1;
		return Math.max((SkinView.boxHeight + 12) * rowsCount - 8 - insideHeight(), 0);
	}
	
	
	private void setFullViewSkin(@Nullable SkinView skin) {
		if (skin != null) {
			skinFullView = new SkinFullView(this, skin.skin, skin, skins.indexOf(skin));
		}
		else {
			skinFullView = null;
		}
	}
	
	public static class SkinView {
		public final StandType standType;
		public final StandSkin skin;
		public final StandSkinsScreen screen;
		public final int x;
		public final int y;
		public final int standY;
		public static final int boxWidth = 64;
		public static final int boxHeight = 88;
		
		public final int row;
		public final int column;
		public final boolean isBottomRow;
		
		public SkinView(StandType standType, StandSkin skin, StandSkinsScreen screen, int x, int y, int standY, int row, int column, boolean isBottomRow) {
			this.standType = standType;
			this.skin = skin;
			this.screen = screen;
			this.x = x;
			this.y = y;
			this.standY = standY;
			this.row = row;
			this.column = column;
			this.isBottomRow = isBottomRow;
		}
		
		@ApiStatus.NonExtendable
		public void render(GuiGraphics gui, int mouseX, int mouseY, float ticks, boolean isHovered) {
			GuiIcon[] skinBoxRow;
			if (row == 0)			skinBoxRow = SkinBoxes.TOP;
			else if (row % 2 == 1)	skinBoxRow = isBottomRow ? SkinBoxes.EVEN_BOTTOM : SkinBoxes.EVEN;
			else					skinBoxRow = isBottomRow ? SkinBoxes.ODD_BOTTOM : SkinBoxes.ODD;
			GuiIcon skinBox = skinBoxRow[column];

			int color = isHovered ? skin.getColor() : 0x80FFFFFF;
			skinBox.render(gui.pose(), x, y, color);

			boolean drawn = drawsModel(standType, () -> renderStand(gui, mouseX, mouseY, ticks, isHovered,
					x + boxWidth / 2, standY + boxHeight / 2 + 35, 30, 1,
					0, 0, 0, 0));
			if (!drawn) {
				renderSkinIcon(gui, skin, x + boxWidth / 2, y + boxHeight / 2, 32);
			}
		}

		/**
		 * @return false when this Stand has no model to show (see {@link #renderStandModel}), so the caller can
		 * show something else instead of an empty box
		 */
		public boolean renderStand(GuiGraphics gui, int mouseX, int mouseY, float ticks, boolean isHovered,
				float posX, float posY, float scale, float scaleZoom,
				float yRot, float xRot, float xOffsetRatio, float yOffsetRatio) {
			if (standType instanceof EntityStandType) {
				return renderStandModel(gui, posX, posY, scale, scaleZoom,
						yRot, xRot, xOffsetRatio, yOffsetRatio,
						(EntityStandType) standType, skin, ticks, 0xFFFFFFFF);
			}
			return false;
		}
		
		// the Stand info screen's model plays the Stand's idle as the world does: the skin's clip, else its default skin's
		// (PreFrameEntityAnimCalc.getStandAnim), read once; a Stand with no idle keeps a pose of its clips
		@Nullable private SampledClip infoIdle;
		private boolean infoIdleRead;
		private float infoTicks;
		private final BiConsumer<StandEntityRenderer<?, StandEntityRenderState, ?>, StandEntityRenderState> infoBack =
				(renderer, state) -> extractInfo(renderer, state);
		private final BiConsumer<StandEntityRenderer<?, StandEntityRenderState, ?>, StandEntityRenderState> infoFront =
				(renderer, state) -> state.tint = 0xFFFFFFFF;

		private void extractInfo(StandEntityRenderer<?, StandEntityRenderState, ?> renderer, StandEntityRenderState state) {
			// the official page (the classic look) holds the model still, at the menu's time 0
			boolean classic = ClassicLook.on();
			renderer.extractSkinMenuRenderState(state, skin, standType.getId(), classic ? 0 : infoTicks, 0xFFB0B0B0,
					MenuType.STAND_INFO);
			SampledClip idle = classic ? null : infoIdle();
			if (idle != null) {
				state.action.pose = idle.at(infoTicks);
			}
		}

		@Nullable
		private SampledClip infoIdle() {
			if (!infoIdleRead) {
				infoIdleRead = true;
				RotpAnimDefinition idle = skin != null ? PreFrameEntityAnimCalc.getStandAnim(skin, StandEntityRenderer.IDLE_ANIM,
						StandEntityRenderer.IDLE_ANIM).anim : null;
				infoIdle = idle != null ? SampledClip.of(idle) : null;
			}
			return infoIdle;
		}

		public void renderInStandInfo(GuiGraphics gui, int mouseX, int mouseY, float ticks,
				float windowX, float windowY, float scale) {
			windowY += StandInfoScreen.spHairTmpCrutch(standType);
			if (standType instanceof EntityStandType) {
				PoseStack poseStack = gui.pose();
//				float angle = (float) -Math.PI / 12;
				float angle = 0;

				infoTicks = ticks;

				poseStack.pushPose();
				poseStack.translate(0, 0, -100);
				boolean drawn = renderStandModel(gui, windowX + 60, windowY + 150, scale, 1,
						(float) Math.PI + angle, 0, 0, 0,
						(EntityStandType) standType, skin, infoBack);

				poseStack.popPose();
				if (drawn) {
					// the same state, pose included, in front
					renderStandModel(gui, windowX + 45, windowY + 150, scale, 1,
							angle, 0, 0, 0,
							(EntityStandType) standType, skin, infoFront);
					return;
				}
			}
			// a Stand with no entity (Hey Ya! rides on its user) or no model to show: its skin's icon in the model's place
			renderSkinIcon(gui, skin, windowX + 52, windowY + 100, 48);
		}

		@ApiStatus.NonExtendable
		public void renderAdditional(GuiGraphics gui, int mouseX, int mouseY, 
				float ticks, boolean isHovered) {
			if (screen.isSkinSelected(skin)) {
				BlitFloat.blit(gui.pose(), Minecraft.getInstance(), TEXTURE_ELEMENTS, 
						x + 1, y + 2, 16, 16, 0, 
						213,   18,    16, 16, 512, 512, 
						BlitFloat.NO_TINT);
			}
		}
	}
	
	
	public static class SkinFullView {
		public final StandSkinsScreen screen;
		public final StandSkin skin;
		public final SkinView skinView;
		public final int skinIndex;
		public float yRot = 0;
		public float xRot = 0;
		public float scale = 1;
		public float xOffset = 0;
		public float yOffset = 0;
		
		public SkinFullView(StandSkinsScreen screen, StandSkin skin, SkinView skinView, int skinIndex) {
			this.screen = screen;
			this.skin = skin;
			this.skinView = skinView;
			this.skinIndex = skinIndex;
		}

		public void render(GuiGraphics gui, int mouseX, int mouseY, float ticks) {
			boolean classic = ClassicLook.on();
			if (!classic) {
				// 1.16's full view drew the skin's own Stand icon in this corner (a skin can replace the icon);
				// the port left it as a TODO, so switching between skins gave no sign of which icon each carries.
				renderSkinIcon(gui, skin, 12, 12, 16);
			}

			boolean drawn = drawsModel(skinView.standType, () -> skinView.renderStand(gui, mouseX, mouseY, ticks, true,
					WINDOW_WIDTH / 2 - 15, 180, 70, scale,
					yRot * MathUtil.PI, xRot * MathUtil.PI, xOffset, yOffset));
			if (!drawn) {
				renderSkinIcon(gui, skin, WINDOW_WIDTH / 2 - 15, 100, 64);
			}

			if (!classic) {
				skin.authorsLine().ifPresent(line -> gui.drawString(Minecraft.getInstance().font, line,
						4, WINDOW_INSIDE_HEIGHT - 12, 0xFF404040, false));
			}

			if (screen.isSkinSelected(skin)) {
				BlitFloat.blit(gui.pose(), Minecraft.getInstance(), TEXTURE_ELEMENTS, 
						WINDOW_INSIDE_WIDTH - 20, 4,  16, 16, 0, 
						213,                      18, 16, 16, 512, 512, 
						BlitFloat.NO_TINT);

			}

			RenderSystem.enableBlend();
		}
		
		public boolean mouseDragged(double mouseX, double mouseY, int mouseButton, double dragX, double dragY) {
			switch (mouseButton) {
				case GLFW.GLFW_MOUSE_BUTTON_1:
					this.yRot -= dragX / WINDOW_INSIDE_WIDTH * 2;
					this.xRot -= dragY / WINDOW_INSIDE_WIDTH * 2;
					break;
				case GLFW.GLFW_MOUSE_BUTTON_2:
					this.xOffset += dragX;
					this.yOffset += dragY;
					break;
			}
			return true;
		}
		
		public boolean mouseScrolled(double mouseX, double mouseY, double xOffset, double yOffset) {
			this.yRot += xOffset * 0.05F;
			float prevScale = this.scale;
			this.scale = Mth.clamp(this.scale + (float) yOffset * 0.05f * this.scale, 1, 20);
			
			if (yOffset < 0) {
				float offsetRatio = this.scale / prevScale; // good enough
				this.xOffset *= offsetRatio;
				this.yOffset *= offsetRatio;
			}
			
			return true;
		}
		
		public boolean keyPressed(Direction2D arrowKey) {
			SkinFullView prev = this;
			List<SkinView> skins = screen.skins;
			switch (arrowKey) {
				case DOWN, RIGHT -> screen.setFullViewSkin(skins.get((this.skinIndex + 1) % skins.size()));
				case UP, LEFT -> screen.setFullViewSkin(skins.get((this.skinIndex - 1 + skins.size()) % skins.size()));
			}
			screen.skinFullView.copyFromPrev(prev);
			return true;
		}
		
		public void copyFromPrev(SkinFullView prev) {
			this.yRot = prev.yRot;
			this.xRot = prev.xRot;
			this.scale = prev.scale;
			this.xOffset = prev.xOffset;
			this.yOffset = prev.yOffset;
		}
	}

	public static <S extends StandEntityRenderState> boolean renderStandModel(GuiGraphics gui, float posX, float posY,
			float scale, float scaleZoom, float yRot, float xRot, float xOffsetRatio, float yOffsetRatio,
			EntityStandType standType, StandSkin standSkin, float ticks, int tint) {
		return renderStandModel(gui, posX, posY,  
				scale, scaleZoom, yRot, xRot, xOffsetRatio, yOffsetRatio, 
				standType, standSkin, 
				(renderer, renderState) -> renderer.extractSkinMenuRenderState(renderState, standSkin, standType.getId(), ticks, tint, MenuType.STAND_SKINS));
	}

	/**
	 * Stands whose entity deliberately has no Stand model - Hermit Purple is vines on the user, Bad Company and
	 * Harvest are the units they command - register a no-op renderer. There is nothing to draw for them here,
	 * which is not an error: the callers show the skin's icon instead.
	 */
	private static final Set<ResourceLocation> STANDS_WITHOUT_UI_MODEL = ConcurrentHashMap.newKeySet();

	// a Stand whose model throws in this tab (an add-on's renderer may want the world the title screen has not) shows
	// its skins by icon from then on
	private static final Set<ResourceLocation> STANDS_FAILING_IN_UI = ConcurrentHashMap.newKeySet();

	private static boolean drawsModel(StandType standType, BooleanSupplier draw) {
		if (STANDS_FAILING_IN_UI.contains(standType.getId())) {
			return false;
		}
		try {
			return draw.getAsBoolean();
		}
		catch (RuntimeException exception) {
			if (STANDS_FAILING_IN_UI.add(standType.getId())) {
				JojoMod.getLogger().error("Stand {} cannot draw its model in the skins tab; its skins are shown by icon.",
						standType.getId(), exception);
			}
			return false;
		}
	}

	/**
	 * Draws the skin's Stand icon centered on (centerX, centerY), `size` pixels across.
	 * <p>
	 * {@code skin} is null for a Stand that ships no skin at all (the Stand info screen gets its skin from
	 * {@code StandSkinsLoader.getSkin}, which returns null then) - there is nothing to draw, and it must not crash
	 * the screen.
	 */
	public static void renderSkinIcon(GuiGraphics gui, @Nullable StandSkin skin, float centerX, float centerY, float size) {
		if (skin == null) return;
		GuiIcon icon = skin.getStandIcon();
		if (icon == null) return;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		icon.render(gui.pose(), centerX - size / 2, centerY - size / 2, size, size, 0xFFFFFFFF);
		RenderSystem.disableBlend();
	}

	/** @return whether a Stand model was drawn */
	@SuppressWarnings("rawtypes")
	public static <S extends StandEntityRenderState> boolean renderStandModel(GuiGraphics gui, float posX, float posY,
			float scale, float scaleZoom, float yRot, float xRot, float xOffsetRatio, float yOffsetRatio,
			EntityStandType standType, StandSkin standSkin,
			BiConsumer<StandEntityRenderer<?, S, ?>, S> extractRenderState) {
		Object rendererRaw = Minecraft.getInstance().getEntityRenderDispatcher().renderers.get(standType.getEntityType());
		if (!(rendererRaw instanceof StandEntityRenderer<?, ?, ?>)) {
			if (STANDS_WITHOUT_UI_MODEL.add(standType.getId())) {
				JojoMod.getLogger().info("Stand {} (entity type {}) has no Stand model renderer; its skins are shown by icon.",
						standType.getId(), EntityType.getKey(standType.getEntityType()));
			}
			return false;
		}

		Quaternionf rotation = UI_ROTATION.rotationX(-xRot).rotateY(-yRot);

		gui.pose().pushPose();
		gui.pose().translate(posX, posY, 350.0);
		gui.pose().translate(xOffsetRatio, yOffsetRatio, 0);
		gui.pose().scale(scale, -scale, scale);
		gui.pose().translate(0, 1.25, 0);
		gui.pose().scale(scaleZoom, scaleZoom, scaleZoom);
		gui.pose().mulPose(rotation);
		gui.pose().translate(0, -1.25, 0);
		gui.flush();
		Lighting.setupForEntityInInventory();
		EntityRenderDispatcher renderManager = Minecraft.getInstance().getEntityRenderDispatcher();
		boolean shadowDisabled = false;
		try {
			renderManager.setRenderShadow(false);
			shadowDisabled = true;
//			gui.drawSpecial(bufferSource -> renderer.renderWithRenderState(renderState -> {
//				renderer.extractSkinMenuRenderState(renderState, standSkin, standType.getId(), ticks);
//			}, gui.pose(), bufferSource, 0xF000F0));
			UI_DRAW.renderer = (StandEntityRenderer) rendererRaw;
			UI_DRAW.extract = (BiConsumer) extractRenderState;
			UI_DRAW.poseStack = gui.pose();
			RenderSystem.runAsFancy(UI_DRAW);

			gui.flush();
		}
		finally {
			UI_DRAW.clear();
			if (shadowDisabled) {
				renderManager.setRenderShadow(true);
			}
			gui.pose().popPose();
			Lighting.setupFor3DItems();
		}
		return true;
	}

	// render thread only: a menu's Stand model is drawn without allocating for its rotation or its draw call
	private static final Quaternionf UI_ROTATION = new Quaternionf();
	private static final UiModelDraw UI_DRAW = new UiModelDraw();

	/** The draw runAsFancy runs and the render state filler the renderer calls, one object for every menu model. */
	@SuppressWarnings({ "rawtypes", "unchecked" })
	private static final class UiModelDraw implements Runnable, Consumer<StandEntityRenderState> {
		private StandEntityRenderer renderer;
		private BiConsumer extract;
		private PoseStack poseStack;

		@Override
		public void run() {
			renderer.renderForStandSkinUI(poseStack, Minecraft.getInstance().renderBuffers().bufferSource(), this);
		}

		@Override
		public void accept(StandEntityRenderState state) {
			extract.accept(renderer, state);
		}

		private void clear() {
			renderer = null;
			extract = null;
			poseStack = null;
		}
	}
}
