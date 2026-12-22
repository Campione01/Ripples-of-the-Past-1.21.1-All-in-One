package rotp.core.client.ui;

import rotp.core.client.ui.utils.CjkText;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

import javax.annotation.Nullable;
import org.joml.Vector2i;
import org.joml.Vector2ic;

import rotp.core.api.client.render.AbilitySelectionSurface;
import rotp.core.api.client.render.AbilitySelectionVisualPolicies;
import rotp.core.api.skillbar.SelectionWheelRing;
import rotp.core.api.skillbar.SelectionWheelRings;
import rotp.core.api.skillbar.SkillBarExtraRow;
import rotp.core.api.skillbar.SkillBarExtraRows;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.input.ExtraRowControls;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.WheelRingControls;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.input.controlscheme.ClientControlScheme.AbilityControlsEntry;
import rotp.core.client.input.controlscheme.ClientControlScheme.HotbarSlot;
import rotp.core.client.input.controlscheme.ExtraRowRules;
import rotp.core.client.input.controlscheme.HotbarSelectionRules;
import rotp.core.client.input.controlscheme.WheelExtraRowRules;
import rotp.core.client.input.controlscheme.WheelPlacementRules;
import rotp.core.client.input.controlscheme.WheelRingRules;
import rotp.core.client.input.controlscheme.WheelRingSelection;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.standskin.sprites.AbilityIconSprites;
import rotp.core.client.ui.hud_power.ClassicHotbar;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.client.ui.hud_power.PowerHudControlsElement;
import rotp.core.client.ui.hud_power.SlotFrameAtlas;
import rotp.core.client.ui.hud_power.SlotFrames;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.client.util.ClientCursorUtil;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.Moveset;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.compat.v1_21_4.missingmethods.ARGB;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor.ARGB32;
import net.minecraft.util.Mth;
import net.minecraft.util.FormattedCharSequence;
public class AbilitySelectionWheel extends Screen implements ScreenLetsUseWASD {
	protected static final ResourceLocation DEFAULT_TEXTURE = JojoMod.resLoc("textures/ability_wheel.png");
	/** The arc an add-on's row of the bar takes under the ring (H1-D19), drawn at the ring's scale. */
	protected static final ResourceLocation EXTRA_ROW_TEXTURE = JojoMod.resLoc("textures/ability_wheel_ring.png");
	private static final float EXTRA_ROW_HIGHLIGHT_SCALE = 1.05F;
	/** The R775 key labels: as drawn, over the hovered slot, over a slot that cannot be used. */
	private static final int DIGIT_COLOR = 0xFFE8EEF8;
	private static final int DIGIT_HOVERED_COLOR = 0xFFFFF0A0;
	private static final int DIGIT_UNUSABLE_COLOR = 0xFF8A94A8;
	private static final long SPARK_MILLIS = 300;
	/** The lines under the crosshair for an entry of an add-on's ring. */
	private static final int DETAIL_COLOR = 0xFFC8CCD4;
	/** What is left of an entry's time, as vanilla draws an item's durability: over the icon's foot. */
	private static final int TIME_BAR_WIDTH = 13;
	private static final int TOOLTIP_MARGIN = 4;
	private static final ClientTooltipPositioner TOOLTIP_POSITIONER = (screenWidth, screenHeight, mouseX, mouseY, tooltipWidth, tooltipHeight) -> {
		Vector2ic pos = DefaultTooltipPositioner.INSTANCE.positionTooltip(screenWidth, screenHeight, mouseX, mouseY, tooltipWidth, tooltipHeight);
		return new Vector2i(
				Mth.clamp(pos.x(), TOOLTIP_MARGIN, Math.max(TOOLTIP_MARGIN, screenWidth - tooltipWidth - TOOLTIP_MARGIN)),
				Mth.clamp(pos.y(), TOOLTIP_MARGIN, Math.max(TOOLTIP_MARGIN, screenHeight - tooltipHeight - TOOLTIP_MARGIN)));
	};

	private static Vector2ic positionTooltip(int screenWidth, int screenHeight,
			int mouseX, int mouseY, int tooltipWidth, int tooltipHeight,
			List<ScreenRectangle> occupied) {
		Vector2ic preferred = TOOLTIP_POSITIONER.positionTooltip(
				screenWidth, screenHeight, mouseX, mouseY, tooltipWidth, tooltipHeight);
		if (tooltipFits(preferred.x(), preferred.y(), tooltipWidth, tooltipHeight,
				screenWidth, screenHeight, occupied)) {
			return preferred;
		}
		int maxX = screenWidth - tooltipWidth - TOOLTIP_MARGIN;
		int maxY = screenHeight - tooltipHeight - TOOLTIP_MARGIN;
		if (maxX < TOOLTIP_MARGIN || maxY < TOOLTIP_MARGIN) return preferred;

		List<Integer> xs = new ArrayList<>(List.of(preferred.x(), TOOLTIP_MARGIN, maxX));
		List<Integer> ys = new ArrayList<>(List.of(preferred.y(), TOOLTIP_MARGIN, maxY));
		// A nearest clear position lies at the preferred coordinate or a label edge.
		for (ScreenRectangle bounds : occupied) {
			xs.add(bounds.left() - tooltipWidth - TOOLTIP_MARGIN);
			xs.add(bounds.right() + TOOLTIP_MARGIN);
			ys.add(bounds.top() - tooltipHeight - TOOLTIP_MARGIN);
			ys.add(bounds.bottom() + TOOLTIP_MARGIN);
		}
		Vector2ic best = preferred;
		long bestDistance = Long.MAX_VALUE;
		for (int x : xs) {
			if (x < TOOLTIP_MARGIN || x > maxX) continue;
			for (int y : ys) {
				if (y < TOOLTIP_MARGIN || y > maxY
						|| !tooltipFits(x, y, tooltipWidth, tooltipHeight,
								screenWidth, screenHeight, occupied)) continue;
				long dx = (long) x - preferred.x();
				long dy = (long) y - preferred.y();
				long distance = dx * dx + dy * dy;
				if (distance < bestDistance) {
					best = new Vector2i(x, y);
					bestDistance = distance;
				}
			}
		}
		// No clear placement: keep the full tooltip and labels at the legacy position.
		return best;
	}

	private static boolean tooltipFits(int x, int y, int tooltipWidth, int tooltipHeight,
			int screenWidth, int screenHeight, List<ScreenRectangle> occupied) {
		// Vanilla's three-pixel padding plus its one-pixel outer edge.
		ScreenRectangle tooltip = new ScreenRectangle(x - TOOLTIP_MARGIN, y - TOOLTIP_MARGIN,
				tooltipWidth + TOOLTIP_MARGIN * 2, tooltipHeight + TOOLTIP_MARGIN * 2);
		return tooltip.left() >= 0 && tooltip.top() >= 0
				&& tooltip.right() <= screenWidth && tooltip.bottom() <= screenHeight
				&& occupied.stream().noneMatch(tooltip::overlaps);
	}

	protected ResourceLocation texture;
	public ClientControlScheme.Hotbar abilities;
	protected StandSkin standSkin;

	public AbilitySelectionWheel(ClientControlScheme.Hotbar abilities) {
		super(Component.translatable("jojo_ripples.screen.ability_selection_wheel"));
		this.abilities = abilities;
	}
	
	public void init() {
		StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
		if (standPower != null) {
			StandSkinsLoader skinLoader = StandSkinsLoader.getInstance();
			standSkin = skinLoader.getSkin(standPower);
			if (standSkin != null) {
				texture = standSkin.getTexture(DEFAULT_TEXTURE);
			}
		}
		if (texture == null) {
			texture = DEFAULT_TEXTURE;
		}
		boolean firstOpen = !opened;
		opened = true;
		placeCentre(firstOpen);
	}

	/** It opens on the bar's own key and is placed off the bar (WheelPlacementRules). */
	@Override
	public boolean hidesSkillBar() {
		return false;
	}

