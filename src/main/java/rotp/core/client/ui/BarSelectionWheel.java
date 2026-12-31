package rotp.core.client.ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.client.hud.HotbarLine;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.SkillBarChoices;
import rotp.core.client.input.controlscheme.BarWheelRules;
import rotp.core.client.input.controlscheme.BarWheelRules.Choice;
import rotp.core.client.input.controlscheme.WheelPlacementRules;
import rotp.core.client.input.controlscheme.WheelRingRules;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.hud_power.ClassicHotbar;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.client.ui.hud_power.SkillSprite;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.client.ui.utils.DarkShadowText;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.client.util.ClientCursorUtil;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.compat.v1_21_4.missingmethods.ARGB;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * The wheel that chooses which bar of skills is shown: the Stand's, that of any other power held, none. It is the skill wheel
 * ({@link AbilitySelectionWheel}) with other contents: the same ring, places, numbers and name in either look, and the player
 * walks on meanwhile. One entry is always lit, the one that is taken: what the pointer, a number key or a scroll step is on,
 * else the bar that is open now, so that letting go in the middle changes nothing.
 */
public final class BarSelectionWheel extends Screen implements ScreenLetsUseWASD {
	private static final GuiIcon NO_BAR = new GuiIcon(JojoMod.resLoc("textures/gui/sprites/cross.png"), SkillSprite.ICON_SIZE,
			SkillSprite.ICON_SIZE);
	/** How far from the centre the pointer is put for a number key or a scroll step, at scale 1. */
	private static final double POINTER_DISTANCE = 50;
	private static final int[] NO_ARC = {};

	private ResourceLocation texture = AbilitySelectionWheel.DEFAULT_TEXTURE;
	/** The classic look's numbers, in the colour of the Stand's skin. */
	private int classicNumberColor = BlitFloat.NO_TINT;
	private List<Choice> choices = List.of();
	/** What the pointer, a number key or a scroll step is on; null for nothing. */
	@Nullable private Choice pointedAt;
	/** Where the pointer rests: until it leaves this place it does not choose. Null while it does. */
	@Nullable private int[] restingPointer;

	@Nullable private WheelPlacementRules.Placement placement;
	private double numbersDistance = WheelRingStyle.INNER_NUMBERS;

	@Nullable private HotbarLine line;
	private long openedMillis = -1;
	private int grownEntry = -1;
	private long grownSinceMillis;

	public BarSelectionWheel() {
		super(Component.translatable("jojo_ripples.screen.ability_selection_wheel"));
	}

	@Override
	protected void init() {
		StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
		StandSkin skin = standPower != null ? StandSkinsLoader.getInstance().getSkin(standPower) : null;
		if (skin != null) {
			texture = skin.getTexture(AbilitySelectionWheel.DEFAULT_TEXTURE);
			classicNumberColor = skin.getColor();
		}
		boolean firstOpen = openedMillis < 0;
		if (firstOpen) {
			openedMillis = Util.getMillis();
		}
		choices = SkillBarChoices.all();
		place();
		if (WheelPlacementRules.shouldMoveCursorToCentre(firstOpen, placement, width, height)) {
			movePointer(placement.centreX(), placement.centreY());
		}
		else {
			restPointer();
		}
	}

	/** Puts the wheel where the skill wheel with as many skills stands; gives whether it has moved. */
	private boolean place() {
		WheelPlacementRules.Placement before = placement;
		int[] numberWidths = new int[choices.size()];
		for (int i = 0; i < numberWidths.length; i++) {
			String number = InputHandler.getInstance().hotbarNumberKeyLabel(i);
			numberWidths[i] = number != null ? font.width(number) : -1;
		}
		if (steelLook()) {
			WheelPlacementRules.R775Placement placed = WheelPlacementRules.placeR775(width, height, HotbarLine.overHotbarY(height),
					numberWidths, NO_ARC, false, font.lineHeight);
			placement = placed.placement();
			numbersDistance = placed.innerNumbers();
		}
		else {
			placement = WheelPlacementRules.place(width, height, WheelPlacementRules.ring(numberWidths.length, numberWidths,
					font.lineHeight, AbilitySelectionWheel.COUNTER_CLOCKWISE), List.of());
		}
		return before != null && !before.equals(placement);
	}

