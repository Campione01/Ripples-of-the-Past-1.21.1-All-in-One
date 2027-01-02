package rotp.core.client.ui.hud_power;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.client.ClientPowerCache;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudLayoutPreviews;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.hud_power.PowerHud.AbilityHud;
import rotp.core.client.ui.utils.tooltip.MultiLineScreenTooltip;
import rotp.core.client.ui.utils.tooltip.PowerHudHintTooltipHolder;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.PowerType;

import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;

public abstract class HudElement implements GuiEventListener {
	@ApiStatus.Internal
	public AbilityHud hud;
	public String name;
	public MultiLineScreenTooltip tooltipText;
    public PowerHudHintTooltipHolder tooltip = new PowerHudHintTooltipHolder();
	protected double xOffsetL;
	protected double xOffsetR;
	protected double yOffsetU;
	protected double yOffsetD;
	protected boolean isHovered;

	public SnappingH snappingHorizontal;
	public SnappingV snappingVertical;
//	@Nullable public double[] draggedAt;
	
	public HudElement(String name, int x0, int y0, int width, int height) {
		this(name, SnappingH.LEFT, SnappingV.UP, x0, y0, width, height);
	}
	
	public HudElement(String name, SnappingH snappingHorizontal, SnappingV snappingVertical, int xOffset, int yOffset, int width, int height) {
		this.name = name;
		initText();
		this.snappingHorizontal = snappingHorizontal;
		this.snappingVertical = snappingVertical;
		switch (snappingHorizontal) {
			case LEFT -> this.xOffsetL = xOffset;
			case RIGHT -> this.xOffsetR = xOffset;
			default -> {}
		}
		switch (snappingVertical) {
			case UP -> this.yOffsetU = yOffset;
			case DOWN -> this.yOffsetD = yOffset;
			default -> {}
		}
		updateRectangle(width, height);
	}
	
	protected void initText() {
		this.tooltipText = new MultiLineScreenTooltip(
				Component.translatable("ripples_hud." + name).withStyle(ChatFormatting.BLACK), 
				Component.translatable("ripples_hud." + name + ".desc").withStyle(ChatFormatting.ITALIC, ChatFormatting.DARK_GRAY));
		this.tooltip.set(this.tooltipText);
	}
	
	/** The screen's width in GUI units, by which the layout chooses the bars' length. */
	protected static int screenWidth() {
		return Minecraft.getInstance().getWindow().getGuiScaledWidth();
	}

	public void updateRectangle() {
		updateRectangle(rectangle.width(), rectangle.height());
	}
	
	public void updateRectangle(int width, int height) {
		int guiWidth = Minecraft.getInstance().getWindow().getGuiScaledWidth();
		int guiHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();
		double x0 = switch (snappingHorizontal) {
			case LEFT -> this.xOffsetL;
			case RIGHT -> guiWidth - width - xOffsetR;
			case CENTER -> (guiWidth - width) / 2;
		};
		double y0 = switch (snappingVertical) {
			case UP -> this.yOffsetU;
			case DOWN -> guiHeight - height - yOffsetD;
			case CENTER -> (guiHeight - height) / 2;
		};
		this.xOffsetL = x0;
		this.xOffsetR = guiWidth - x0 - width;
		this.yOffsetU = y0;
		this.yOffsetD = guiHeight - y0 - height;
		this.rectangle = new ScreenRectangle(new ScreenPosition((int) x0, (int) y0), width, height);
	}

	
	public ScreenRectangle rectangle;
	@Override
	public ScreenRectangle getRectangle() {
		return rectangle;
	}
	
	public abstract boolean shouldRender();

	/**
	 * Draws the element at its default coordinates. {@link #shouldRender} was asked when the HUD's frame began, and client
	 * ticks can have passed since: a mod like gnetum draws the HUD spread over several frames. What a tick can take away (the
	 * Stand, its user, the power) is taken here anew, once, and nothing is drawn when it is gone.
	 */
	public abstract void renderElement(GuiGraphics guiGraphics, DeltaTracker deltaTracker);

	@Nullable private Placement drawing;
	private Placement lastPlacement = Placement.IDENTITY;

	/**
	 * Draws the element where the HUD layout puts it (HudLayout.place): its own code keeps drawing at its default
	 * coordinates, and the hover test and {@link #checkTooltip} get the mouse in those coordinates too.
	 */
	public void render(GuiGraphics guiGraphics, DeltaTracker deltaTracker, double mouseX, double mouseY) {
		updateRectangle();
		try (Placement placement = HudLayout.place(guiGraphics, layoutId(), occupiedBox())) {
			if (!placement.shown()) {
				return;
			}
			drawing = placement;
			lastPlacement = placement;
			double localX = placement.localX(mouseX);
			double localY = placement.localY(mouseY);
			isHovered = guiGraphics.containsPointInScissor((int) mouseX, (int) mouseY)
					&& localX >= this.getX()
					&& localY >= this.getY()
					&& localX < this.getX() + this.getWidth()
					&& localY < this.getY() + this.getHeight();
			renderElement(guiGraphics, deltaTracker);
			checkTooltip(localX, localY, deltaTracker);
		}
		finally {
			drawing = null;
		}
	}