	/** Where and at what scale the ring is drawn and read from (WheelPlacementRules). */
	protected int centreX;
	protected int centreY;
	protected float wheelScale = 1.0F;
	private WheelPlacementRules.Placement currentPlacement;
	private boolean opened;
	private boolean relayoutIgnorePending;
	private int placedWidth = -1;
	private int placedHeight = -1;
	private List<ScreenRectangle> cachedHudBars = List.of();
	private List<WheelPlacementRules.Box> cachedRing = List.of();
	private List<WheelPlacementRules.Box> cachedExtraRow = List.of();
	private int placedRingDisc;
	/** An add-on's ring as last asked for, null for none, and what the pointer is on there. */
	@Nullable private SelectionWheelRings.Active secondRing;
	private int secondRingRowSlots;
	private final WheelRingSelection ringSelection = new WheelRingSelection();

	private void placeCentre(boolean firstOpen) {
		if (abilities == null || PowerHud.abilityHUDInstance == null) {
			centreX = this.width / 2;
			centreY = this.height / 2;
			wheelScale = 1.0F;
			currentPlacement = new WheelPlacementRules.Placement(
					centreX, centreY, 1.0F, new WheelPlacementRules.Box(centreX, centreY, 0, 0), true);
			placedWidth = this.width;
			placedHeight = this.height;
			cachedHudBars = List.of();
			cachedRing = List.of();
			cachedExtraRow = List.of();
			return;
		}
		boolean changed = refreshPlacement();
		if (currentPlacement != null
				&& WheelPlacementRules.shouldMoveCursorToCentre(firstOpen, currentPlacement, this.width, this.height)) {
			// the pointer is at the screen's middle when the screen opens (or where R773 placed it on resize): take it to the new centre, ignored until it moves
			Window window = minecraft.getWindow();
			ClientCursorUtil.moveCursor(minecraft, centreX / (double) window.getGuiScaledWidth() * window.getScreenWidth(),
					centreY / (double) window.getGuiScaledHeight() * window.getScreenHeight());
			mouseIgnorePos = new int[] { ClientUtil.getScreenMouseX(), ClientUtil.getScreenMouseY() };
			relayoutIgnorePending = false;
		}
		else if (!firstOpen && changed) {
			relayoutIgnorePending = true;
		}
	}

	private boolean refreshPlacement() {
		askSecondRing();
		int prevX = centreX;
		int prevY = centreY;
		float prevScale = wheelScale;
		if (abilities == null || PowerHud.abilityHUDInstance == null) {
			centreX = this.width / 2;
			centreY = this.height / 2;
			wheelScale = 1.0F;
			currentPlacement = new WheelPlacementRules.Placement(
					centreX, centreY, 1.0F, new WheelPlacementRules.Box(centreX, centreY, 0, 0), true);
			placedWidth = this.width;
			placedHeight = this.height;
			cachedHudBars = List.of();
			cachedRing = List.of();
			cachedExtraRow = List.of();
			return centreX != prevX || centreY != prevY || wheelScale != prevScale;
		}
		List<ScreenRectangle> hudBars = PowerHud.abilityHUDInstance.controls.barBounds(minecraft.font.lineHeight);
		List<WheelPlacementRules.Box> ring = ringBoxes();
		List<WheelPlacementRules.Box> extra = extraRowBoxes();
		int ringDisc = secondRing == null ? 0 : Math.max(WheelRingRules.BAND.discRadius(),
				steelLook() ? WheelPlacementRules.DISC_RADIUS_R775 : WheelPlacementRules.DISC_RADIUS);
		if (currentPlacement != null
				&& this.width == placedWidth
				&& this.height == placedHeight
				&& hudBars.equals(cachedHudBars)
				&& ring.equals(cachedRing)
				&& extra.equals(cachedExtraRow)
				&& ringDisc == placedRingDisc) {
			return false;
		}
		placedRingDisc = ringDisc;
		placedWidth = this.width;
		placedHeight = this.height;
		cachedHudBars = List.copyOf(hudBars);
		cachedRing = List.copyOf(ring);
		cachedExtraRow = List.copyOf(extra);
		List<WheelPlacementRules.Box> bars = new ArrayList<>(hudBars.size());
		for (ScreenRectangle bar : hudBars) {
			bars.add(new WheelPlacementRules.Box(bar.left(), bar.top(), bar.width(), bar.height()));
		}
		WheelPlacementRules.Placement placement = secondRing != null
				? WheelPlacementRules.place(this.width, this.height, bars, ring, extra, ringDisc)
				: steelLook()
				? WheelPlacementRules.place(this.width, this.height, bars, ring, extra, WheelPlacementRules.DISC_RADIUS_R775)
				: WheelPlacementRules.place(this.width, this.height, bars, ring, extra);
		currentPlacement = placement;
		centreX = placement.centreX();
		centreY = placement.centreY();
		wheelScale = placement.scale();
		return centreX != prevX || centreY != prevY || wheelScale != prevScale;
	}

	private List<WheelPlacementRules.Box> ringBoxes() {
		List<HotbarSlot> sectors = shownSlots();
		boolean[] selectable = abilities.selectableSlots();
		int[] widths = new int[sectors.size()];
		for (int i = 0; i < widths.length; i++) {
			String digit = InputHandler.getInstance().hotbarNumberKeyLabel(
					HotbarSelectionRules.numberKeyOfSlot(sectors.get(i).index, selectable));
			widths[i] = digit != null ? minecraft.font.width(digit) : -1;
		}
		return steelLook()
				? WheelPlacementRules.ring(widths.length, widths, minecraft.font.lineHeight, COUNTER_CLOCKWISE,
						WheelPlacementRules.FRAME_SIZE_R775, WheelPlacementRules.DIGIT_RADIUS_R775)
				: WheelPlacementRules.ring(widths.length, widths, minecraft.font.lineHeight, COUNTER_CLOCKWISE);
	}

	private List<WheelPlacementRules.Box> extraRowBoxes() {
		SkillBarExtraRows.Active extraRow = ExtraRowControls.rowBeside(InputHandler.getInstance(), abilities);
		if (extraRow != null) {
			int slots = extraRow.row().slots().size();
			int powerSelectable = ExtraRowControls.powerSelectable(abilities);
			int[] extraWidths = new int[slots];
			for (int i = 0; i < slots; i++) {
				String digit = InputHandler.getInstance().hotbarNumberKeyLabel(ExtraRowRules.numberKeyOfSlot(i, powerSelectable));
				extraWidths[i] = digit != null ? minecraft.font.width(digit) : -1;
			}
			int titleWidth = minecraft.font.width(PowerHudControlsElement.fitted(minecraft.font, extraRow.row().title(),
					PowerHudControlsElement.EXTRA_ROW_TITLE_WIDTH));
			// the R775 arc does not grow its hovered slot
			return WheelPlacementRules.extraRow(slots, extraWidths, titleWidth, minecraft.font.lineHeight,
					steelLook() ? 1.0 : EXTRA_ROW_HIGHLIGHT_SCALE);
		}
		return List.of();
	}
	
	@Nullable protected int[] mouseIgnorePos = null;
	public void setIgnoreMouseUntilMove(OptionalInt newSelectedSlot) {
		Window window = minecraft.getWindow();
		long windowHandle = window.getWindow();
//		if (mouseIgnorePos == null) {
//			GLFW.glfwSetInputMode(windowHandle, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_HIDDEN);
//		}
		if (newSelectedSlot.isPresent()) {
			double width = (double)window.getScreenWidth();
			double height = (double)window.getScreenHeight();
			List<HotbarSlot> sectors = shownSlots();
			int[] pos = posAtSector(sectors.indexOf(abilities.slots.get(newSelectedSlot.getAsInt())), sectors.size(), 50);
			double xpos = pos[0] / (double)window.getGuiScaledWidth() * width;
			double ypos = pos[1] / (double)window.getGuiScaledHeight() * height;
			ClientCursorUtil.moveCursor(minecraft, xpos, ypos);
		}
		ringSelection.leave();
		mouseIgnorePos = new int[] { ClientUtil.getScreenMouseX(), ClientUtil.getScreenMouseY() };
	}