	/** The R775 look, unless the player chose the classic one or the Stand's skin draws a wheel of its own. */
	private boolean steelLook() {
		return !UiLook.classic() && AbilitySelectionWheel.DEFAULT_TEXTURE.equals(texture);
	}

	private void movePointer(double x, double y) {
		Window window = minecraft.getWindow();
		ClientCursorUtil.moveCursor(minecraft, x / window.getGuiScaledWidth() * window.getScreenWidth(),
				y / window.getGuiScaledHeight() * window.getScreenHeight());
		restPointer();
	}

	private void restPointer() {
		restingPointer = new int[] { ClientUtil.getScreenMouseX(), ClientUtil.getScreenMouseY() };
	}

	/** The bars and the pointer as they are now; a pointer that rests keeps what it was put on. */
	private void followPointer(int mouseX, int mouseY) {
		choices = SkillBarChoices.all();
		if (place()) {
			restingPointer = new int[] { mouseX, mouseY };
		}
		if (restingPointer != null && restingPointer[0] == mouseX && restingPointer[1] == mouseY) {
			return;
		}
		restingPointer = null;
		int entry = BarWheelRules.entryAt((mouseX - placement.centreX()) / (double) placement.scale(),
				(mouseY - placement.centreY()) / (double) placement.scale(), choices.size(),
				(steelLook() ? WheelRingRules.R775 : WheelRingRules.CLASSIC).hub());
		pointedAt = entry >= 0 ? choices.get(entry) : null;
	}

	/** The entry that is taken now. */
	private int lit() {
		int entry = choices.indexOf(pointedAt);
		return entry >= 0 ? entry : choices.indexOf(SkillBarChoices.shown());
	}

	/** The pointer on an entry, held there until the mouse moves, as on the skill wheel. */
	private void pointAt(int entry) {
		int[] at = WheelPlacementRules.sectorPos(placement.centreX(), placement.centreY(), placement.scale(), entry, choices.size(),
				POINTER_DISTANCE, AbilitySelectionWheel.COUNTER_CLOCKWISE);
		movePointer(at[0], at[1]);
		pointedAt = choices.get(entry);
	}

	/** Closes the wheel and shows the bar that is lit; nothing is chosen in the middle, where the open one is lit. */
	public void takeLit() {
		Choice chosen = pointedAt;
		onClose();
		if (chosen != null) {
			SkillBarChoices.choose(chosen);
		}
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		int entry = SkillBarChoices.numberKey(keyCode, scanCode);
		choices = SkillBarChoices.all();
		if (entry >= 0 && entry < choices.size()) {
			pointAt(entry);
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (scrollY == 0) {
			return false;
		}
		choices = SkillBarChoices.all();
		pointAt(BarWheelRules.step(lit(), choices.size(), scrollY > 0));
		return true;
	}

	/** Takes the entry clicked; in the middle the wheel stays open. */
	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		followPointer((int) mouseX, (int) mouseY);
		if (pointedAt == null) {
			return false;
		}
		takeLit();
		return true;
	}