	public void render(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
		updateRectangle();
		try (Placement placement = HudLayout.place(guiGraphics, layoutId(), occupiedBox())) {
			if (!placement.shown()) {
				return;
			}
			drawing = placement;
			lastPlacement = placement;
			renderElement(guiGraphics, deltaTracker);
		}
		finally {
			drawing = null;
		}
	}

	/** {@code mouseX} and {@code mouseY} are in the element's own coordinates; tooltips go where the element is shown. */
	protected void checkTooltip(double mouseX, double mouseY, DeltaTracker deltaTracker) {
		tooltip.refreshTooltipForNextRenderPass(isHovered, this.isFocused(), placement().toScreen(this.getRectangle()));
		if (tooltip.wasDisplayed) {
			TooltipParams.set(TooltipParams.paperStyle());
		}
	}

	// the HUD layout

	/** The id the HUD layout and the player's saved layout know the element by. */
	public String layoutId() {
		return HudElementIds.idOf(this);
	}

	/** What the element covers at its default place this frame, at scale 1: its frame in the layout editor. */
	public HudBox occupiedBox() {
		ScreenRectangle rectangle = getRectangle();
		return new HudBox(rectangle.left(), rectangle.top(), rectangle.width(), rectangle.height());
	}

	/** What packing keeps free for it: more than {@link #occupiedBox} when a part comes and goes. */
	public HudBox reservedBox() {
		return occupiedBox();
	}

	/** Where it hangs and packs: an add-on's element sits in no stack until the add-on says so here. */
	protected void layoutSpec(HudSpec.Builder spec) {
	}

	/** The element with sample values, for the layout editor while it is not shown; by default its name in its box. */
	public void renderPreview(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
		HudLayoutPreviews.namedBox(guiGraphics, occupiedBox(), Component.translatable(HudSpec.defaultNameKey(layoutId())));
	}

	/** The placement it is drawn in (the last one outside a draw): to map its own rectangles onto the screen. */
	protected Placement placement() {
		return drawing != null ? drawing : lastPlacement;
	}

	/** The spec the HUD layout registers for this element when the ability HUD adds it. */
	public HudSpec buildLayoutSpec() {
		String id = layoutId();
		String module = HudElementIds.moduleOf(this);
		HudSpec.Builder spec = HudSpec.CORE.equals(module) && CoreHudLayout.hasTemplate(id) ? CoreHudLayout.template(id)
				: HudSpec.builder(id, module).anchor(HudAnchor.TOP_LEFT);
		spec.box(frame -> occupiedBox())
				.reserved(frame -> reservedBox())
				.visible(() -> hud != null && hud.isElementShown(this))
				.preview((graphics, frame, box) -> renderPreview(graphics, Minecraft.getInstance().getTimer()));
		layoutSpec(spec);
		return spec.build();
	}
	
	
	public int getX() { return rectangle.left(); }
	public int getY() { return rectangle.top(); }
	public int getWidth() { return rectangle.width(); }
	public int getHeight() { return rectangle.height(); }
	
	public void setSize(int width, int height) {
		this.rectangle = new ScreenRectangle(rectangle.position(), width, height);
	}


//	@Override
//	public boolean mouseClicked(double mouseX, double mouseY, int button) {
//		if (button == InputConstants.MOUSE_BUTTON_LEFT) {
////			setDraggedAt(mouseX, mouseY);
//			return true;
//		}
//		return false;
//	}
//	
////	protected void setDraggedAt(double mouseX, double mouseY) {
////		int guiWidth = Minecraft.getInstance().getWindow().getGuiScaledWidth();
////		int guiHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();
////		draggedAt = new double[] { mouseX - getX0(guiWidth), mouseY - getY0(guiHeight) };
////	}
//
//	@Override
//	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
////		if (draggedAt == null) {
////			setDraggedAt(mouseX, mouseY);
////		}
////		
//		this.xOffsetL += dragX;
//		this.xOffsetR += dragX;
//		this.yOffsetU += dragY;
//		this.yOffsetD += dragY;
//
//		// XXX (hud elements) limit dragging to screen edges
//		// XXX (hud elements) snap to center / right&down edges
//		
//		return true;
//	}
//
////	@Override
////	public boolean mouseReleased(double mouseX, double mouseY, int button) {
////		draggedAt = null;
////		return true;
////	}

	public enum SnappingH {
		LEFT,
		CENTER,
		RIGHT
	}

	public enum SnappingV {
		UP,
		CENTER,
		DOWN
	}


	protected boolean focused;
	@Override
	public void setFocused(boolean focused) {
		this.focused = focused;
	}

	@Override
	public boolean isFocused() {
		return focused;
	}
	
	
	public static boolean controlsHaveTypeAndAbility(PowerClass<?> powerClass, @Nullable PowerType specificPowerType) {
		Power<?> power = ClientPowerCache.getPower(powerClass);
		if (power != null) {
			PowerType powerType = power.getPowerType();
			if (powerType != null && (specificPowerType == null || powerType == specificPowerType)) {
				ClientControlScheme controlScheme = InputHandler.getInstance().getActiveControlScheme();
				return controlScheme != null && controlScheme.hasAbility(ability -> ability.powerClass() == powerClass);
			}
		}
		
		return false;
	}

}