	/** The pointer on a slot of the add-on's row (a scroll step into it), held there until the mouse moves, as for the ring. */
	public void pointAtExtraSlot(int extraSlot) {
		SkillBarExtraRows.Active row = ExtraRowControls.rowBeside(InputHandler.getInstance(), abilities);
		if (row == null) {
			return;
		}
		Window window = minecraft.getWindow();
		int[] pos = WheelPlacementRules.extraSlotPos(centreX, centreY, wheelScale, extraSlot, row.row().slots().size(), WheelExtraRowRules.ICON_RADIUS);
		double guiWidth = window.getGuiScaledWidth();
		double guiHeight = window.getGuiScaledHeight();
		ClientCursorUtil.moveCursor(minecraft, pos[0] / guiWidth * window.getScreenWidth(),
				pos[1] / guiHeight * window.getScreenHeight());
		ringSelection.leave();
		mouseIgnorePos = new int[] { ClientUtil.getScreenMouseX(), ClientUtil.getScreenMouseY() };
	}

	/** Whether the pointer is on an add-on's ring, an empty or a locked place included: the number keys are that ring's then. */
	public boolean isOnRing() {
		return ringSelection.place() >= 0;
	}

	/** The pointer on the ring's place with this number, held there until the mouse moves, as for the wheel's own; none, no change. */
	public void pointAtRingNumber(int number) {
		int place = secondRing != null ? secondRing.ring().placeOfNumber(number) : -1;
		if (place >= 0) {
			pointAtRing(place);
		}
	}

	private void pointAtRing(int place) {
		Window window = minecraft.getWindow();
		int[] pos = ringPos(place, WheelRingRules.BAND.icons());
		ClientCursorUtil.moveCursor(minecraft, pos[0] / (double) window.getGuiScaledWidth() * window.getScreenWidth(),
				pos[1] / (double) window.getGuiScaledHeight() * window.getScreenHeight());
		ringSelection.pointAt(secondRing.ring(), place);
		mouseIgnorePos = new int[] { ClientUtil.getScreenMouseX(), ClientUtil.getScreenMouseY() };
	}

	private int[] ringPos(int place, double distance) {
		double[] at = WheelRingRules.placePoint(place, secondRing.ring().places().size(), secondRingRowSlots, WheelRingRules.BAND,
				distance * wheelScale);
		return new int[] { centreX + (int) Math.floor(at[0]), centreY + (int) Math.floor(at[1]) };
	}

	private void askSecondRing() {
		secondRing = abilities != null ? WheelRingControls.ring() : null;
		SkillBarExtraRows.Active row = secondRing != null ? ExtraRowControls.rowBeside(InputHandler.getInstance(), abilities) : null;
		secondRingRowSlots = row != null ? row.row().slots().size() : 0;
	}

	private int ringPlaceAt(int mouseX, int mouseY) {
		return secondRing == null ? -1 : WheelRingRules.placeAt((mouseX - centreX) / (double) wheelScale,
				(mouseY - centreY) / (double) wheelScale, secondRing.ring().places().size(), secondRingRowSlots, WheelRingRules.BAND);
	}

	/** A scroll step through the abilities, the bar's extra row and on into an add-on's ring, round; false without a ring. */
	public boolean scrollThroughRing(boolean backwards) {
		InputHandler input = InputHandler.getInstance();
		askSecondRing();
		if (secondRing == null || !input.isSelectingAbility(abilities)) {
			return false;
		}
		int slots = abilities.slots.size();
		int rowSlots = secondRingRowSlots;
		int position = isOnRing() ? slots + rowSlots + ringSelection.place()
				: ExtraRowRules.position(rowSlots > 0 && ExtraRowControls.isFocused(abilities), abilities.slotIndex,
						ExtraRowControls.selectedSlot(), slots);
		int next = ExtraRowRules.cycle(position, WheelRingRules.scrollStops(abilities.selectableSlots(), rowSlots, secondRing.ring()),
				0, backwards);
		if (next >= slots + rowSlots) {
			pointAtRing(next - slots - rowSlots);
		}
		else if (next >= slots) {
			ExtraRowControls.pickFromWheel(next - slots);
			pointAtExtraSlot(next - slots);
		}
		else if (next >= 0) {
			abilities.pickSlot(next);
			setIgnoreMouseUntilMove(OptionalInt.of(next));
		}
		return true;
	}

	/**
	 * The wheel's key let go: takes the ring's entry pointed at. False when the pointer is not on the ring, and the wheel's own
	 * pick goes on; true on an empty or locked place too, where nothing is taken and no ability of the bar is used instead.
	 */
	public boolean letGoOnRing() {
		if (!isOnRing()) {
			return false;
		}
		takeRingEntry();
		return true;
	}

	/**
	 * Takes the ring's entry pointed at, asked for again: nothing for an empty or locked place, or an entry gone since it was
	 * drawn. The wheel goes down before the add-on is called, so that a screen it opens stays.
	 */
	public void takeRingEntry() {
		SelectionWheelRings.Active now = WheelRingControls.ring();
		ResourceLocation id = ringSelection.id();
		int place = now != null ? now.ring().placeOf(id) : -1;
		if (place < 0 || !now.ring().places().get(place).canPick()) {
			return;
		}
		ringSelection.leave();
		closeKeepingSelection();
		SelectionWheelRings.pick(now, id);
	}

	protected int[] posAtSector(int index, int count, double distFromCenter) {
		return WheelPlacementRules.sectorPos(centreX, centreY, wheelScale, index, count, distFromCenter, COUNTER_CLOCKWISE);
	}
	
	public boolean checkIsIgnoringMouse(int mouseX, int mouseY) {
//		long window = minecraft.getWindow().getWindow();
		if (mouseIgnorePos != null && (mouseIgnorePos[0] != mouseX || mouseIgnorePos[1] != mouseY)) {
//			GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
			mouseIgnorePos = null;
		}
		return mouseIgnorePos != null;
	}
	
	protected static final boolean COUNTER_CLOCKWISE = true;

	/** The wheel's sectors: a slot with nothing to draw gets none. */
	private List<HotbarSlot> shownSlots() {
		List<HotbarSlot> shown = new ArrayList<>();
		for (HotbarSlot slot : abilities.slots) {
			if (slot.showAbility() != null) {
				shown.add(slot);
			}
		}
		return shown;
	}

	@Override
	public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		ScreenLetsUseWASD.syncMovementKeys(minecraft);
		List<HotbarSlot> sectors = abilities != null ? shownSlots() : List.of();
		if (abilities == null || sectors.isEmpty() || !InputHandler.getInstance().isSelectingAbility(abilities)) {
			onClose();
			return;
		}
		super.render(guiGraphics, mouseX, mouseY, partialTick);
		if (refreshPlacement() || relayoutIgnorePending) {
			relayoutIgnorePending = false;
			mouseIgnorePos = new int[] { mouseX, mouseY };
		}

		float width = WheelPlacementRules.scaledSize(256, wheelScale);
		float height = WheelPlacementRules.scaledSize(256, wheelScale);
		float x = (this.width - width) / 2f + centreX - this.width / 2;
		float y = (this.height - height) / 2f + centreY - this.height / 2;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		int textColor = standSkin != null ? standSkin.getColor() : 0xFFFFFFFF;
		
		boolean ignoreMouse = checkIsIgnoringMouse(mouseX, mouseY);
		boolean[] selectable = abilities.selectableSlots();
		SkillBarExtraRows.Active extraRow = ExtraRowControls.rowBeside(InputHandler.getInstance(), abilities);
		int extraSlots = extraRow != null ? extraRow.row().slots().size() : 0;
		WheelPlacementRules.Target target = WheelPlacementRules.resolveTarget(
				ignoreMouse,
				abilities.slotIndex,
				selectable,
				extraSlots,
				extraRow != null && ExtraRowControls.isFocused(abilities),
				ExtraRowControls.selectedSlot(),
				ignoreMouse || extraRow == null ? -1 : extraSlotAt(mouseX, mouseY, extraRow),
				ignoreMouse ? -1 : getSlotIndexAt(mouseX, mouseY));
		ringSelection.update(secondRing != null ? secondRing.ring() : null, ignoreMouse, ringPlaceAt(mouseX, mouseY));
		hoveredSlotIndex = isOnRing() ? -1 : target.slotIndex();
		hoveredExtraSlot = isOnRing() ? -1 : target.extraSlot();