	@Override
	public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		ScreenLetsUseWASD.syncMovementKeys(minecraft);
		followPointer(mouseX, mouseY);
		if (choices.size() == 1) {
			onClose();
			return;
		}
		super.render(guiGraphics, mouseX, mouseY, partialTick);
		int lit = lit();
		int current = choices.indexOf(SkillBarChoices.shown());
		Component name = name(choices.get(lit));
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		if (steelLook()) {
			float shown = Mth.clamp((Util.getMillis() - openedMillis) / (float) WheelRingStyle.FADE_IN_MILLIS, 0.0F, 1.0F);
			guiGraphics.setColor(1.0F, 1.0F, 1.0F, shown);
			renderSteel(guiGraphics, lit, current);
			guiGraphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
			RenderSystem.disableBlend();
			line = HotbarLine.of(name, List.of(), null, false, line);
			line.drawOverHotbar(guiGraphics, shown);
		}
		else {
			List<ScreenRectangle> occupied = renderClassic(guiGraphics, lit, current);
			RenderSystem.disableBlend();
			TooltipParams.set(TooltipParams.paperStyle());
			guiGraphics.renderTooltip(font, CjkText.split(font, name.copy().withStyle(ChatFormatting.BLACK),
					Math.max(1, width - 2 * AbilitySelectionWheel.TOOLTIP_MARGIN)),
					(screenWidth, screenHeight, x, y, tooltipWidth, tooltipHeight) -> AbilitySelectionWheel.positionTooltip(
							screenWidth, screenHeight, x, y, tooltipWidth, tooltipHeight, occupied), mouseX, mouseY);
		}
	}

	private void renderSteel(GuiGraphics guiGraphics, int lit, int current) {
		PoseStack pose = guiGraphics.pose();
		int entries = choices.size();
		int centreX = placement.centreX();
		int centreY = placement.centreY();
		float scale = placement.scale();
		int growth = growth(lit);
		int[] noTimes = new int[entries];
		Arrays.fill(noTimes, WheelRingArt.NO_TIME_LIMIT);
		WheelRingTexture.render(pose, minecraft, centreX, centreY,
				new WheelRingArt.Ring(entries, 0, 0, lit, false, current, 0, 0, growth, WheelRingArt.NO_TINT), noTimes, scale);
		for (int i = 0; i < entries; i++) {
			double angle = WheelRingRules.abilitySector(i, entries).middle();
			int step = i == lit && growth > 0 ? WheelRingStyle.HOVERED_ICON_STEP : 0;
			int[] at = WheelPlacementRules.pointAt(centreX, centreY, scale, angle, WheelRingStyle.INNER_ICONS + step);
			drawIcon(pose, choices.get(i), at, WheelPlacementRules.iconScale(scale));

			String number = InputHandler.getInstance().hotbarNumberKeyLabel(i);
			if (number != null) {
				at = WheelPlacementRules.pointAt(centreX, centreY, scale, angle, numbersDistance);
				float numberScale = WheelPlacementRules.numberScale(scale);
				AbilitySelectionWheel.pushScaleAt(pose, at[0], at[1], numberScale);
				DarkShadowText.draw(guiGraphics, font, Component.literal(number), at[0] - font.width(number) / 2,
						at[1] - font.lineHeight / 2, i == lit ? WheelRingStyle.NUMBER_HOVERED : WheelRingStyle.NUMBER, 1);
				AbilitySelectionWheel.popScale(pose, numberScale);
			}
		}
	}

	/** ROTP's ring, as the skill wheel draws it in the classic look; gives what its icons and numbers take of the screen. */
	private List<ScreenRectangle> renderClassic(GuiGraphics guiGraphics, int lit, int current) {
		List<ScreenRectangle> occupied = new ArrayList<>();
		PoseStack pose = guiGraphics.pose();
		int entries = choices.size();
		int centreX = placement.centreX();
		int centreY = placement.centreY();
		float scale = placement.scale();
		float size = WheelPlacementRules.scaledSize(256, scale);
		// as the skill wheel: half a unit off on a screen of an odd size
		float left = (width - size) / 2 + centreX - width / 2;
		float top = (height - size) / 2 + centreY - height / 2;
		for (int i = 0; i < entries; i++) {
			boolean highlight = i == lit;
			if (highlight) {
				pose.pushPose();
				pose.translate(centreX, centreY, 0);
				pose.scale(1.1F, 1.1F, 1);
				pose.translate(-centreX, -centreY, 10);
			}
			BlitFloat.blitRadial(pose, minecraft, texture, left, top, size, size, 0,
					(float) (-2 * Math.PI * i / entries), -1.0F / entries, ARGB.white(highlight ? 0.5F : 0.25F));
			if (highlight) {
				pose.popPose();
			}

			int[] at = WheelPlacementRules.sectorPos(centreX, centreY, scale, i, entries, WheelPlacementRules.ICON_RADIUS,
					AbilitySelectionWheel.COUNTER_CLOCKWISE);
			drawIcon(pose, choices.get(i), at, scale);
			boolean marked = i == current && !highlight;
			if (marked) {
				AbilitySelectionWheel.pushScaleAt(pose, at[0], at[1], scale);
				int slot = SkillSprite.ICON_SIZE / 2 + SkillSprite.ICON_OFFSET;
				ClassicHotbar.drawSelection(pose, false, at[0] - slot, at[1] - slot, BlitFloat.NO_TINT);
				AbilitySelectionWheel.popScale(pose, scale);
			}
			occupied.add(AbilitySelectionWheel.toRect(marked ? WheelPlacementRules.scaledAnchorBox(at[0], at[1], -12, -12, 24, 24, scale)
					: WheelPlacementRules.sectorIconBox(centreX, centreY, scale, i, entries, AbilitySelectionWheel.COUNTER_CLOCKWISE)));

			String number = InputHandler.getInstance().hotbarNumberKeyLabel(i);
			if (number != null) {
				at = WheelPlacementRules.sectorPos(centreX, centreY, scale, i, entries, WheelPlacementRules.DIGIT_RADIUS,
						AbilitySelectionWheel.COUNTER_CLOCKWISE);
				occupied.add(AbilitySelectionWheel.toRect(WheelPlacementRules.sectorLabelBox(centreX, centreY, scale, i, entries,
						font.width(number), font.lineHeight, AbilitySelectionWheel.COUNTER_CLOCKWISE)));
				AbilitySelectionWheel.pushScaleAt(pose, at[0], at[1], scale);
				guiGraphics.drawCenteredString(font, number, at[0], at[1] - font.lineHeight / 2, classicNumberColor);
				AbilitySelectionWheel.popScale(pose, scale);
			}
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
		}
		return occupied;
	}

	private void drawIcon(PoseStack pose, Choice choice, int[] middle, float scale) {
		GuiIcon icon = icon(choice);
		if (icon == null) {
			return;
		}
		AbilitySelectionWheel.pushScaleAt(pose, middle[0], middle[1], scale);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		icon.render(pose, middle[0] - SkillSprite.ICON_SIZE / 2, middle[1] - SkillSprite.ICON_SIZE / 2);
		AbilitySelectionWheel.popScale(pose, scale);
	}

	/** The picture the HUD has in its corner while that bar is open; null for a Stand without one. */
	@Nullable
	private static GuiIcon icon(Choice choice) {
		Power<?> power = SkillBarChoices.power(choice);
		return power == null ? NO_BAR : power instanceof StandPower standPower ? PowerHud.getStandIcon(standPower)
				: PowerHud.getPowerIcon(power.getPowerType());
	}

	private static Component name(Choice choice) {
		Power<?> power = SkillBarChoices.power(choice);
		return power != null ? power.getName() : Component.translatable("gui.none");
	}

	/** How far the lit sector has grown since it was lit, in whole pixels. */
	private int growth(int lit) {
		long now = Util.getMillis();
		if (lit != grownEntry) {
			grownEntry = lit;
			grownSinceMillis = now;
		}
		float left = 1.0F - Mth.clamp((now - grownSinceMillis) / (float) WheelRingStyle.GROWTH_MILLIS, 0.0F, 1.0F);
		return Math.round(WheelRingStyle.HOVERED_GROWTH * (1.0F - left * left));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {}
}
