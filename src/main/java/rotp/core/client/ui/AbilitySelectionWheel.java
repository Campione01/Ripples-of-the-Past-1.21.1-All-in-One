package rotp.core.client.ui;

import rotp.core.client.ui.utils.CjkText;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalInt;

import javax.annotation.Nullable;
import org.joml.Vector2i;
import org.joml.Vector2ic;

import rotp.core.api.client.hud.HotbarLine;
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
import rotp.core.client.ui.hud_power.PowerHudControlsElement;
import rotp.core.client.ui.hud_power.SkillBarFrames;
import rotp.core.client.ui.hud_power.SkillSprite;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.CoolingIcon;
import rotp.core.client.ui.utils.DarkShadowText;
import rotp.core.client.ui.utils.GuiSprites;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.client.util.ClientCursorUtil;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.Moveset;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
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
	/** The classic look: what is left of an entry's time, as vanilla draws an item's durability, over the icon's foot. */
	private static final int TIME_BAR_WIDTH = 13;
	/** The classic look: the icon of an add-on's closed entry, at 55 % of its brightness under its padlock. */
	private static final int CLASSIC_CLOSED_ICON_TINT = 0xFF8C8C8C;
	/** The classic look: how strongly a sector of an add-on's ring is drawn: at rest, pointed at, pointed at but closed. */
	private static final float CLASSIC_SECTOR_ALPHA = 0.25F;
	private static final float CLASSIC_POINTED_ALPHA = 0.5F;
	private static final float CLASSIC_CLOSED_POINTED_ALPHA = 0.375F;
	/** A digit's own height, under the font's line height. */
	private static final int DIGIT_ROWS = 7;
	static final int TOOLTIP_MARGIN = 4;
	private static final ClientTooltipPositioner TOOLTIP_POSITIONER = (screenWidth, screenHeight, mouseX, mouseY, tooltipWidth, tooltipHeight) -> {
		Vector2ic pos = DefaultTooltipPositioner.INSTANCE.positionTooltip(screenWidth, screenHeight, mouseX, mouseY, tooltipWidth, tooltipHeight);
		return new Vector2i(
				Mth.clamp(pos.x(), TOOLTIP_MARGIN, Math.max(TOOLTIP_MARGIN, screenWidth - tooltipWidth - TOOLTIP_MARGIN)),
				Mth.clamp(pos.y(), TOOLTIP_MARGIN, Math.max(TOOLTIP_MARGIN, screenHeight - tooltipHeight - TOOLTIP_MARGIN)));
	};

	/** Where a wheel's paper tooltip goes: beside the pointer, clear of the icons and numbers in {@code occupied} where that can be. */
	static Vector2ic positionTooltip(int screenWidth, int screenHeight,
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
		if (firstOpen) {
			openedMillis = Util.getMillis();
		}
		placeCentre(firstOpen);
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
	private List<WheelPlacementRules.Box> cachedRing = List.of();
	private List<WheelPlacementRules.Box> cachedExtraRow = List.of();
	private int placedRingDisc;
	private int placedLineTop;
	private int placedRingFoot;
	/** Whether the numbers round the outer band have room; else the wheel is drawn larger without them. */
	private boolean outerNumbers = true;
	/** How far from the centre the R775 look has the abilities' numbers, at scale 1. */
	private double innerNumbers = WheelRingStyle.INNER_NUMBERS;
	/** An add-on's ring as last asked for, null for none, and what the pointer is on there. */
	@Nullable private SelectionWheelRings.Active secondRing;
	/** The slots of the bar's extra row that take a part of that ring's band. */
	private int secondRingRowSlots;
	private final WheelRingSelection ringSelection = new WheelRingSelection();

	private void placeCentre(boolean firstOpen) {
		boolean changed = refreshPlacement();
		if (WheelPlacementRules.shouldMoveCursorToCentre(firstOpen, currentPlacement, this.width, this.height)) {
			// the pointer is at the screen's middle when the screen opens: take it to the wheel's centre, ignored until it moves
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
		if (abilities == null) {
			centreX = this.width / 2;
			centreY = this.height / 2;
			wheelScale = 1.0F;
			currentPlacement = new WheelPlacementRules.Placement(
					centreX, centreY, 1.0F, new WheelPlacementRules.Box(centreX, centreY, 0, 0));
			placedWidth = this.width;
			placedHeight = this.height;
			cachedRing = List.of();
			cachedExtraRow = List.of();
			return centreX != prevX || centreY != prevY || wheelScale != prevScale;
		}
		boolean steel = steelLook();
		List<WheelPlacementRules.Box> ring = ringBoxes();
		List<WheelPlacementRules.Box> extra = extraRowBoxes();
		int ringDisc = secondRing != null ? band().discRadius() : steel ? (int) WheelRingStyle.REACH : WheelPlacementRules.DISC_RADIUS;
		int lineTop = steel || secondRing != null ? HotbarLine.overHotbarY(this.height) : this.height;
		int ringFoot = !steel && secondRing != null ? classicRingFoot() : 0;
		if (currentPlacement != null
				&& this.width == placedWidth
				&& this.height == placedHeight
				&& ring.equals(cachedRing)
				&& extra.equals(cachedExtraRow)
				&& ringDisc == placedRingDisc
				&& lineTop == placedLineTop
				&& ringFoot == placedRingFoot) {
			return false;
		}
		placedRingDisc = ringDisc;
		placedLineTop = lineTop;
		placedRingFoot = ringFoot;
		placedWidth = this.width;
		placedHeight = this.height;
		cachedRing = List.copyOf(ring);
		cachedExtraRow = List.copyOf(extra);
		WheelPlacementRules.Placement placement;
		if (steel) {
			WheelPlacementRules.R775Placement placed = WheelPlacementRules.placeR775(this.width, this.height,
					lineTop, numberWidths(), extraNumberWidths(), secondRing != null, minecraft.font.lineHeight);
			placement = placed.placement();
			innerNumbers = placed.innerNumbers();
			outerNumbers = placed.outerNumbers();
		}
		else if (secondRing != null) {
			placement = WheelPlacementRules.placeClassicWithRing(this.width, this.height, lineTop, ringFoot, ring, extra);
		}
		else {
			placement = WheelPlacementRules.place(this.width, this.height, ring, extra);
		}
		currentPlacement = placement;
		centreX = placement.centreX();
		centreY = placement.centreY();
		wheelScale = placement.scale();
		return centreX != prevX || centreY != prevY || wheelScale != prevScale;
	}

	/** The slots of the bar's extra row that stand in the abilities' ring, behind them; none while the row has an arc of its own. */
	private List<SkillBarExtraRow.Slot> joinedSlots() {
		InputHandler input = InputHandler.getInstance();
		SkillBarExtraRows.Active row = ExtraRowControls.joins(input, abilities) ? ExtraRowControls.rowBeside(input, abilities) : null;
		return row != null ? row.row().slots() : List.of();
	}

	/** The bar's extra row where it has an arc of its own; null for none. */
	@Nullable
	private SkillBarExtraRows.Active arcRow() {
		InputHandler input = InputHandler.getInstance();
		return ExtraRowControls.joins(input, abilities) ? null : ExtraRowControls.rowBeside(input, abilities);
	}

	/** How many sectors the abilities' ring has. */
	private int ringSectors() {
		return shownSlots().size() + joinedSlots().size();
	}

	/** For each of the abilities' ring's sectors the width of its number, -1 for none. */
	private int[] numberWidths() {
		List<HotbarSlot> sectors = shownSlots();
		boolean[] selectable = abilities.selectableSlots();
		int joined = joinedSlots().size();
		int powerSelectable = joined > 0 ? ExtraRowControls.powerSelectable(abilities) : 0;
		int[] widths = new int[sectors.size() + joined];
		for (int i = 0; i < widths.length; i++) {
			String digit = InputHandler.getInstance().hotbarNumberKeyLabel(i < sectors.size()
					? HotbarSelectionRules.numberKeyOfSlot(sectors.get(i).index, selectable)
					: ExtraRowRules.numberKeyOfSlot(i - sectors.size(), powerSelectable));
			widths[i] = digit != null ? minecraft.font.width(digit) : -1;
		}
		return widths;
	}

	private List<WheelPlacementRules.Box> ringBoxes() {
		int[] widths = numberWidths();
		return WheelPlacementRules.ring(widths.length, widths, minecraft.font.lineHeight, COUNTER_CLOCKWISE);
	}

	/** The lower edge of the lowest icon or number of an add-on's ring in the classic look, from the centre at scale 1. */
	private int classicRingFoot() {
		List<SelectionWheelRing.Entry> places = secondRing.ring().places();
		int lineHeight = minecraft.font.lineHeight;
		int foot = 0;
		for (int i = 0; i < places.size(); i++) {
			SelectionWheelRing.Entry entry = places.get(i);
			if (entry.isEmpty()) {
				continue;
			}
			WheelRingRules.Band band = WheelRingRules.CLASSIC;
			double icon = WheelRingRules.placePoint(i, places.size(), secondRingRowSlots, band, band.icons())[1];
			foot = Math.max(foot, (int) Math.floor(icon) + WheelPlacementRules.ICON_SIZE / 2);
			if (InputHandler.getInstance().hotbarNumberKeyLabel(entry.number() - 1) != null) {
				double number = WheelRingRules.placePoint(i, places.size(), secondRingRowSlots, band, band.labels())[1];
				foot = Math.max(foot, (int) Math.floor(number) - lineHeight / 2 + DIGIT_ROWS);
			}
		}
		return foot;
	}

	/** The measures of an add-on's ring, and of the extra row's arc in the R775 look. */
	private WheelRingRules.Band band() {
		return steelLook() ? WheelRingRules.R775 : WheelRingRules.CLASSIC;
	}

	/** For each slot of the extra row's arc the width of its number, -1 for none; empty without an arc. */
	private int[] extraNumberWidths() {
		SkillBarExtraRows.Active extraRow = arcRow();
		int[] widths = new int[extraRow != null ? extraRow.row().slots().size() : 0];
		int powerSelectable = extraRow != null ? ExtraRowControls.powerSelectable(abilities) : 0;
		for (int i = 0; i < widths.length; i++) {
			String digit = InputHandler.getInstance().hotbarNumberKeyLabel(ExtraRowRules.numberKeyOfSlot(i, powerSelectable));
			widths[i] = digit != null ? minecraft.font.width(digit) : -1;
		}
		return widths;
	}

	private List<WheelPlacementRules.Box> extraRowBoxes() {
		SkillBarExtraRows.Active extraRow = arcRow();
		if (extraRow != null) {
			int[] extraWidths = extraNumberWidths();
			int slots = extraWidths.length;
			int titleWidth = minecraft.font.width(PowerHudControlsElement.fitted(minecraft.font, extraRow.row().title(),
					PowerHudControlsElement.EXTRA_ROW_TITLE_WIDTH));
			return WheelPlacementRules.extraRow(slots, extraWidths, titleWidth, minecraft.font.lineHeight, EXTRA_ROW_HIGHLIGHT_SCALE);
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
			int[] pos = posAtSector(sectors.indexOf(abilities.slots.get(newSelectedSlot.getAsInt())), ringSectors(), 50);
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
		int[] pos = joinedSlots().isEmpty()
				? WheelPlacementRules.extraSlotPos(centreX, centreY, wheelScale, extraSlot, row.row().slots().size(), band().icons())
				: posAtSector(shownSlots().size() + extraSlot, ringSectors(), 50);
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

	/** The entry of an add-on's ring that the pointer is on, a locked one included; null for none and on an empty place. */
	@Nullable
	public ResourceLocation ringEntryPointedAt() {
		return ringSelection.id();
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
		int[] pos = ringPos(place, band().icons());
		ClientCursorUtil.moveCursor(minecraft, pos[0] / (double) window.getGuiScaledWidth() * window.getScreenWidth(),
				pos[1] / (double) window.getGuiScaledHeight() * window.getScreenHeight());
		ringSelection.pointAt(secondRing.ring(), place);
		mouseIgnorePos = new int[] { ClientUtil.getScreenMouseX(), ClientUtil.getScreenMouseY() };
	}

	private int[] ringPos(int place, double distance) {
		double[] at = WheelRingRules.placePoint(place, secondRing.ring().places().size(), secondRingRowSlots, band(),
				distance * wheelScale);
		return new int[] { centreX + (int) Math.floor(at[0]), centreY + (int) Math.floor(at[1]) };
	}

	private void askSecondRing() {
		secondRing = abilities != null ? WheelRingControls.ring() : null;
		SkillBarExtraRows.Active row = secondRing != null ? arcRow() : null;
		secondRingRowSlots = row != null ? row.row().slots().size() : 0;
	}

	private int ringPlaceAt(int mouseX, int mouseY) {
		return secondRing == null ? -1 : WheelRingRules.placeAt((mouseX - centreX) / (double) wheelScale,
				(mouseY - centreY) / (double) wheelScale, secondRing.ring().places().size(), secondRingRowSlots, band());
	}

	/** A scroll step through the abilities, the bar's extra row and on into an add-on's ring, round; false without a ring. */
	public boolean scrollThroughRing(boolean backwards) {
		InputHandler input = InputHandler.getInstance();
		askSecondRing();
		if (secondRing == null || !input.isSelectingAbility(abilities)) {
			return false;
		}
		int slots = abilities.slots.size();
		SkillBarExtraRows.Active row = ExtraRowControls.rowBeside(input, abilities);
		int rowSlots = row != null ? row.row().slots().size() : 0;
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
		// one that can be picked would be the target
		lockedSlotIndex = steel && !ignoreMouse && !isOnRing() && hoveredExtraSlot < 0 && hoveredSlotIndex < 0
				? getSlotIndexAt(mouseX, mouseY) : -1;
		List<ScreenRectangle> tooltipObstacles = steel ? List.of() : new ArrayList<>();
		float shown = steel ? Mth.clamp((Util.getMillis() - openedMillis) / (float) WheelRingStyle.FADE_IN_MILLIS, 0.0F, 1.0F) : 1.0F;
		guiGraphics.setColor(1.0F, 1.0F, 1.0F, shown);
		if (steel) {
			renderSteelWheel(guiGraphics, sectors, selectable, extraRow != null ? extraRow.row() : null, partialTick);
		}
		else {
			List<SkillBarExtraRow.Slot> joined = joinedSlots();
			renderClassicRing(guiGraphics, sectors, selectable, joined, x, y, width, height, textColor, partialTick, tooltipObstacles);
			if (extraRow != null && joined.isEmpty()) {
				renderExtraRow(guiGraphics, extraRow.row(), textColor, tooltipObstacles);
			}
			if (secondRing != null) {
				renderSecondRing(guiGraphics, secondRing.ring(), tooltipObstacles);
			}
		}
		guiGraphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
		RenderSystem.disableBlend();

		abilityNames.clear();
		if (isOnRing()) {
			hoveredSlot = null;
		}
		else if (hoveredExtraSlot >= 0 && extraRow != null) {
			if (!ignoreMouse) {
				ExtraRowControls.pickFromWheel(hoveredExtraSlot);
			}
			hoveredSlot = null;
			abilityNames.add(shownName(extraRow.row().slots().get(hoveredExtraSlot).name(), steel));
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

				abilityNames.add(shownName(ability.getName(power), steel));
			}
		}
		else {
			hoveredSlot = null;
			Component locked = lockedName();
			if (locked != null) {
				abilityNames.add(locked);
			}
		}
		line = isOnRing() ? HotbarLine.of(secondRing.ring().places().get(ringSelection.place()), line)
				: steel && !abilityNames.isEmpty()
				? HotbarLine.of(abilityNames.get(0), abilityNames.subList(1, abilityNames.size()), null, false, line) : null;
		if (line != null) {
			line.drawOverHotbar(guiGraphics, shown);
		}
		else if (!abilityNames.isEmpty()) {
			TooltipParams.set(TooltipParams.paperStyle());
			List<FormattedCharSequence> tooltipLines = new ArrayList<>();
			for (Component name : abilityNames) {
				tooltipLines.addAll(CjkText.split(font, name, Math.max(1, this.width - TOOLTIP_MARGIN * 2)));
			}
			ClientTooltipPositioner positioner = (viewportWidth, viewportHeight,
					anchorX, anchorY, tooltipWidth, tooltipHeight) -> positionTooltip(
							viewportWidth, viewportHeight, anchorX, anchorY,
							tooltipWidth, tooltipHeight, tooltipObstacles);
			guiGraphics.renderTooltip(font, tooltipLines, positioner, mouseX, mouseY);
		}
	}

	/** The name of the locked ability pointed at, in grey; null for none. */
	@Nullable
	private Component lockedName() {
		AbilityConditionCheck ability = lockedSlotIndex >= 0 ? abilities.slots.get(lockedSlotIndex).showAbility() : null;
		if (ability == null || minecraft.player == null) {
			return null;
		}
		Component name = ability.ability.getName(ability.ability.getUserPower(minecraft.player));
		if (!name.equals(lockedNameAsItIs)) {
			lockedNameAsItIs = name;
			lockedNameInGrey = name.copy().withColor(WheelRingStyle.LOCKED_NAME);
		}
		return lockedNameInGrey;
	}

	/** A name for the line over the hotbar, in its own colour, or for the classic look's paper tooltip. */
	private static Component shownName(Component name, boolean steel) {
		return steel ? name : name.copy().withStyle(ChatFormatting.BLACK);
	}

	/**
	 * ROTP's ring: a translucent disc per sector, the hovered one lifted and grown, the icons and the key labels over it;
	 * the R775 ring's cooldowns and current slot in the official skill bar's pieces (ClassicHotbar).
	 */
	private void renderClassicRing(GuiGraphics guiGraphics, List<HotbarSlot> sectors, boolean[] selectable, List<SkillBarExtraRow.Slot> joined,
			float x, float y, float width, float height, int textColor, float partialTick, List<ScreenRectangle> tooltipObstacles) {
		PoseStack pose = guiGraphics.pose();
		boolean joinedChosen = !joined.isEmpty() && ExtraRowControls.isFocused(abilities);
		int n = sectors.size() + joined.size();
		float angle0 = 0;
		float fill = 1f / n;
		float angleStep = 2 * (float) Math.PI * fill;
		if (COUNTER_CLOCKWISE) {
			angleStep = -angleStep;
			fill = -fill;
		}

		AbilityIconSprites abilityIconSprites = StandSkinsLoader.getInstance().abilityIcons;
		for (int i = 0; i < sectors.size(); i++) {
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
			renderClassicSector(pose, x, y, width, height, angle0, fill, sectorTint, highlight);
			angle0 += angleStep;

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
				boolean current = slot.index == abilities.slotIndex && !joinedChosen && !highlight;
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
				renderClassicNumber(guiGraphics, HotbarSelectionRules.numberKeyOfSlot(slot.index, selectable), i, n, textColor, tooltipObstacles);
			}
		}

		int powerSelectable = ExtraRowControls.powerSelectable(abilities);
		for (int i = 0; i < joined.size(); i++) {
			SkillBarExtraRow.Slot slot = joined.get(i);
			int sector = sectors.size() + i;
			boolean highlight = i == hoveredExtraSlot;
			renderClassicSector(pose, x, y, width, height, angle0, fill, ARGB.white(highlight ? 0.5f : 0.25f), highlight);
			angle0 += angleStep;
			renderClassicJoinedSlot(guiGraphics, slot, sector, n, joinedChosen && i == ExtraRowControls.selectedSlot() && !highlight, tooltipObstacles);
			renderClassicNumber(guiGraphics, ExtraRowRules.numberKeyOfSlot(i, powerSelectable), sector, n, textColor, tooltipObstacles);
		}
	}

	/** A sector of the classic ring from {@code angle0} on, the one pointed at lifted and grown. */
	private void renderClassicSector(PoseStack pose, float x, float y, float width, float height, float angle0, float fill,
			int sectorTint, boolean highlight) {
		if (highlight) {
			pose.pushPose();
			pose.translate(centreX, centreY, 0);
			pose.scale(1.1f, 1.1f, 1);
			pose.translate(-centreX, -centreY, 10);
		}
		BlitFloat.blitRadial(pose, Minecraft.getInstance(), texture,
				x, y, width, height, 0,
				angle0, fill, sectorTint);
		if (highlight) {
			pose.popPose();
		}
	}

	/** The icon of an add-on's slot on a sector of the classic ring, as an ability's; what is left of its time over the icon's foot. */
	private void renderClassicJoinedSlot(GuiGraphics guiGraphics, SkillBarExtraRow.Slot slot, int sector, int n, boolean current,
			List<ScreenRectangle> tooltipObstacles) {
		PoseStack pose = guiGraphics.pose();
		int[] iconPos = posAtSector(sector, n, WheelPlacementRules.ICON_RADIUS);
		int iconX = iconPos[0] - 8;
		int iconY = iconPos[1] - 8;
		boolean goesOn = slot.timeLeft() > 0;
		pushScaleAt(pose, iconPos[0], iconPos[1]);
		BlitFloat.blit(pose, minecraft, slot.icon(), iconX, iconY, 16, 16, 0,
				goesOn || slot.usable() ? BlitFloat.NO_TINT : PowerHudControlsElement.unusableIconTint());
		PowerHudControlsElement.renderClassicCooldownFill(guiGraphics, iconX - 3, iconY - 3, slot.cooldown());
		if (current) {
			ClassicHotbar.drawSelection(pose, false, iconX - 3, iconY - 3, BlitFloat.NO_TINT);
		}
		if (goesOn) {
			renderTimeLeft(guiGraphics, iconX, iconY, slot.timeLeft());
		}
		popScale(pose);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		tooltipObstacles.add(toRect(current
				? WheelPlacementRules.scaledAnchorBox(iconPos[0], iconPos[1], -12, -12, 24, 24, wheelScale)
				: WheelPlacementRules.sectorIconBox(centreX, centreY, wheelScale, sector, n, COUNTER_CLOCKWISE)));
	}

	/** The label of a number key beside a sector of the classic ring; nothing for a key the player does not have. */
	private void renderClassicNumber(GuiGraphics guiGraphics, int numberKey, int sector, int n, int textColor,
			List<ScreenRectangle> tooltipObstacles) {
		String digit = InputHandler.getInstance().hotbarNumberKeyLabel(numberKey);
		if (digit == null) {
			return;
		}
		PoseStack pose = guiGraphics.pose();
		int[] digitPos = posAtSector(sector, n, WheelPlacementRules.DIGIT_RADIUS);
		int digitWidth = minecraft.font.width(digit);
		tooltipObstacles.add(toRect(WheelPlacementRules.sectorLabelBox(
				centreX, centreY, wheelScale, sector, n, digitWidth, minecraft.font.lineHeight, COUNTER_CLOCKWISE)));
		pushScaleAt(pose, digitPos[0], digitPos[1]);
		guiGraphics.drawCenteredString(minecraft.font, digit,
				digitPos[0], digitPos[1] - minecraft.font.lineHeight / 2, textColor);
		popScale(pose);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
	}

	/**
	 * The R775 wheel (UiLook.NEW, 12-22): sectors in one picture (WheelRingTexture), the one pointed at warmer with gold round
	 * it; the abilities' ring and, round it, one band for the bar's extra row and an add-on's ring. Every
	 * fact is shown once: a cooldown by the icon, what is left of an entry's time by its sector, a name by the line over the
	 * hotbar.
	 */
	private void renderSteelWheel(GuiGraphics guiGraphics, List<HotbarSlot> sectors, boolean[] selectable, @Nullable SkillBarExtraRow row,
			float partialTick) {
		int abilityCount = sectors.size();
		// behind the abilities the row's slots are counted, in their ring or in the arc, then the places of an add-on's ring
		int rowSlots = row != null ? row.slots().size() : 0;
		int joinedSlots = joinedSlots().size();
		boolean rowChosen = row != null && ExtraRowControls.isFocused(abilities);
		List<SelectionWheelRing.Entry> places = secondRing != null ? secondRing.ring().places() : List.of();
		int hovered = -1;
		int closed = -1;
		int current = rowChosen ? abilityCount + ExtraRowControls.selectedSlot() : -1;
		for (int i = 0; i < abilityCount; i++) {
			if (sectors.get(i).index == hoveredSlotIndex) {
				hovered = i;
			}
			if (sectors.get(i).index == lockedSlotIndex) {
				closed = i;
			}
			if (!rowChosen && sectors.get(i).index == abilities.slotIndex) {
				current = i;
			}
		}
		if (hoveredExtraSlot >= 0) {
			hovered = abilityCount + hoveredExtraSlot;
		}
		int hoveredPlace = pickableRingPlace();
		if (hoveredPlace >= 0) {
			hovered = abilityCount + rowSlots + hoveredPlace;
		}
		else if (isOnRing() && !places.get(ringSelection.place()).isEmpty()) {
			closed = abilityCount + rowSlots + ringSelection.place();
		}
		long locked = 0;
		for (int i = 0; i < abilityCount; i++) {
			locked |= selectable[sectors.get(i).index] ? 0 : 1L << i;
		}
		int emptyPlaces = 0;
		int[] timeSteps = new int[abilityCount + rowSlots + places.size()];
		Arrays.fill(timeSteps, WheelRingArt.NO_TIME_LIMIT);
		for (int i = 0; i < rowSlots; i++) {
			float timeLeft = row.slots().get(i).timeLeft();
			timeSteps[abilityCount + i] = timeLeft > 0 ? WheelRingArt.timeSteps(timeLeft) : WheelRingArt.NO_TIME_LIMIT;
		}
		for (int i = 0; i < places.size(); i++) {
			emptyPlaces |= places.get(i).isEmpty() ? 1 << i : 0;
			locked |= places.get(i).isLocked() ? 1L << abilityCount + rowSlots + i : 0;
			timeSteps[abilityCount + rowSlots + i] = WheelRingArt.timeSteps(places.get(i).timeLeft());
		}
		int growth = growth(hovered);
		int tint = hovered >= 0 && hovered < abilityCount ? policyTint(sectors.get(hovered).showAbility()) : WheelRingArt.NO_TINT;
		WheelRingTexture.render(guiGraphics.pose(), minecraft, centreX, centreY,
				new WheelRingArt.Ring(abilityCount + joinedSlots, rowSlots - joinedSlots, places.size(), closed >= 0 ? closed : hovered,
						closed >= 0, current, emptyPlaces, locked, growth, tint), timeSteps, wheelScale);

		renderSteelAbilities(guiGraphics, sectors, abilityCount + joinedSlots, selectable, hovered, growth, partialTick);
		if (row != null) {
			renderSteelExtraRow(guiGraphics, row, joinedSlots > 0, abilityCount, growth);
		}
		if (secondRing != null) {
			renderSteelRing(guiGraphics, secondRing.ring(), hoveredPlace, growth);
		}
	}

	private void renderSteelAbilities(GuiGraphics guiGraphics, List<HotbarSlot> sectors, int ringSectors, boolean[] selectable, int hovered,
			int growth, float partialTick) {
		AbilityIconSprites abilityIconSprites = StandSkinsLoader.getInstance().abilityIcons;
		for (int i = 0; i < sectors.size(); i++) {
			HotbarSlot slot = sectors.get(i);
			AbilityConditionCheck ability = slot.showAbility();
			if (ability == null) {
				continue;
			}
			Power<?> power = minecraft.player != null ? ability.ability.getUserPower(minecraft.player) : null;
			TextureAtlasSprite sprite = abilityIconSprites.getAbilityIcon(ability.ability, power, standSkin);
			boolean highlight = i == hovered;
			// shown but not selectable: the look of a locked ability ("Show locked abilities")
			boolean locked = !selectable[slot.index];
			double angle = WheelRingRules.abilitySector(i, ringSectors).middle();
			if (sprite != null) {
				int tint = locked ? PowerHudControlsElement.LOCKED_ICON_TINT : PowerHudControlsElement.abilityColor(BlitFloat.NO_TINT, ability);
				renderSteelIcon(guiGraphics, angle, WheelRingStyle.INNER_ICONS + iconStep(highlight, growth), locked,
						PowerHudControlsElement.cooldownRatio(ability.ability, power, partialTick),
						(x, y) -> ability.ability.renderAbilityIcon(power, guiGraphics, sprite, x, y, tint));
			}
			boolean usable = !locked && PowerHudControlsElement.drawnUsable(ability);
			renderSteelNumber(guiGraphics, HotbarSelectionRules.numberKeyOfSlot(slot.index, selectable), angle, innerNumbers,
					numberColor(highlight, usable));
		}
	}

	/**
	 * The bar's extra row: in the abilities' ring behind them where it has joined the bar, else as an arc in the outer band, under
	 * the ring as the row is under the bar.
	 */
	private void renderSteelExtraRow(GuiGraphics guiGraphics, SkillBarExtraRow row, boolean joined, int abilityCount, int growth) {
		int slots = row.slots().size();
		int powerSelectable = ExtraRowControls.powerSelectable(abilities);
		for (int i = 0; i < slots; i++) {
			SkillBarExtraRow.Slot slot = row.slots().get(i);
			boolean highlight = i == hoveredExtraSlot;
			double angle = joined ? WheelRingRules.abilitySector(abilityCount + i, abilityCount + slots).middle()
					: WheelExtraRowRules.slotAngle(i, slots);
			boolean usable = SkillBarFrames.extraSlotUsable(slot);
			int tint = usable ? BlitFloat.NO_TINT : PowerHudControlsElement.UNUSABLE_ICON_TINT;
			double icons = joined ? WheelRingStyle.INNER_ICONS : WheelRingStyle.OUTER_ICONS;
			renderSteelIcon(guiGraphics, angle, icons + iconStep(highlight, growth), false, slot.cooldown(),
					(x, y) -> BlitFloat.blit(guiGraphics.pose(), minecraft, slot.icon(), x, y, SkillSprite.ICON_SIZE, SkillSprite.ICON_SIZE, 0, tint));
			if (joined || outerNumbers) {
				renderSteelNumber(guiGraphics, ExtraRowRules.numberKeyOfSlot(i, powerSelectable), angle,
						joined ? innerNumbers : WheelRingStyle.OUTER_NUMBERS, numberColor(highlight, usable));
			}
		}
	}

	/** An add-on's ring (SelectionWheelRings) in the outer band. */
	private void renderSteelRing(GuiGraphics guiGraphics, SelectionWheelRing ring, int hoveredPlace, int growth) {
		int places = ring.places().size();
		for (int i = 0; i < places; i++) {
			SelectionWheelRing.Entry entry = ring.places().get(i);
			if (entry.isEmpty()) {
				continue;
			}
			boolean highlight = i == hoveredPlace;
			double angle = WheelRingRules.sector(i, places, secondRingRowSlots, WheelRingRules.R775).middle();
			int tint = entry.isLocked() ? PowerHudControlsElement.LOCKED_ICON_TINT : BlitFloat.NO_TINT;
			renderSteelIcon(guiGraphics, angle, WheelRingStyle.OUTER_ICONS + iconStep(highlight, growth), entry.isLocked(), 0,
					(x, y) -> BlitFloat.blit(guiGraphics.pose(), minecraft, entry.icon(), x, y, SkillSprite.ICON_SIZE, SkillSprite.ICON_SIZE, 0, tint));
			if (outerNumbers && entry.number() != SelectionWheelRing.Entry.NO_NUMBER) {
				renderSteelNumber(guiGraphics, entry.number() - 1, angle, WheelRingStyle.OUTER_NUMBERS,
						numberColor(highlight, !entry.isLocked()));
			}
		}
	}

	/** Draws an icon with its corner at a point. */
	private interface IconDrawing {
		void drawAt(float x, float y);
	}

	private void renderSteelIcon(GuiGraphics guiGraphics, double angle, double distance, boolean locked, float cooldown, IconDrawing icon) {
		PoseStack pose = guiGraphics.pose();
		int[] middle = WheelPlacementRules.pointAt(centreX, centreY, wheelScale, angle, distance);
		int x = middle[0] - SkillSprite.ICON_SIZE / 2;
		int y = middle[1] - SkillSprite.ICON_SIZE / 2;
		float scale = WheelPlacementRules.iconScale(wheelScale);
		pushScaleAt(pose, middle[0], middle[1], scale);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		CoolingIcon.draw(guiGraphics, x, y, cooldown, () -> icon.drawAt(x, y));
		if (locked) {
			float inset = distance >= WheelRingStyle.OUTER_FROM ? WheelPlacementRules.outerPadlockInset(wheelScale) / scale : 0;
			renderPadlock(pose, x - inset, y - inset);
		}
		popScale(pose, scale);
	}

	/** Over the corner of an icon at ({@code iconX}, {@code iconY}), as on the skill bar. */
	private static void renderPadlock(PoseStack pose, float iconX, float iconY) {
		SkillSprite padlock = SkillSprite.PADLOCK;
		GuiSprites.draw(pose, padlock.id, iconX + SkillSprite.PADLOCK_X - SkillSprite.ICON_OFFSET,
				iconY + SkillSprite.PADLOCK_Y - SkillSprite.ICON_OFFSET, padlock.width, padlock.height, BlitFloat.NO_TINT);
	}

	/**
	 * The label of a number key at a sector.
	 *
	 * @param numberKey the key, 0 for the first; one the player has no key for draws nothing
	 */
	private void renderSteelNumber(GuiGraphics guiGraphics, int numberKey, double angle, double distance, int color) {
		String label = InputHandler.getInstance().hotbarNumberKeyLabel(numberKey);
		if (label == null) {
			return;
		}
		PoseStack pose = guiGraphics.pose();
		int[] middle = WheelPlacementRules.pointAt(centreX, centreY, wheelScale, angle, distance);
		float scale = WheelPlacementRules.numberScale(wheelScale);
		pushScaleAt(pose, middle[0], middle[1], scale);
		DarkShadowText.draw(guiGraphics, minecraft.font, Component.literal(label), middle[0] - minecraft.font.width(label) / 2,
				middle[1] - minecraft.font.lineHeight / 2, color, 1);
		popScale(pose, scale);
	}

	private static int numberColor(boolean highlight, boolean usable) {
		return highlight ? WheelRingStyle.NUMBER_HOVERED : usable ? WheelRingStyle.NUMBER : WheelRingStyle.NUMBER_CLOSED;
	}

	/** How far the sector pointed at has grown since the pointer came to it, in whole pixels. */
	private int growth(int hovered) {
		long now = Util.getMillis();
		if (hovered != grownSector) {
			grownSector = hovered;
			grownSinceMillis = now;
		}
		float left = 1.0F - Mth.clamp((now - grownSinceMillis) / (float) WheelRingStyle.GROWTH_MILLIS, 0.0F, 1.0F);
		return hovered < 0 ? 0 : Math.round(WheelRingStyle.HOVERED_GROWTH * (1.0F - left * left));
	}

	private static int iconStep(boolean highlight, int growth) {
		return highlight && growth > 0 ? WheelRingStyle.HOVERED_ICON_STEP : 0;
	}

	/** The R775 look, unless the player chose the classic one or the Stand's skin draws a wheel of its own. */
	protected boolean steelLook() {
		return !UiLook.classic() && DEFAULT_TEXTURE.equals(texture);
	}

	/** The colour an add-on gives the ability pointed at (AbilitySelectionVisualPolicies), for the wheel's gold. */
	private static int policyTint(@Nullable AbilityConditionCheck hovered) {
		if (hovered == null) {
			return WheelRingArt.NO_TINT;
		}
		Power<?> power = Minecraft.getInstance().player != null ? hovered.ability.getUserPower(Minecraft.getInstance().player) : null;
		return AbilitySelectionVisualPolicies.selectionTint(hovered.ability, power,
				PowerHudControlsElement.drawnCondition(hovered), AbilitySelectionSurface.SELECTION_WHEEL_HOVERED, WheelRingArt.NO_TINT);
	}

	protected int hoveredSlotIndex;
	/** In the R775 look the slot pointed at that cannot be chosen, -1 for none. */
	private int lockedSlotIndex = -1;
	protected HotbarSlot hoveredSlot;
	/** The slot of the add-on's row under the pointer (H1-D19), -1 for none: then the ring's own. */
	protected int hoveredExtraSlot = -1;
	protected List<Component> abilityNames = new ArrayList<>(2);
	/** The line over the hotbar as last drawn, kept while it says the same; null for none. */
	@Nullable private HotbarLine line;
	/** The locked ability last pointed at: its name as it is, and in grey. */
	@Nullable private Component lockedNameAsItIs;
	@Nullable private Component lockedNameInGrey;
	private long openedMillis;
	/** The sector that grows (WheelRingArt.Ring's count), -1 for none, and since when the pointer is on it. */
	private int grownSector = -1;
	private long grownSinceMillis;

	/** The place of an add-on's ring that shows the pointer: none for one that cannot be picked. */
	private int pickableRingPlace() {
		int place = ringSelection.place();
		return place >= 0 && secondRing.ring().places().get(place).canPick() ? place : -1;
	}

	/**
	 * An add-on's ring (SelectionWheelRings) in its band in the classic look: a translucent sector per place in the official ring's
	 * picture, the one pointed at brighter (half as much when it is closed) and grown a little: the icon in the band, dim with
	 * a padlock while it is locked, a bar over its foot for what is left of its time, its number beside it in vanilla's white.
	 */
	private void renderSecondRing(GuiGraphics guiGraphics, SelectionWheelRing shown, List<ScreenRectangle> obstacles) {
		PoseStack pose = guiGraphics.pose();
		WheelRingRules.Band band = WheelRingRules.CLASSIC;
		int places = shown.places().size();
		float size = WheelPlacementRules.scaledSize(256, wheelScale);
		float x = (this.width - size) / 2f + centreX - this.width / 2;
		float y = (this.height - size) / 2f + centreY - this.height / 2;
		for (int i = 0; i < places; i++) {
			SelectionWheelRing.Entry entry = shown.places().get(i);
			boolean highlight = i == ringSelection.place() && !entry.isEmpty();
			float alpha = !highlight ? CLASSIC_SECTOR_ALPHA : entry.canPick() ? CLASSIC_POINTED_ALPHA : CLASSIC_CLOSED_POINTED_ALPHA;
			WheelRingRules.Sector sector = WheelRingRules.sector(i, places, secondRingRowSlots, band);
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			if (highlight) {
				pose.pushPose();
				pose.translate(centreX, centreY, 0);
				pose.scale(EXTRA_ROW_HIGHLIGHT_SCALE, EXTRA_ROW_HIGHLIGHT_SCALE, 1);
				pose.translate(-centreX, -centreY, WheelExtraRowRules.highlightDepth());
			}
			BlitFloat.blitRadial(pose, minecraft, EXTRA_ROW_TEXTURE, x, y, size, size, 0,
					(float) sector.start(), (float) (sector.width() / (2 * Math.PI)), ARGB.white(alpha));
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
						entry.isLocked() ? CLASSIC_CLOSED_ICON_TINT : BlitFloat.NO_TINT);
				if (entry.isLocked()) {
					renderPadlock(pose, iconX, iconY);
				}
				if (entry.timeLeft() != SelectionWheelRing.Entry.NO_TIME_LIMIT) {
					renderTimeLeft(guiGraphics, iconX, iconY, entry.timeLeft());
				}
				popScale(pose);
				obstacles.add(toRect(WheelPlacementRules.scaledAnchorBox(iconPos[0], iconPos[1], -8, -8, 16, 16, wheelScale)));
			}
			String digit = entry.isEmpty() ? null : InputHandler.getInstance().hotbarNumberKeyLabel(entry.number() - 1);
			if (digit != null) {
				int[] digitPos = ringPos(i, band.labels());
				int digitWidth = minecraft.font.width(digit);
				obstacles.add(toRect(WheelPlacementRules.scaledAnchorBox(digitPos[0], digitPos[1], -digitWidth / 2,
						-minecraft.font.lineHeight / 2, digitWidth + 1, minecraft.font.lineHeight + 1, wheelScale)));
				pushScaleAt(pose, digitPos[0], digitPos[1]);
				guiGraphics.drawCenteredString(minecraft.font, digit, digitPos[0], digitPos[1] - minecraft.font.lineHeight / 2,
						WheelRingStyle.NUMBER);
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
	 * The add-on's row (SkillBarExtraRows) as an arc under the ring in the classic look, a sector per slot like the ring's: the icon in the band,
	 * dim while it cannot be used and filled from below by its cooldown, the number key that picks it under it, and the row's
	 * title below.
	 */
	private void renderExtraRow(GuiGraphics guiGraphics, SkillBarExtraRow row, int textColor, List<ScreenRectangle> obstacles) {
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
			boolean goesOn = slot.timeLeft() > 0;
			BlitFloat.blit(pose, minecraft, slot.icon(), iconX, iconY, 16, 16, 0, goesOn || slot.usable() ? BlitFloat.NO_TINT
					: ARGB32.multiply(BlitFloat.NO_TINT, PowerHudControlsElement.unusableIconTint()));
			PowerHudControlsElement.renderClassicCooldownFill(guiGraphics, iconX - 3, iconY - 3, slot.cooldown());
			if (goesOn) {
				renderTimeLeft(guiGraphics, iconX, iconY, slot.timeLeft());
			}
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

	private void pushScaleAt(PoseStack pose, int anchorX, int anchorY) {
		pushScaleAt(pose, anchorX, anchorY, wheelScale);
	}

	/** Scales what is drawn next round a point; {@link #popScale(PoseStack, float)} ends it. */
	static void pushScaleAt(PoseStack pose, int anchorX, int anchorY, float scale) {
		if (scale != 1.0F) {
			pose.pushPose();
			pose.translate(anchorX, anchorY, 0);
			pose.scale(scale, scale, 1.0F);
			pose.translate(-anchorX, -anchorY, 0);
		}
	}

	private void popScale(PoseStack pose) {
		popScale(pose, wheelScale);
	}

	static void popScale(PoseStack pose, float scale) {
		if (scale != 1.0F) {
			pose.popPose();
		}
	}

	static ScreenRectangle toRect(WheelPlacementRules.Box box) {
		return new ScreenRectangle(box.x(), box.y(), box.width(), box.height());
	}

	/** The slot of the add-on's row at the pointer, or -1 for the ring's: on its arc (WheelExtraRowRules), or in the ring itself. */
	protected int extraSlotAt(int mouseX, int mouseY, SkillBarExtraRows.Active row) {
		if (!joinedSlots().isEmpty()) {
			return Math.max(-1, sectorAt(mouseX, mouseY) - shownSlots().size());
		}
		double scale = wheelScale;
		return scale == 1.0
				? WheelExtraRowRules.slotAt(mouseX - centreX, mouseY - centreY, row.row().slots().size(), band().reach())
				: WheelExtraRowRules.slotAt((mouseX - centreX) / scale, (mouseY - centreY) / scale, row.row().slots().size(), band().reach());
	}

	public int getSlotIndexAt(int mouseX, int mouseY) {
		if (abilities == null) return -1;
		int sector = sectorAt(mouseX, mouseY);
		List<HotbarSlot> sectors = shownSlots();
		return sector >= 0 && sector < sectors.size() ? sectors.get(sector).index : -1;
	}

	/** The sector of the abilities' ring at the pointer, those of a row that joined it behind the abilities'; -1 for none. */
	private int sectorAt(int mouseX, int mouseY) {
		int xCenter = centreX;
		int yCenter = centreY;
		if (xCenter == mouseX && yCenter == mouseY) {
			return -1;
//			return abilities.slots.size() > abilities.slotIndex ? abilities.slotIndex : -1;
		}
		int xOffs = mouseX - xCenter;
		int yOffs = mouseY - yCenter;
		if (WheelRingRules.overHub(xOffs / wheelScale, yOffs / wheelScale, band())) {
			return -1;
		}
		double angle = Mth.atan2(xOffs, -yOffs); // [0; 2*PI)
		if (COUNTER_CLOCKWISE) {
			angle = 2 * Math.PI - angle;
		}
		if (angle < 0) angle += 2 * Math.PI;
		if (angle >= 2 * Math.PI) angle -= 2 * Math.PI;
		int sectors = ringSectors();
		int sector = Mth.floor(sectors * angle / (2 * Math.PI));
		return sector >= 0 && sector < sectors ? sector : -1;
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