		boolean steel = steelLook();
		int ringColor = textColor;
		if (!steel && isOnRing()) {
			textColor = dimmed(textColor);
		}
		List<ScreenRectangle> tooltipObstacles = new ArrayList<>(cachedHudBars);
		if (steel) {
			renderSteelRing(guiGraphics, sectors, selectable, extraRow, textColor, partialTick, tooltipObstacles);
		}
		else {
			renderClassicRing(guiGraphics, sectors, selectable, x, y, width, height, textColor, partialTick, tooltipObstacles);
		}
		if (extraRow != null) {
			renderExtraRow(guiGraphics, extraRow.row(), textColor, tooltipObstacles);
		}
		if (secondRing != null) {
			renderSecondRing(guiGraphics, secondRing.ring(), ringColor, tooltipObstacles);
		}
		RenderSystem.disableBlend();

		abilityNames.clear();
		entryLines.clear();
		if (isOnRing()) {
			hoveredSlot = null;
			SelectionWheelRing.Entry entry = secondRing.ring().places().get(ringSelection.place());
			if (entry.name() != null) {
				abilityNames.add(entry.name().copy().withStyle(ChatFormatting.BLACK));
			}
			if (entry.isLocked()) {
				entryLines.add(entry.lockedReason());
			}
			entryLines.addAll(entry.lines());
		}
		else if (hoveredExtraSlot >= 0 && extraRow != null) {
			if (!ignoreMouse) {
				ExtraRowControls.pickFromWheel(hoveredExtraSlot);
			}
			hoveredSlot = null;
			abilityNames.add(extraRow.row().slots().get(hoveredExtraSlot).name().copy().withStyle(ChatFormatting.BLACK));
		}
		else if (hoveredSlotIndex != -1 && !abilities.slots.isEmpty()) {
			if (!ignoreMouse) {
				abilities.pickSlot(hoveredSlotIndex);
			}

			hoveredSlot = abilities.slots.get(hoveredSlotIndex);
			for (InputMethod inputMethod : InputMethod.values()) {
				AbilityControlsEntry abilityPath = hoveredSlot.getBaseBind(inputMethod);
				if (abilityPath == null) continue;
				Power<?> power = ClientPowerCache.getPower(abilityPath.powerClass());	if (power == null) continue;
				Moveset moveset = power.getMoveset();									if (moveset == null) continue;
				// 1.16 drawHotbarText named the action the slot resolves to now, the one its icon shows
				AbilityConditionCheck resolved = abilityPath.getAbility();
				Ability ability = resolved != null ? resolved.ability : moveset.getAbility(abilityPath.abilityName());
				if (ability == null) continue;

				abilityNames.add(ability.getName(power).copy().withStyle(ChatFormatting.BLACK));
			}
		}
		else {
			hoveredSlot = null;
		}
		if (!abilityNames.isEmpty()) {
			if (steel && renderHollowReadout(guiGraphics, hoveredExtraSlot < 0)) {
				return;
			}
			if (steel) {
				// named in the paper tooltip after all: it keeps off the crosshair too
				tooltipObstacles.add(new ScreenRectangle(this.width / 2 - WheelHollowReadout.CROSSHAIR_HALF,
						this.height / 2 - WheelHollowReadout.CROSSHAIR_HALF,
						2 * WheelHollowReadout.CROSSHAIR_HALF, 2 * WheelHollowReadout.CROSSHAIR_HALF));
			}
			TooltipParams.set(TooltipParams.paperStyle());
			List<FormattedCharSequence> tooltipLines = new ArrayList<>();
			for (Component name : abilityNames) {
				tooltipLines.addAll(CjkText.split(font, name, Math.max(1, this.width - TOOLTIP_MARGIN * 2)));
			}
			for (Component line : entryLines) {
				tooltipLines.addAll(CjkText.split(font, Component.empty().withStyle(ChatFormatting.DARK_GRAY).append(line),
						Math.max(1, this.width / 2 - TOOLTIP_MARGIN * 2)));
			}
			ClientTooltipPositioner positioner = (viewportWidth, viewportHeight,
					anchorX, anchorY, tooltipWidth, tooltipHeight) -> positionTooltip(
							viewportWidth, viewportHeight, anchorX, anchorY,
							tooltipWidth, tooltipHeight, tooltipObstacles);
			guiGraphics.renderTooltip(font, tooltipLines, positioner, mouseX, mouseY);
		}
	}

	/**
	 * ROTP's ring: a translucent disc per sector, the hovered one lifted and grown, the icons and the key labels over it;
	 * the R775 ring's cooldowns and current slot in the official skill bar's pieces (ClassicHotbar).
	 */
	private void renderClassicRing(GuiGraphics guiGraphics, List<HotbarSlot> sectors, boolean[] selectable,
			float x, float y, float width, float height, int textColor, float partialTick, List<ScreenRectangle> tooltipObstacles) {
		PoseStack pose = guiGraphics.pose();
		int n = sectors.size();
		float angle0 = 0;
		float fill = 1f / n;
		float angleStep = 2 * (float) Math.PI * fill;
		if (COUNTER_CLOCKWISE) {
			angleStep = -angleStep;
			fill = -fill;
		}

		AbilityIconSprites abilityIconSprites = StandSkinsLoader.getInstance().abilityIcons;
		for (int i = 0; i < n; i++) {
			HotbarSlot slot = sectors.get(i);
			AbilityConditionCheck ability = slot.showAbility();
			boolean showAbility = ability != null;
			Power<?> abilityCtx = ability != null && minecraft.player != null ? ability.ability.getUserPower(minecraft.player) : null;
			TextureAtlasSprite abilitySprite = ability != null ? abilityIconSprites.getAbilityIcon(ability.ability, abilityCtx, standSkin) : null;

			if (slot.index == hoveredSlotIndex && !selectable[slot.index]) {
				hoveredSlotIndex = -1;
			}
			boolean highlight = slot.index == hoveredSlotIndex;
			float alpha = highlight ? 0.5f : 0.25f;
			int sectorTint = ARGB.white(alpha);
			if (highlight && ability != null) {
				sectorTint = AbilitySelectionVisualPolicies.selectionTint(
						ability.ability,
						abilityCtx,
						PowerHudControlsElement.drawnCondition(ability),
						AbilitySelectionSurface.SELECTION_WHEEL_HOVERED,
						sectorTint);
			}
			if (highlight) {
				pose.pushPose();
				pose.translate(centreX, centreY, 0);
				pose.scale(1.1f, 1.1f, 1);
				pose.translate(-centreX, -centreY, 10);
			}
			BlitFloat.blitRadial(pose, Minecraft.getInstance(), texture, 
					x, y, width, height, 0, 
					angle0, fill, sectorTint);
			angle0 += angleStep;
			if (highlight) {
				pose.popPose();
			}
			
			if (abilitySprite != null) {
				int[] iconPos = posAtSector(i, n, WheelPlacementRules.ICON_RADIUS);
				float iconWidth = 16;
				float iconHeight = 16;
				int iconColor = PowerHudControlsElement.abilityColor(BlitFloat.NO_TINT, ability);
				pushScaleAt(pose, iconPos[0], iconPos[1]);
				ability.ability.renderAbilityIcon(abilityCtx, guiGraphics, abilitySprite,
						iconPos[0] - iconWidth / 2, iconPos[1] - iconHeight / 2, iconColor);
				// an icon drawn from an item ends with blending off, as on the HUD
				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
				float slotX = iconPos[0] - iconWidth / 2 - 3;
				float slotY = iconPos[1] - iconHeight / 2 - 3;
				PowerHudControlsElement.renderClassicCooldownFill(guiGraphics, slotX, slotY,
						PowerHudControlsElement.cooldownRatio(ability.ability, abilityCtx, partialTick));
				boolean current = slot.index == abilities.slotIndex && !highlight;
				if (current) {
					ClassicHotbar.drawSelection(pose, false, slotX, slotY, BlitFloat.NO_TINT);
				}
				popScale(pose);
				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
				tooltipObstacles.add(toRect(current
						? WheelPlacementRules.scaledAnchorBox(iconPos[0], iconPos[1], -12, -12, 24, 24, wheelScale)
						: WheelPlacementRules.sectorIconBox(centreX, centreY, wheelScale, i, n, COUNTER_CLOCKWISE)));
			}
			

			if (showAbility) {
				String digit = InputHandler.getInstance().hotbarNumberKeyLabel(HotbarSelectionRules.numberKeyOfSlot(slot.index, selectable));
				if (digit != null) {
					int[] digitPos = posAtSector(i, n, WheelPlacementRules.DIGIT_RADIUS);
					int digitWidth = minecraft.font.width(digit);
					tooltipObstacles.add(toRect(WheelPlacementRules.sectorLabelBox(
							centreX, centreY, wheelScale, i, n, digitWidth, minecraft.font.lineHeight, COUNTER_CLOCKWISE)));
					pushScaleAt(pose, digitPos[0], digitPos[1]);
					guiGraphics.drawCenteredString(minecraft.font, digit,
							digitPos[0], digitPos[1] - minecraft.font.lineHeight / 2, textColor);
					popScale(pose);
					RenderSystem.enableBlend();
					RenderSystem.defaultBlendFunc();
				}
			}
		}
	}

	/**
	 * The R775 ring (UiLook.NEW): the even-rim steel band painted at the wheel's scale, the hovered sector outlined in gold
	 * over its glow, each icon in its frame (the hovered one in the larger gold frame, the current one in gold with a pip on
	 * the rim), a cooldown veiled from below, the key labels out past the band.
	 */
	private void renderSteelRing(GuiGraphics guiGraphics, List<HotbarSlot> sectors, boolean[] selectable,
			@Nullable SkillBarExtraRows.Active extraRow, int textColor, float partialTick, List<ScreenRectangle> tooltipObstacles) {
		PoseStack pose = guiGraphics.pose();
		int n = sectors.size();
		int hovered = -1;
		int current = -1;
		for (int i = 0; i < n; i++) {
			HotbarSlot slot = sectors.get(i);
			if (slot.index == hoveredSlotIndex) {
				if (selectable[slot.index]) {
					hovered = i;
				}
				else {
					hoveredSlotIndex = -1;
				}
			}
			if (slot.index == abilities.slotIndex) {
				current = i;
			}
		}
		int arcSlots = extraRow != null ? extraRow.row().slots().size() : 0;
		int arcCurrent = extraRow != null && ExtraRowControls.isFocused(abilities) ? ExtraRowControls.selectedSlot() : -1;
		int glow = glowTint(hovered >= 0 ? sectors.get(hovered).showAbility() : null, textColor);
		WheelRingTexture.render(pose, minecraft, centreX, centreY,
				new WheelRingArt.Ring(n, hovered, current, arcSlots, hoveredExtraSlot, arcCurrent), wheelScale, glow);

		AbilityIconSprites abilityIconSprites = StandSkinsLoader.getInstance().abilityIcons;
		boolean lit = sparkLit();
		for (int i = 0; i < n; i++) {
			HotbarSlot slot = sectors.get(i);
			AbilityConditionCheck ability = slot.showAbility();
			if (ability == null) {
				continue;
			}
			Power<?> abilityCtx = minecraft.player != null ? ability.ability.getUserPower(minecraft.player) : null;
			TextureAtlasSprite abilitySprite = abilityIconSprites.getAbilityIcon(ability.ability, abilityCtx, standSkin);
			boolean highlight = i == hovered;
			// shown but not selectable: the look of a locked ability ("Show locked abilities")
			boolean locked = !selectable[slot.index];
			boolean usable = drawnUsable(ability);
			float cooldown = PowerHudControlsElement.cooldownRatio(ability.ability, abilityCtx, partialTick);
			SlotFrameAtlas.Frame frame = highlight ? (lit ? SlotFrameAtlas.Frame.HOVERED_LIT : SlotFrameAtlas.Frame.HOVERED)
					: i == current ? SlotFrameAtlas.Frame.CURRENT
					: locked ? SlotFrameAtlas.Frame.LOCKED
					: !usable ? SlotFrameAtlas.Frame.UNUSABLE
					: cooldown > 0 ? SlotFrameAtlas.Frame.COOLDOWN
					: SlotFrameAtlas.Frame.NORMAL;
			int[] iconPos = posAtSector(i, n, WheelPlacementRules.ICON_RADIUS);
			float iconWidth = 16;
			float iconHeight = 16;
			float iconX = iconPos[0] - iconWidth / 2;
			float iconY = iconPos[1] - iconHeight / 2;
			pushScaleAt(pose, iconPos[0], iconPos[1]);
			SlotFrames.renderFrameAround(pose, iconX, iconY, frame, BlitFloat.NO_TINT);
			if (abilitySprite != null) {
				int iconColor = PowerHudControlsElement.abilityColor(BlitFloat.NO_TINT, ability);
				ability.ability.renderAbilityIcon(abilityCtx, guiGraphics, abilitySprite,
						iconPos[0] - iconWidth / 2, iconPos[1] - iconHeight / 2, iconColor);
				// an icon drawn from an item ends with blending off, as on the HUD
				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
				SlotFrames.renderCooldownVeil(guiGraphics, iconX, iconY, cooldown);
			}
			if (locked) {
				SlotFrames.renderPadlock(pose, iconX, iconY, frame, SlotFrameAtlas.Sprite.PADLOCK);
			}
			popScale(pose);
			tooltipObstacles.add(toRect(WheelPlacementRules.scaledAnchorBox(iconPos[0], iconPos[1],
					-frame.size / 2, -frame.size / 2, frame.size, frame.size, wheelScale)));
			if (i == current && !highlight) {
				int[] pip = posAtSector(i, n, WheelRingArt.OUTER_RADIUS);
				SlotFrameAtlas.Sprite sprite = SlotFrameAtlas.Sprite.PIP;
				pushScaleAt(pose, pip[0], pip[1]);
				SlotFrames.renderSprite(pose, pip[0] - sprite.width / 2, pip[1] - sprite.height / 2, sprite);
				popScale(pose);
			}

			String digit = InputHandler.getInstance().hotbarNumberKeyLabel(HotbarSelectionRules.numberKeyOfSlot(slot.index, selectable));
			if (digit != null) {
				int[] digitPos = posAtSector(i, n, WheelPlacementRules.DIGIT_RADIUS_R775);
				int digitWidth = minecraft.font.width(digit);
				tooltipObstacles.add(toRect(WheelPlacementRules.scaledAnchorBox(digitPos[0], digitPos[1],
						-digitWidth / 2, -minecraft.font.lineHeight / 2, digitWidth + 1, minecraft.font.lineHeight + 1, wheelScale)));
				pushScaleAt(pose, digitPos[0], digitPos[1]);
				guiGraphics.drawCenteredString(minecraft.font, digit, digitPos[0], digitPos[1] - minecraft.font.lineHeight / 2,
						digitColor(highlight, usable));
				popScale(pose);
				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
			}
		}
	}

	/** The R775 look, unless the player chose the classic one or the Stand's skin draws a wheel of its own. */
	protected boolean steelLook() {
		return !UiLook.classic() && DEFAULT_TEXTURE.equals(texture);
	}

	/**
	 * The hovered body's glow: the tint an add-on gives the hovered ability (AbilitySelectionVisualPolicies), else the
	 * Stand's colour.
	 */
	private static int glowTint(@Nullable AbilityConditionCheck hovered, int textColor) {
		int own = 0xFF000000 | textColor & 0xFFFFFF;
		if (hovered == null) {
			return own;
		}
		Power<?> power = Minecraft.getInstance().player != null ? hovered.ability.getUserPower(Minecraft.getInstance().player) : null;
		return AbilitySelectionVisualPolicies.selectionTintOverride(hovered.ability, power,
				PowerHudControlsElement.drawnCondition(hovered), AbilitySelectionSurface.SELECTION_WHEEL_HOVERED, BlitFloat.NO_TINT)
				.orElse(own);
	}

	/** Whether the slot is drawn usable: queued presses are, as their icon's tint says. */
	private static boolean drawnUsable(AbilityConditionCheck ability) {
		ConditionCheck drawn = PowerHudControlsElement.drawnCondition(ability);
		return drawn.isPositive() || drawn == ConditionCheck.NEGATIVE_QUEUED;
	}

	/** The key labels of the bar's own slots: dim while the number keys are an add-on's ring's. */
	private int digitColor(boolean hovered, boolean usable) {
		return hovered ? DIGIT_HOVERED_COLOR : usable && !isOnRing() ? DIGIT_COLOR : DIGIT_UNUSABLE_COLOR;
	}

	private static int dimmed(int color) {
		return color & 0xFF000000 | (color & 0xFEFEFE) >> 1;
	}

	/** The hovered frame's corner sparks: two frames of 6 ticks. */
	private static boolean sparkLit() {
		return Util.getMillis() / SPARK_MILLIS % 2 == 1;
	}

	/**
	 * Names the hovered slot in the ring's hollow, white with its shadow and no box (WheelHollowReadout), the bar's power
	 * icon over it for a slot of the ring; false where the name does not fit there or would lie on the crosshair.
	 */
	private boolean renderHollowReadout(GuiGraphics guiGraphics, boolean ringSlot) {
		if (secondRing != null && !WheelRingRules.BAND.outside()) {
			return false;
		}
		List<FormattedCharSequence> lines = new ArrayList<>();
		for (Component name : abilityNames) {
			lines.addAll(CjkText.split(font, Component.literal(name.getString()), WheelHollowReadout.WRAP_WIDTH));
		}
		int[] widths = new int[lines.size()];
		for (int i = 0; i < widths.length; i++) {
			widths[i] = font.width(lines.get(i));
		}
		GuiIcon icon = ringSlot ? barPowerIcon() : null;
		WheelHollowReadout.Layout layout = WheelHollowReadout.layout(widths, font.lineHeight, icon != null,
				(this.width / 2 - centreX) / (double) wheelScale, (this.height / 2 - centreY) / (double) wheelScale, wheelScale);
		List<FormattedCharSequence> details = new ArrayList<>();
		for (Component line : entryLines) {
			details.addAll(CjkText.split(font, line, WheelHollowReadout.WRAP_WIDTH));
		}
		int[] detailTops = WheelHollowReadout.below(details.stream().mapToInt(font::width).toArray(), font.lineHeight,
				(this.width / 2 - centreX) / (double) wheelScale, (this.height / 2 - centreY) / (double) wheelScale, wheelScale);
		if (layout == null || detailTops == null) {
			return false;
		}
		PoseStack pose = guiGraphics.pose();
		pushScaleAt(pose, centreX, centreY);
		if (icon != null && layout.iconTop() != WheelHollowReadout.NO_ICON) {
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			icon.render(pose, centreX - WheelHollowReadout.ICON_SIZE / 2, centreY + layout.iconTop());
		}
		for (int i = 0; i < widths.length; i++) {
			guiGraphics.drawString(font, lines.get(i), centreX - widths[i] / 2, centreY + layout.lineTops()[i], 0xFFFFFFFF, true);
		}
		for (int i = 0; i < detailTops.length; i++) {
			guiGraphics.drawString(font, details.get(i), centreX - font.width(details.get(i)) / 2, centreY + detailTops[i], DETAIL_COLOR, true);
		}
		popScale(pose);
		return true;
	}

	/** The icon of the power whose bar the wheel picks from, as the HUD shows it. */
	@Nullable
	private GuiIcon barPowerIcon() {
		ClientControlScheme scheme = InputHandler.getInstance().getActiveControlScheme();
		PowerClass<?> powerClass = scheme != null ? scheme.powerClassCosmetic : null;
		if (powerClass == PowerClass.STAND) {
			return PowerHud.getStandIcon(ClientPowerCache.getPower(PowerClass.STAND));
		}
		Power<?> power = powerClass != null ? ClientPowerCache.getPower(powerClass) : null;
		return power != null && power.hasPower() ? PowerHud.getPowerIcon(power.getPowerType()) : null;
	}

	protected int hoveredSlotIndex;
	protected HotbarSlot hoveredSlot;
	/** The slot of the add-on's row under the pointer (H1-D19), -1 for none: then the ring's own. */
	protected int hoveredExtraSlot = -1;
	protected List<Component> abilityNames = new ArrayList<>(2);
	/** Under the name of an entry of an add-on's ring: why it is locked, then its own lines. */
	private final List<Component> entryLines = new ArrayList<>();

	/** The place of an add-on's ring that shows the pointer: none for one that cannot be picked. */
	private int pickableRingPlace() {
		int place = ringSelection.place();
		return place >= 0 && secondRing.ring().places().get(place).canPick() ? place : -1;
	}

	/**
	 * An add-on's ring (SelectionWheelRings) in its band, in both looks a translucent sector per place in the official ring's
	 * picture, the one pointed at brighter and grown a little: the icon in the band, dim while it is locked, a bar over its foot
	 * for what is left of its time, its number beside it, lit while the number keys are the ring's.
	 */
	private void renderSecondRing(GuiGraphics guiGraphics, SelectionWheelRing shown, int textColor, List<ScreenRectangle> obstacles) {
		PoseStack pose = guiGraphics.pose();
		WheelRingRules.Band band = WheelRingRules.BAND;
		int places = shown.places().size();
		int pointedAt = pickableRingPlace();
		int digitColor = isOnRing() ? textColor : dimmed(textColor);
		float size = WheelPlacementRules.scaledSize(band.pictureSize(), wheelScale);
		float x = (this.width - size) / 2f + centreX - this.width / 2;
		float y = (this.height - size) / 2f + centreY - this.height / 2;
		for (int i = 0; i < places; i++) {
			SelectionWheelRing.Entry entry = shown.places().get(i);
			boolean highlight = i == pointedAt;
			WheelRingRules.Sector sector = WheelRingRules.sector(i, places, secondRingRowSlots, band);
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			if (highlight) {
				pose.pushPose();
				pose.translate(centreX, centreY, 0);
				pose.scale(EXTRA_ROW_HIGHLIGHT_SCALE, EXTRA_ROW_HIGHLIGHT_SCALE, 1);
				pose.translate(-centreX, -centreY, WheelExtraRowRules.highlightDepth());
			}
			BlitFloat.blitRadial(pose, minecraft, band.outside() ? EXTRA_ROW_TEXTURE : texture, x, y, size, size, 0,
					(float) sector.start(), (float) (sector.width() / (2 * Math.PI)), ARGB.white(highlight ? 0.5f : 0.25f));
			if (highlight) {
				pose.popPose();
			}

			pose.pushPose();
			pose.translate(0, 0, WheelExtraRowRules.iconDepth());
			if (!entry.isEmpty()) {
				int[] iconPos = ringPos(i, band.icons());
				int iconX = iconPos[0] - 8;
				int iconY = iconPos[1] - 8;
				pushScaleAt(pose, iconPos[0], iconPos[1]);
				BlitFloat.blit(pose, minecraft, entry.icon(), iconX, iconY, 16, 16, 0,
						entry.isLocked() ? ARGB32.multiply(BlitFloat.NO_TINT, PowerHudControlsElement.unusableIconTint()) : BlitFloat.NO_TINT);
				if (entry.timeLeft() != SelectionWheelRing.Entry.NO_TIME_LIMIT) {
					renderTimeLeft(guiGraphics, iconX, iconY, entry.timeLeft());
				}
				popScale(pose);
				obstacles.add(toRect(WheelPlacementRules.scaledAnchorBox(iconPos[0], iconPos[1], -8, -8, 16, 16, wheelScale)));
			}
			String digit = InputHandler.getInstance().hotbarNumberKeyLabel(entry.number() - 1);
			if (digit != null) {
				int[] digitPos = ringPos(i, band.labels());
				int digitWidth = minecraft.font.width(digit);
				obstacles.add(toRect(WheelPlacementRules.scaledAnchorBox(digitPos[0], digitPos[1], -digitWidth / 2,
						-minecraft.font.lineHeight / 2, digitWidth + 1, minecraft.font.lineHeight + 1, wheelScale)));
				pushScaleAt(pose, digitPos[0], digitPos[1]);
				guiGraphics.drawCenteredString(minecraft.font, digit, digitPos[0], digitPos[1] - minecraft.font.lineHeight / 2, digitColor);
				popScale(pose);
			}
			pose.popPose();
		}
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
	}

	/** Vanilla's durability bar (GuiGraphics#renderItemDecorations) over an icon's foot. */
	private static void renderTimeLeft(GuiGraphics guiGraphics, int iconX, int iconY, float share) {
		int x = iconX + 2;
		int y = iconY + 13;
		guiGraphics.fill(x, y, x + TIME_BAR_WIDTH, y + 2, 0xFF000000);
		guiGraphics.fill(x, y, x + Mth.ceil(share * TIME_BAR_WIDTH), y + 1, 0xFF000000 | Mth.hsvToRgb(share / 3.0F, 1.0F, 1.0F));
	}

	/**
	 * The add-on's row (SkillBarExtraRows) as an arc under the ring, a sector per slot like the ring's: the icon in the band,
	 * dim while it cannot be used and filled from below by its cooldown, the number key that picks it under it, and the row's
	 * title below.
	 */
	private void renderExtraRow(GuiGraphics guiGraphics, SkillBarExtraRow row, int textColor, List<ScreenRectangle> obstacles) {
		if (steelLook()) {
			renderSteelExtraRow(guiGraphics, row, textColor, obstacles);
			return;
		}
		PoseStack pose = guiGraphics.pose();
		int slots = row.slots().size();
		float size = WheelPlacementRules.scaledSize(256, wheelScale);
		float x = (this.width - size) / 2f + this.centreX - this.width / 2;
		float y = (this.height - size) / 2f + this.centreY - this.height / 2;
		int centreX = this.centreX;
		int centreY = this.centreY;
		float fill = (float) (WheelExtraRowRules.SLOT_SPAN / (2 * Math.PI));
		int powerSelectable = ExtraRowControls.powerSelectable(abilities);
		boolean digits = false;
		for (int i = 0; i < slots; i++) {
			SkillBarExtraRow.Slot slot = row.slots().get(i);
			boolean highlight = i == hoveredExtraSlot;
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			if (highlight) {
				pose.pushPose();
				pose.translate(centreX, centreY, 0);
				pose.scale(EXTRA_ROW_HIGHLIGHT_SCALE, EXTRA_ROW_HIGHLIGHT_SCALE, 1);
				pose.translate(-centreX, -centreY, WheelExtraRowRules.highlightDepth());
			}
			BlitFloat.blitRadial(pose, minecraft, EXTRA_ROW_TEXTURE, x, y, size, size, 0,
					(float) WheelExtraRowRules.slotStartAngle(i, slots), fill, ARGB.white(highlight ? 0.5f : 0.25f));
			if (highlight) {
				pose.popPose();
			}

			int[] iconPos = WheelPlacementRules.extraSlotPos(centreX, centreY, wheelScale, i, slots, WheelExtraRowRules.ICON_RADIUS);
			int iconX = iconPos[0] - 8;
			int iconY = iconPos[1] - 8;
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			pose.pushPose();
			pose.translate(0, 0, WheelExtraRowRules.iconDepth());
			if (wheelScale != 1.0F) {
				pose.translate(iconPos[0], iconPos[1], 0);
				pose.scale(wheelScale, wheelScale, 1.0F);
				pose.translate(-iconPos[0], -iconPos[1], 0);
			}
			BlitFloat.blit(pose, minecraft, slot.icon(), iconX, iconY, 16, 16, 0,
					slot.usable() ? BlitFloat.NO_TINT : ARGB32.multiply(BlitFloat.NO_TINT, PowerHudControlsElement.unusableIconTint()));
			PowerHudControlsElement.renderClassicCooldownFill(guiGraphics, iconX - 3, iconY - 3, slot.cooldown());
			pose.popPose();
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			obstacles.add(toRect(WheelPlacementRules.scaledAnchorBox(iconPos[0], iconPos[1], -8, -8, 16, 16, wheelScale)));

			String digit = InputHandler.getInstance().hotbarNumberKeyLabel(ExtraRowRules.numberKeyOfSlot(i, powerSelectable));
			if (digit != null) {
				digits = true;
				int[] digitPos = WheelPlacementRules.extraSlotPos(centreX, centreY, wheelScale, i, slots, WheelExtraRowRules.OUTER_RADIUS + 12);
				int digitWidth = minecraft.font.width(digit);
				obstacles.add(toRect(WheelPlacementRules.scaledAnchorBox(
						digitPos[0], digitPos[1], -digitWidth / 2, -minecraft.font.lineHeight / 2,
						digitWidth + 1, minecraft.font.lineHeight + 1, wheelScale)));
				pushScaleAt(pose, digitPos[0], digitPos[1]);
				guiGraphics.drawCenteredString(minecraft.font, digit, digitPos[0], digitPos[1] - minecraft.font.lineHeight / 2, textColor);
				popScale(pose);
				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
			}
		}
		int cueColour = ARGB32.color(0x80, ARGB32.red(textColor), ARGB32.green(textColor), ARGB32.blue(textColor));
		pose.pushPose();
		pose.translate(0, 0, WheelExtraRowRules.iconDepth());
		for (int[] dot : WheelReachCue.dots(centreX, centreY, wheelScale, slots)) {
			guiGraphics.fill(dot[0], dot[1], dot[0] + 1, dot[1] + 1, cueColour);
		}
		pose.popPose();
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		FormattedCharSequence title = PowerHudControlsElement.fitted(minecraft.font, row.title(),
				PowerHudControlsElement.EXTRA_ROW_TITLE_WIDTH);
		int titleY = WheelPlacementRules.extraTitleY(centreY, wheelScale, digits, minecraft.font.lineHeight, EXTRA_ROW_HIGHLIGHT_SCALE);
		int titleWidth = minecraft.font.width(title);
		obstacles.add(toRect(WheelPlacementRules.scaledAnchorBox(
				centreX, titleY, -titleWidth / 2, 0, titleWidth + 1, minecraft.font.lineHeight + 1, wheelScale)));
		pushScaleAt(pose, centreX, titleY);
		guiGraphics.drawCenteredString(minecraft.font, title, centreX, titleY, textColor);
		popScale(pose);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
	}

	/**
	 * The add-on's row in the R775 look: its arc is painted with the ring (WheelRingTexture), its icons sit in the slot
	 * frames as the ring's, the reach line is a row of lit dots ringed in ink, and nothing is lifted.
	 */
	private void renderSteelExtraRow(GuiGraphics guiGraphics, SkillBarExtraRow row, int textColor, List<ScreenRectangle> obstacles) {
		PoseStack pose = guiGraphics.pose();
		int slots = row.slots().size();
		int powerSelectable = ExtraRowControls.powerSelectable(abilities);
		boolean lit = sparkLit();
		boolean digits = false;
		for (int i = 0; i < slots; i++) {
			SkillBarExtraRow.Slot slot = row.slots().get(i);
			boolean highlight = i == hoveredExtraSlot;
			SlotFrameAtlas.Frame frame = highlight ? (lit ? SlotFrameAtlas.Frame.HOVERED_LIT : SlotFrameAtlas.Frame.HOVERED)
					: !slot.usable() ? SlotFrameAtlas.Frame.UNUSABLE
					: slot.cooldown() > 0 ? SlotFrameAtlas.Frame.COOLDOWN
					: SlotFrameAtlas.Frame.NORMAL;
			int[] iconPos = WheelPlacementRules.extraSlotPos(centreX, centreY, wheelScale, i, slots, WheelExtraRowRules.ICON_RADIUS);
			int iconX = iconPos[0] - 8;
			int iconY = iconPos[1] - 8;
			pushScaleAt(pose, iconPos[0], iconPos[1]);
			SlotFrames.renderFrameAround(pose, iconX, iconY, frame, BlitFloat.NO_TINT);
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			BlitFloat.blit(pose, minecraft, slot.icon(), iconX, iconY, 16, 16, 0,
					slot.usable() ? BlitFloat.NO_TINT : ARGB32.multiply(BlitFloat.NO_TINT, PowerHudControlsElement.UNUSABLE_ICON_TINT));
			SlotFrames.renderCooldownVeil(guiGraphics, iconX, iconY, slot.cooldown());
			popScale(pose);
			obstacles.add(toRect(WheelPlacementRules.scaledAnchorBox(iconPos[0], iconPos[1],
					-frame.size / 2, -frame.size / 2, frame.size, frame.size, wheelScale)));

			String digit = InputHandler.getInstance().hotbarNumberKeyLabel(ExtraRowRules.numberKeyOfSlot(i, powerSelectable));
			if (digit != null) {
				digits = true;
				int[] digitPos = WheelPlacementRules.extraSlotPos(centreX, centreY, wheelScale, i, slots, WheelExtraRowRules.OUTER_RADIUS + 12);
				int digitWidth = minecraft.font.width(digit);
				obstacles.add(toRect(WheelPlacementRules.scaledAnchorBox(
						digitPos[0], digitPos[1], -digitWidth / 2, -minecraft.font.lineHeight / 2,
						digitWidth + 1, minecraft.font.lineHeight + 1, wheelScale)));
				pushScaleAt(pose, digitPos[0], digitPos[1]);
				guiGraphics.drawCenteredString(minecraft.font, digit, digitPos[0], digitPos[1] - minecraft.font.lineHeight / 2,
						digitColor(highlight, slot.usable()));
				popScale(pose);
				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
			}
		}
		SlotFrameAtlas.Sprite dot = SlotFrameAtlas.Sprite.REACH_DOT;
		for (int[] at : WheelReachCue.plusCentres(centreX, centreY, wheelScale, slots)) {
			SlotFrames.renderSprite(pose, at[0] - dot.width / 2, at[1] - dot.height / 2, dot);
		}
		FormattedCharSequence title = PowerHudControlsElement.fitted(minecraft.font, row.title(),
				PowerHudControlsElement.EXTRA_ROW_TITLE_WIDTH);
		int titleY = WheelPlacementRules.extraTitleY(centreY, wheelScale, digits, minecraft.font.lineHeight, 1.0);
		int titleWidth = minecraft.font.width(title);
		obstacles.add(toRect(WheelPlacementRules.scaledAnchorBox(
				centreX, titleY, -titleWidth / 2, 0, titleWidth + 1, minecraft.font.lineHeight + 1, wheelScale)));
		pushScaleAt(pose, centreX, titleY);
		guiGraphics.drawCenteredString(minecraft.font, title, centreX, titleY, textColor);
		popScale(pose);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
	}

	private void pushScaleAt(PoseStack pose, int anchorX, int anchorY) {
		if (wheelScale != 1.0F) {
			pose.pushPose();
			pose.translate(anchorX, anchorY, 0);
			pose.scale(wheelScale, wheelScale, 1.0F);
			pose.translate(-anchorX, -anchorY, 0);
		}
	}

	private void popScale(PoseStack pose) {
		if (wheelScale != 1.0F) {
			pose.popPose();
		}
	}

	private static ScreenRectangle toRect(WheelPlacementRules.Box box) {
		return new ScreenRectangle(box.x(), box.y(), box.width(), box.height());
	}

	/** The slot of the add-on's row at the pointer, or -1 for the ring's (WheelExtraRowRules). */
	protected int extraSlotAt(int mouseX, int mouseY, SkillBarExtraRows.Active row) {
		double scale = wheelScale;
		return scale == 1.0
				? WheelExtraRowRules.slotAt(mouseX - centreX, mouseY - centreY, row.row().slots().size())
				: WheelExtraRowRules.slotAt((mouseX - centreX) / scale, (mouseY - centreY) / scale, row.row().slots().size());
	}

	public int getSlotIndexAt(int mouseX, int mouseY) {
		if (abilities == null) return -1;
		int xCenter = centreX;
		int yCenter = centreY;
		if (xCenter == mouseX && yCenter == mouseY) {
			return -1;
//			return abilities.slots.size() > abilities.slotIndex ? abilities.slotIndex : -1;
		}
		int xOffs = mouseX - xCenter;
		int yOffs = mouseY - yCenter;
		if (secondRing != null && WheelRingRules.overHub(xOffs / wheelScale, yOffs / wheelScale, WheelRingRules.BAND)) {
			return -1;
		}
		double angle = Mth.atan2(xOffs, -yOffs); // [0; 2*PI)
		if (COUNTER_CLOCKWISE) {
			angle = 2 * Math.PI - angle;
		}
		if (angle < 0) angle += 2 * Math.PI;
		if (angle >= 2 * Math.PI) angle -= 2 * Math.PI;
		List<HotbarSlot> sectors = shownSlots();
		int sector = Mth.floor(sectors.size() * angle / (2 * Math.PI));
		return sector >= 0 && sector < sectors.size() ? sectors.get(sector).index : -1;
	}

	protected boolean pickAbilityAt(int mouseX, int mouseY) {
		if (abilities == null) {
			return false;
		}
		if (refreshPlacement() || relayoutIgnorePending) {
			relayoutIgnorePending = false;
			mouseIgnorePos = new int[] { mouseX, mouseY };
		}
		boolean ignoreMouse = checkIsIgnoringMouse(mouseX, mouseY);
		SkillBarExtraRows.Active extraRow = ExtraRowControls.rowBeside(InputHandler.getInstance(), abilities);
		int extraSlots = extraRow != null ? extraRow.row().slots().size() : 0;
		WheelPlacementRules.Target target = WheelPlacementRules.resolveTarget(
				ignoreMouse,
				abilities.slotIndex,
				abilities.selectableSlots(),
				extraSlots,
				extraRow != null && ExtraRowControls.isFocused(abilities),
				ExtraRowControls.selectedSlot(),
				ignoreMouse || extraRow == null ? -1 : extraSlotAt(mouseX, mouseY, extraRow),
				ignoreMouse ? -1 : getSlotIndexAt(mouseX, mouseY));
		if (target.extraSlot() >= 0) {
			ExtraRowControls.pickFromWheel(target.extraSlot());
			hoveredExtraSlot = target.extraSlot();
			hoveredSlotIndex = -1;
			return true;
		}
		if (target.slotIndex() >= 0) {
			abilities.pickSlot(target.slotIndex());
			hoveredSlotIndex = target.slotIndex();
			hoveredExtraSlot = -1;
			return true;
		}
		return false;
	}

	public void commitHoveredSelection() {
		if (hoveredExtraSlot >= 0) {
			ExtraRowControls.pickFromWheel(hoveredExtraSlot);
		}
		else if (abilities != null && hoveredSlotIndex >= 0 && hoveredSlotIndex < abilities.slots.size()) {
			abilities.pickSlot(hoveredSlotIndex);
		}
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (super.mouseClicked(mouseX, mouseY, button)) return true;
		
		if (clickRing((int) mouseX, (int) mouseY)) {
			return true;
		}
		if (pickAbilityAt((int) mouseX, (int) mouseY)) {
			onClose();
			return true;
		}
		
		return false;
	}
	
	/** A click on an add-on's ring takes the entry there; on an empty or locked place the wheel stays open. */
	private boolean clickRing(int mouseX, int mouseY) {
		if (secondRing == null) {
			return false;
		}
		if (refreshPlacement() || relayoutIgnorePending) {
			relayoutIgnorePending = false;
			mouseIgnorePos = new int[] { mouseX, mouseY };
		}
		ringSelection.update(secondRing != null ? secondRing.ring() : null, checkIsIgnoringMouse(mouseX, mouseY), ringPlaceAt(mouseX, mouseY));
		return letGoOnRing();
	}

	/** Closes the wheel for a pick made elsewhere (an add-on's row of the bar): the slot under the mouse is not taken. */
	public void closeKeepingSelection() {
		hoveredSlotIndex = -1;
		hoveredExtraSlot = -1;
		onClose();
	}

	@Override
	public void onClose() {
		commitHoveredSelection();
		InputHandler.getInstance().setSelectingAbility(abilities, null, false);
		super.onClose();
	}




	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {}

}
