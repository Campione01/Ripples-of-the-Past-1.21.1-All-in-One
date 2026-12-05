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
import rotp.core.api.skillbar.SkillBarExtraRow;
import rotp.core.api.skillbar.SkillBarExtraRows;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.input.ExtraRowControls;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.input.controlscheme.ClientControlScheme.AbilityControlsEntry;
import rotp.core.client.input.controlscheme.ClientControlScheme.HotbarSlot;
import rotp.core.client.input.controlscheme.ExtraRowRules;
import rotp.core.client.input.controlscheme.HotbarSelectionRules;
import rotp.core.client.input.controlscheme.WheelExtraRowRules;
import rotp.core.client.input.controlscheme.WheelPlacementRules;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.standskin.sprites.AbilityIconSprites;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.client.ui.hud_power.PowerHudControlsElement;
import rotp.core.client.ui.utils.BlitFloat;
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
		placeCentre();
	}

	/** Where the ring is drawn and read from: the screen's middle, or clear of a long skill bar (WheelPlacementRules). */
	protected int centreX;
	protected int centreY;

	private void placeCentre() {
		centreX = this.width / 2;
		centreY = this.height / 2;
		if (abilities == null || PowerHud.abilityHUDInstance == null) {
			return;
		}
		List<WheelPlacementRules.Box> bars = new ArrayList<>();
		for (ScreenRectangle bar : PowerHud.abilityHUDInstance.controls.barBounds(minecraft.font.lineHeight)) {
			bars.add(new WheelPlacementRules.Box(bar.left(), bar.top(), bar.width(), bar.height()));
		}
		int[] centre = WheelPlacementRules.centre(this.width, this.height, bars, ringBoxes(), extraRowBoxes());
		if (centre[0] == centreX && centre[1] == centreY) {
			return;
		}
		centreX = centre[0];
		centreY = centre[1];
		// the pointer is at the screen's middle when the screen opens: take it to the new centre, ignored until it moves
		Window window = minecraft.getWindow();
		ClientCursorUtil.moveCursor(minecraft, centreX / (double) window.getGuiScaledWidth() * window.getScreenWidth(),
				centreY / (double) window.getGuiScaledHeight() * window.getScreenHeight());
		mouseIgnorePos = new int[] { ClientUtil.getScreenMouseX(), ClientUtil.getScreenMouseY() };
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
		return WheelPlacementRules.ring(widths.length, widths, minecraft.font.lineHeight, COUNTER_CLOCKWISE);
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
			return WheelPlacementRules.extraRow(slots, extraWidths, titleWidth, minecraft.font.lineHeight,
					EXTRA_ROW_HIGHLIGHT_SCALE);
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
		mouseIgnorePos = new int[] { ClientUtil.getScreenMouseX(), ClientUtil.getScreenMouseY() };
	}

	/** The pointer on a slot of the add-on's row (a scroll step into it), held there until the mouse moves, as for the ring. */
	public void pointAtExtraSlot(int extraSlot) {
		SkillBarExtraRows.Active row = ExtraRowControls.rowBeside(InputHandler.getInstance(), abilities);
		if (row == null) {
			return;
		}
		Window window = minecraft.getWindow();
		double[] at = WheelExtraRowRules.slotPoint(extraSlot, row.row().slots().size(), WheelExtraRowRules.ICON_RADIUS);
		double guiWidth = window.getGuiScaledWidth();
		double guiHeight = window.getGuiScaledHeight();
		ClientCursorUtil.moveCursor(minecraft, (guiWidth / 2 + centreX - this.width / 2 + at[0]) / guiWidth * window.getScreenWidth(),
				(guiHeight / 2 + centreY - this.height / 2 + at[1]) / guiHeight * window.getScreenHeight());
		mouseIgnorePos = new int[] { ClientUtil.getScreenMouseX(), ClientUtil.getScreenMouseY() };
	}

	protected int[] posAtSector(int index, int count, double distFromCenter) {
		Window window = minecraft.getWindow();
		double[] offset = WheelPlacementRules.sectorOffset(index, count, distFromCenter, COUNTER_CLOCKWISE);
		double xpos = window.getGuiScaledWidth() / 2.0 + centreX - this.width / 2 + offset[0];
		double ypos = window.getGuiScaledHeight() / 2.0 + centreY - this.height / 2 + offset[1];
		return new int[] { (int) xpos, (int) ypos };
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

		float width = 256;
		float height = 256;
		float x = (this.width - width) / 2f + centreX - this.width / 2;
		float y = (this.height - height) / 2f + centreY - this.height / 2;
		PoseStack pose = guiGraphics.pose();
		ResourceLocation texture = DEFAULT_TEXTURE;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		int textColor = standSkin != null ? standSkin.getColor() : 0xFFFFFFFF;
		
		boolean ignoreMouse = checkIsIgnoringMouse(mouseX, mouseY);
		hoveredSlotIndex = ignoreMouse ? abilities.slotIndex : getSlotIndexAt(mouseX, mouseY);
		SkillBarExtraRows.Active extraRow = ExtraRowControls.rowBeside(InputHandler.getInstance(), abilities);
		hoveredExtraSlot = -1;
		if (extraRow != null) {
			hoveredExtraSlot = ignoreMouse
					? ExtraRowControls.isFocused(abilities) ? ExtraRowControls.selectedSlot() : -1
					: extraSlotAt(mouseX, mouseY, extraRow);
			if (hoveredExtraSlot >= 0) {
				hoveredSlotIndex = -1;
			}
		}

		int n = sectors.size();
		boolean[] selectable = abilities.selectableSlots();
		float angle0 = 0;
		float fill = 1f / n;
		float angleStep = 2 * (float) Math.PI * fill;
		if (COUNTER_CLOCKWISE) {
			angleStep = -angleStep;
			fill = -fill;
		}
		
		AbilityIconSprites abilityIconSprites = StandSkinsLoader.getInstance().abilityIcons;
		List<ScreenRectangle> tooltipObstacles = new ArrayList<>();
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
				ability.ability.renderAbilityIcon(abilityCtx, guiGraphics, abilitySprite,
						iconPos[0] - iconWidth / 2, iconPos[1] - iconHeight / 2, iconColor);
				// an icon drawn from an item ends with blending off, as on the HUD
				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
				tooltipObstacles.add(new ScreenRectangle(
						iconPos[0] - (int) iconWidth / 2, iconPos[1] - (int) iconHeight / 2,
						(int) iconWidth, (int) iconHeight));
			}
			

			if (showAbility) {
				String digit = InputHandler.getInstance().hotbarNumberKeyLabel(HotbarSelectionRules.numberKeyOfSlot(slot.index, selectable));
				if (digit != null) {
					int[] digitPos = posAtSector(i, n, WheelPlacementRules.DIGIT_RADIUS);
					int digitWidth = minecraft.font.width(digit);
					tooltipObstacles.add(new ScreenRectangle(
							digitPos[0] - digitWidth / 2, digitPos[1] - minecraft.font.lineHeight / 2,
							digitWidth + 1, minecraft.font.lineHeight + 1));
					guiGraphics.drawCenteredString(minecraft.font, digit,
							digitPos[0], digitPos[1] - minecraft.font.lineHeight / 2, textColor);
					RenderSystem.enableBlend();
					RenderSystem.defaultBlendFunc();
				}
			}
		}
		if (extraRow != null) {
			renderExtraRow(guiGraphics, extraRow.row(), textColor, tooltipObstacles);
		}
		RenderSystem.disableBlend();

		abilityNames.clear();
		if (hoveredExtraSlot >= 0 && extraRow != null) {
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

	protected int hoveredSlotIndex;
	protected HotbarSlot hoveredSlot;
	/** The slot of the add-on's row under the pointer (H1-D19), -1 for none: then the ring's own. */
	protected int hoveredExtraSlot = -1;
	protected List<Component> abilityNames = new ArrayList<>(2);

	/**
	 * The add-on's row (SkillBarExtraRows) as an arc under the ring, a sector per slot like the ring's: the icon in the band,
	 * dim while it cannot be used and filled from below by its cooldown, the number key that picks it under it, and the row's
	 * title below.
	 */
	private void renderExtraRow(GuiGraphics guiGraphics, SkillBarExtraRow row, int textColor, List<ScreenRectangle> obstacles) {
		PoseStack pose = guiGraphics.pose();
		int slots = row.slots().size();
		float size = 256;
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

			double[] icon = WheelExtraRowRules.slotPoint(i, slots, WheelExtraRowRules.ICON_RADIUS);
			int iconX = centreX + Mth.floor(icon[0]) - 8;
			int iconY = centreY + Mth.floor(icon[1]) - 8;
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			pose.pushPose();
			pose.translate(0, 0, WheelExtraRowRules.iconDepth());
			BlitFloat.blit(pose, minecraft, slot.icon(), iconX, iconY, 16, 16, 0,
					slot.usable() ? BlitFloat.NO_TINT : ARGB32.multiply(BlitFloat.NO_TINT, PowerHudControlsElement.UNUSABLE_ICON_TINT));
			PowerHudControlsElement.renderCooldownFill(guiGraphics, iconX - 3, iconY - 3, slot.cooldown());
			pose.popPose();
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			obstacles.add(new ScreenRectangle(iconX, iconY, 16, 16));

			String digit = InputHandler.getInstance().hotbarNumberKeyLabel(ExtraRowRules.numberKeyOfSlot(i, powerSelectable));
			if (digit != null) {
				digits = true;
				double[] at = WheelExtraRowRules.slotPoint(i, slots, WheelExtraRowRules.OUTER_RADIUS + 12);
				int digitX = centreX + Mth.floor(at[0]);
				int digitY = centreY + Mth.floor(at[1]) - minecraft.font.lineHeight / 2;
				int digitWidth = minecraft.font.width(digit);
				obstacles.add(new ScreenRectangle(digitX - digitWidth / 2, digitY, digitWidth + 1, minecraft.font.lineHeight + 1));
				guiGraphics.drawCenteredString(minecraft.font, digit, digitX, digitY, textColor);
				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
			}
		}
		FormattedCharSequence title = PowerHudControlsElement.fitted(minecraft.font, row.title(),
				PowerHudControlsElement.EXTRA_ROW_TITLE_WIDTH);
		int titleY = centreY + (int) Math.ceil(WheelExtraRowRules.OUTER_RADIUS * EXTRA_ROW_HIGHLIGHT_SCALE)
				+ (digits ? minecraft.font.lineHeight + 4 : 3);
		int titleWidth = minecraft.font.width(title);
		obstacles.add(new ScreenRectangle(centreX - titleWidth / 2, titleY, titleWidth + 1, minecraft.font.lineHeight + 1));
		guiGraphics.drawCenteredString(minecraft.font, title, centreX, titleY, textColor);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
	}

	/** The slot of the add-on's row at the pointer, or -1 for the ring's (WheelExtraRowRules). */
	protected int extraSlotAt(int mouseX, int mouseY, SkillBarExtraRows.Active row) {
		return WheelExtraRowRules.slotAt(mouseX - centreX, mouseY - centreY, row.row().slots().size());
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
		SkillBarExtraRows.Active extraRow = abilities != null ? ExtraRowControls.rowBeside(InputHandler.getInstance(), abilities) : null;
		int extraSlot = extraRow != null ? extraSlotAt(mouseX, mouseY, extraRow) : -1;
		if (extraSlot >= 0) {
			ExtraRowControls.pickFromWheel(extraSlot);
			hoveredExtraSlot = extraSlot;
			hoveredSlotIndex = -1;
			return true;
		}
		if (abilities != null) {
			int clickedIndex = getSlotIndexAt(mouseX, mouseY);
			if (clickedIndex >= 0 && clickedIndex < abilities.slots.size()
					&& abilities.slots.get(clickedIndex).selectableAbility() != null) {
				abilities.pickSlot(clickedIndex);
				return true;
			}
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
		
		if (pickAbilityAt((int) mouseX, (int) mouseY)) {
			onClose();
			return true;
		}
		
		return false;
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
