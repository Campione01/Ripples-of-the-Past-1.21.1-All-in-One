package rotp.core.client.ui.hud_power;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import rotp.core.api.client.hud.SkillFrames;
import rotp.core.api.client.render.AbilitySelectionSurface;
import rotp.core.api.client.render.AbilitySelectionVisualPolicies;
import rotp.core.api.client.render.HeldItemButtonClaims;
import rotp.core.api.skillbar.SkillBarExtraRow;
import rotp.core.api.skillbar.SkillBarExtraRows;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.input.AbilityInputState;
import rotp.core.client.input.ExtraRowControls;
import rotp.core.client.input.HeldKeyTimer;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.SkillBarHiding;
import rotp.core.client.input.TemporalSuspensionClientState;
import rotp.core.client.input.StandVanillaClickInput;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.input.controlscheme.ClientControlScheme.AbilityControlsEntry;
import rotp.core.client.input.controlscheme.ClientControlScheme.Hotbar;
import rotp.core.client.input.controlscheme.ClientControlScheme.HotbarSlot;
import rotp.core.client.input.controlscheme.ClientControlScheme.InputsByKeyModifier;
import rotp.core.client.input.controlscheme.VariationKey.HeldModifiers;
import rotp.core.client.input.controlscheme.VariationKey.InputModifier;
import rotp.core.client.input.controlscheme.ClientInputBind;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.input.controlscheme.ExtraRowRules;
import rotp.core.client.input.controlscheme.HotbarSelectionRules;
import rotp.core.client.input.controlscheme.VariationKey;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.standskin.sprites.AbilityIconSprites;
import rotp.core.client.textsymbols.IconSymbols;
import rotp.core.client.ui.AbilitySelectionWheel;
import rotp.core.client.ui.ScreenLetsUseWASD;
import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_power.PowerHud.AbilityHud;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.client.ui.utils.CoolingIcon;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.ui.utils.GuiItemIcon;
import rotp.core.client.ui.utils.TextUtil;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.client.util.functions.ShortenText;
import rotp.core.config.client.ClientModSettings;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerData;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.api.temporal.TemporalSuspension;
import rotp.core.compat.v1_21_4.missingmethods.ARGB;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.datafixers.util.Pair;
import org.joml.Vector2i;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.FastColor.ARGB32;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.common.util.TriState;

public class PowerHudControlsElement extends HudElement {
	public static final ResourceLocation HOTBARS_TEX = JojoMod.resLoc("textures/gui/overlay_hotbar.png");
	public static final GuiIcon[] HOTBARS = new GuiIcon[] {
			new GuiIcon(HOTBARS_TEX, 390,  50,  50, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX, 370, 100,  70, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX, 350, 150,  90, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX, 330, 200, 110, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX, 310, 250, 130, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX, 290, 300, 150, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX, 270, 350, 170, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX, 250, 400, 190, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX, 230, 450, 210, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX,   0, 450, 230, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX,   0, 400, 250, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX,   0, 350, 270, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX,   0, 300, 290, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX,   0, 250, 310, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX,   0, 200, 340, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX,   0, 150, 350, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX,   0, 100, 370, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX,   0,  50, 390, 50, 512, 512),
			new GuiIcon(HOTBARS_TEX,   0,   0, 410, 50, 512, 512)
	};
	@Nullable
	public GuiIcon getHotbarSprite(int elementCount) {
		return elementCount > 0 ? HOTBARS[Math.min(elementCount, HOTBARS.length) - 1] : null;
	}
	
	private static final GuiIcon WARNING_ICON = new GuiIcon(JojoMod.resLoc("textures/gui/sprites/warning.png"), 16, 16);

	public PowerHudControlsElement(String name, int x0, int y0, int width, int height) { super(name, x0, y0, width, height); }
	public PowerHudControlsElement(String name, SnappingH snappingHorizontal, SnappingV snappingVertical, int xOffset, int yOffset, int width, int height) { super(name, snappingHorizontal, snappingVertical, xOffset, yOffset, width, height); }

	@Override
	public boolean shouldRender() {
		InputHandler input = InputHandler.getInstance();
		if (input == null) return false;

		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return false;

		// an add-on's row shows with no power HUD at all (a form the player has without any power)
		shownExtraRow = ExtraRowControls.row();
		if (shownKeys(input).scheme() == null && shownExtraRow == null) return false;

		return !hud.forContainerMenu.isFalse();
	}

	@Nullable private SkillBarExtraRows.Active shownExtraRow;

	/** Which keys the element lists: the open HUD's, else the owned powers' off-HUD custom keys. */
	public record ShownKeys<S>(@Nullable S scheme, boolean hudOpen) {
		/** 1.16 updateHotkeyUi / hotbarIsRendered[2]: with no HUD open (currentMode null) the visible OUTSIDE_HUD / ALWAYS keys still draw. */
		public static <S> ShownKeys<S> pick(@Nullable S active, Supplier<S> noHud, Predicate<S> hasKeys) {
			if (active != null) return new ShownKeys<>(active, true);
			S offHud = noHud.get();
			return new ShownKeys<>(hasKeys.test(offHud) ? offHud : null, false);
		}
	}

	private static ShownKeys<ClientControlScheme> shownKeys(InputHandler input) {
		return ShownKeys.pick(input.getActiveControlScheme(), ClientControlScheme::noHudKeys,
				scheme -> !scheme.getCurGroup().getBinds().isEmpty());
	}

	@Override
	public void renderElement(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
		clear();

		Minecraft mc = Minecraft.getInstance();
		InputHandler input = InputHandler.getInstance();
		Font font = mc.font;
		ShownKeys<ClientControlScheme> shown = shownKeys(input);
		ClientControlScheme controlScheme = shown.scheme();
		if (controlScheme == null && shownExtraRow == null) return;
		float partialTick = ClientUtil.partialTick(deltaTracker, false);
		StandSkin standSkin = StandSkinsLoader.getCurSkin();
		int textColor = controlScheme != null && controlScheme.powerClassCosmetic == PowerClass.STAND && standSkin != null
				? standSkin.getColor() : 0xFFFFFFFF;

		if (controlScheme != null) this.prepare(hud, controlScheme, font, input.getCurModifier(), standSkin);
		this.prepareExtraRow(shownExtraRow, input, font);
		// warnings stay tied to an open HUD
		if (shown.hudOpen()) this.updateWarnings(mc.player);
		this.placeWarnings(font, guiGraphics.guiWidth());
		rowsOnScreen = SkillBarHiding.isHidden() ? List.of() : rowBounds(font.lineHeight).stream()
				.map(row -> placement().toScreen(new HudBox(row.left(), row.top(), row.width(), row.height()))).toList();
		// XXX (controls HUD) update size
		// under a selection wheel or hidden by the player only the drawing stops: the keys' state above and the bar's room in
		// the layout stay
		if (!ScreenLetsUseWASD.skillBarHiddenBy(mc.screen) && !SkillBarHiding.isHidden()) {
			this.renderControls(this.getX(), this.getY(), mc, guiGraphics, deltaTracker, font, textColor, partialTick);
			int alpha = InputHandler.inputsDisabled ? 0x40FFFFFF : BlitFloat.NO_TINT;
			this.renderWarnings(guiGraphics, font, alpha);
			drawnBox = drawnBox(font.lineHeight);
		}
		if (!shown.hudOpen()) {
			// 1.16 getSelectedEnabledActions: no HUD open, nothing selected (AbilityHud#isAbilitySelected reads these)
			binds.clear();
			hotbars.clear();
		}
	}
	
	@Override
	protected void checkTooltip(double mouseX, double mouseY, DeltaTracker deltaTracker) {
		if (SkillBarHiding.isHidden()) {
			return;
		}
		for (var abilitySlot : hoverableAbilities) {
			BindUI slot = abilitySlot.getFirst();
			ScreenRectangle rectangle = abilitySlot.getSecond();
			boolean isHovered = rectangle.containsPoint((int) mouseX, (int) mouseY);
			if (isHovered) {
				Screen screen = Minecraft.getInstance().screen;
				if (screen != null) {
					Minecraft minecraft = Minecraft.getInstance();
					List<Component> tooltip = new ArrayList<>();
					for (var byInputMethod : slot.abilities.entrySet()) {
						InputMethod inputMethod = byInputMethod.getKey();
						AbilityBindUI bindUI = byInputMethod.getValue();
						Component keyName = bindUI.temporal != null ? bindUI.keybindName : switch (inputMethod) {
							case CLICK -> slot.fullKeybind;
							case HOLD -> Component.translatable("ripples_hud.hold_key", slot.fullKeybind);
						};
						Ability ability = bindUI.ability.ability;
						Power<?> power = ClientPowerCache.getPower(ability.abilityId);
						Component abilityName = bindUI.temporal != null
								? temporalActionName(bindUI.temporal, bindUI.temporal.action()) : ability.getName(power);
						Component line = Component.translatable("ripples_hud.key_ability", keyName, abilityName)
								.withStyle(ChatFormatting.BLACK);
						tooltip.add(line);
						if (minecraft.player != null) {
							ability.appendWarnings(tooltip, power, minecraft.player);
						}
					}
					if (!slot.standItem.isEmpty()) {
						tooltip.add(Component.translatable("ripples_hud.key_ability", slot.fullKeybind,
								Component.translatable("jojo_ripples.ability.item_use")).withStyle(ChatFormatting.BLACK));
					}
					screen.setTooltipForNextRenderPass(TextUtil.splitMultiLine(minecraft.font, 
							tooltip, TextUtil.TOOLTIP_MAX_WIDTH), offTheWarnings(rectangle), true);
					TooltipParams.set(TooltipParams.paperStyle());
				}
				break;
			}
		}
		for (var extraSlot : hoverableExtraSlots) {
			ScreenRectangle rectangle = extraSlot.getSecond();
			Screen screen = Minecraft.getInstance().screen;
			if (screen != null && rectangle.containsPoint((int) mouseX, (int) mouseY)) {
				Minecraft minecraft = Minecraft.getInstance();
				List<Component> tooltip = List.of(Component.translatable("ripples_hud.key_ability", extraRowUseKeyName(),
						extraSlot.getFirst().name()).withStyle(ChatFormatting.BLACK));
				screen.setTooltipForNextRenderPass(TextUtil.splitMultiLine(minecraft.font,
						tooltip, TextUtil.TOOLTIP_MAX_WIDTH), offTheWarnings(rectangle), true);
				TooltipParams.set(TooltipParams.paperStyle());
				break;
			}
		}
	}

	/** A slot's tooltip below it as vanilla puts it, else beside it where it does not lie on the warnings. */
	private ClientTooltipPositioner offTheWarnings(ScreenRectangle slot) {
		ScreenRectangle onScreen = placement().toScreen(slot);
		HudTooltipRules.Rect at = new HudTooltipRules.Rect(onScreen.left(), onScreen.top(), onScreen.width(), onScreen.height());
		List<HudTooltipRules.Rect> avoid = warningBounds();
		return (screenWidth, screenHeight, mouseX, mouseY, width, height) -> {
			int[] place = HudTooltipRules.place(screenWidth, screenHeight, at, width, height, avoid);
			return new Vector2i(place[0], place[1]);
		};
	}

	/** Where the warnings are on the screen. */
	private List<HudTooltipRules.Rect> warningBounds() {
		List<HudTooltipRules.Rect> onScreen = new ArrayList<>();
		for (HudTooltipRules.Rect warnings : localWarningBounds()) {
			HudBox box = placement().toScreen(new HudBox(warnings.x(), warnings.y(), warnings.width(), warnings.height()));
			onScreen.add(new HudTooltipRules.Rect(box.x(), box.y(), box.w(), box.h()));
		}
		return onScreen;
	}

	/** Where renderWarnings draws the warnings at the bar's default place: an icon and the longest line each. */
	private List<HudTooltipRules.Rect> localWarningBounds() {
		List<HudTooltipRules.Rect> bounds = new ArrayList<>();
		for (WarningUI warning : warnings) {
			bounds.add(new HudTooltipRules.Rect(warning.x(), warning.y(), warning.width(), warning.height()));
		}
		return bounds;
	}

	/** Before the bar ever drew: room for one row, so that it does not jump the frame it first shows. */
	private static HudBox firstBox() {
		return CoreHudLayout.skillBar(PowerHudControlsElement.SLOT_WIDTH * 4 + 21, PowerHudControlsElement.SLOT_HEIGHT + 2,
				UiLook.classic());
	}
	@Nullable private HudBox drawnBox;
	private List<HudBox> rowsOnScreen = List.of();

	/** Where the bar's rows stood on the screen in the last frame that had it, one box each; empty before the first and while the player hides it. */
	public List<HudBox> rowsOnScreen() {
		return rowsOnScreen;
	}

	/** What the bar covered when it last drew: its rows and the warnings, at its default place. */
	@Override
	public HudBox occupiedBox() {
		return drawnBox != null && !drawnBox.isEmpty() ? drawnBox : firstBox();
	}

	// the bars above it in its column move it down: it packs as wide as they are
	@Override
	public HudBox reservedBox() {
		return CoreHudLayout.skillBarReserved(occupiedBox().h(), UiLook.classic());
	}

	@Override
	protected void layoutSpec(HudSpec.Builder spec) {
		spec.relevant(() -> CoreHudSpecs.hasAnyPower() || ExtraRowControls.row() != null);
	}

	// a key's row of four empty slots
	@Override
	public void renderPreview(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
		int x = getX();
		int y = getY();
		Font font = Minecraft.getInstance().font;
		Component key = Component.translatable("jojo.screen.edit_hud_layout.preview.lmb");
		guiGraphics.drawString(font, key, x + (17 - font.width(key)) / 2, y + (SLOT_HEIGHT - font.lineHeight) / 2 + 2, 0xFFFFFFFF);
		if (!UiLook.classic()) {
			SkillBarArt.row(guiGraphics.pose(), x + 17, y, 4, SkillFrames.Material.STONE, BlitFloat.NO_TINT);
			RenderSystem.disableBlend();
			return;
		}
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		ClassicHotbar.drawRow(guiGraphics.pose(), x + 17, y, 4, null, BlitFloat.NO_TINT);
		RenderSystem.disableBlend();
	}

	private HudBox drawnBox(int lineHeight) {
		HudBox box = HudBox.EMPTY;
		for (ScreenRectangle row : rowBounds(lineHeight)) {
			box = box.union(new HudBox(row.left(), row.top(), row.width(), row.height()));
		}
		for (HudTooltipRules.Rect warnings : localWarningBounds()) {
			box = box.union(new HudBox(warnings.x(), warnings.y(), warnings.width(), warnings.height()));
		}
		return box;
	}

	public static int lineGap(boolean classic) {
		return classic ? LINE_GAP : NUMBERS_RISE;
	}

	/** The rows' rectangles at the bar's default place. */
	private List<ScreenRectangle> rowBounds(int lineHeight) {
		List<ScreenRectangle> bounds = new ArrayList<>();
		for (BindUI bind : binds) {
			bounds.add(new ScreenRectangle(getX(), getY() + bind.y, bind.keybindWidth + bind.slotCount() * SLOT_WIDTH + 2,
					SLOT_HEIGHT + 2));
		}
		for (HotbarUILine line : hotbars) {
			int over = line.textOverSlots ? NUMBERS_RISE : 0;
			bounds.add(new ScreenRectangle(getX(), getY() + line.y - over, line.width,
					over + SLOT_HEIGHT + 2 + (line.hasTextLine() ? lineHeight + 2 : 0)));
		}
		ExtraRowUI row = this.extraRow;
		if (row != null) {
			int rowWidth = row.keybindWidth + row.active.row().slots().size() * SLOT_WIDTH + 4;
			Minecraft mc = Minecraft.getInstance();
			Font font = mc != null ? mc.font : null;
			if (row.selecting) {
				InputHandler input = InputHandler.getInstance();
				if (font != null && input != null) {
					int labelX = 18;
					for (int numberKey : row.numberKeys) {
						String label = input.hotbarNumberKeyLabel(numberKey);
						if (label != null) {
							rowWidth = Math.max(rowWidth, labelX + font.width(label));
						}
						labelX += SLOT_WIDTH;
					}
				}
			}
			if (font != null && row.showsTitle()) {
				rowWidth = Math.max(rowWidth, font.width(fitted(font, row.active.row().title(), EXTRA_ROW_TITLE_WIDTH)));
			}
			bounds.add(row.textOverSlots
					? new ScreenRectangle(getX(), getY() + row.y - NUMBERS_RISE, rowWidth, NUMBERS_RISE + SLOT_HEIGHT + 2)
					: new ScreenRectangle(getX(), getY() + row.y, rowWidth, SLOT_HEIGHT + 2 + lineHeight + 2));
		}
		return bounds;
	}

	/** The ability bar's use key, which an add-on's row is used with. */
	static Component extraRowUseKeyName() {
		InputHandler input = InputHandler.getInstance();
		ClientKey key = input != null && input.vanillaKeybinds != null ? new ClientInputBind(input.vanillaKeybinds.useAbility).getKey() : null;
		return key != null ? getKeyName(key, KeyModifier.NONE) : NOT_BOUND;
	}


	

	public static final int SLOT_WIDTH = 20;
	public static final int SLOT_HEIGHT = 20;
	/** Between the bar's slots and what is over them in the classic look. */
	public static final int LINE_GAP = 8;
	/** The same in the R775 look, whose number keys stand there, three pixels clear of the slots. */
	public static final int NUMBERS_RISE = 10;
	public static final int RUNNING_WITH_STAND_RECALLED_FILL = 0x7FFFC000;
	/**
	 * 1.16 HotbarRenderer.renderSlotSelection with greenSelection: the frame tinted (0, 1, 0, hotbar alpha); the classic look
	 * draws such a selection from the official green sheet (classicGreen).
	 */
	public static final int GREEN_SELECTION = 0xFF00FF00;
	/** R773 TS-SUSPEND: the opener filling a locked Temporary Cancel, and the hold's draining border, in gold. */
	public static final int TEMPORAL_OPENER_FILL = 0x70FFD24A;
	public static final int TEMPORAL_HOLD_BORDER = 0xF0FFC21A;
	
	public static class AbilityBindUI {
		public AbilityConditionCheck ability;
		public TextureAtlasSprite sprite;
		public ClientKey key;
		public KeyModifier modifier = KeyModifier.NONE;
		public InputMethod inputMethod;
		public Component keybindName;
		public Component keybindAbilityName;
		/** The suspendable session this slot stands for now, when there is one (TemporalSuspensionClientState). */
		@Nullable public TemporalSuspensionClientState.Slot temporal;
		/** The press this slot stands for goes to a held item (InputHandler.standOutItemTakesPress): drawn as unusable. */
		public boolean givenToItem;
		/** The R775 look: its key is down or was just clicked, and the rim that says what the slot does (null at rest). */
		boolean pressed;
		@Nullable SkillSprite rim;
		/** What is left of its skill's time while one runs (Ability#cl_timeLeftShare), 0 when none does. */
		float timeLeft;
		/** The classic look: the official selection lies on this key's slot now. */
		boolean framed;
	}
	
	public static class BindUI {
		public Component mainKey;
		@Nullable public Component modifierKey;
		public Component fullKeybind;
		@Nullable public KeyModifier modifier;
		public Map<InputMethod, AbilityBindUI> abilities = new EnumMap<>(InputMethod.class);
		/** What the Stand's right click uses, when no ability is left on this button. */
		public ItemStack standItem = ItemStack.EMPTY;
		/** What colours the mouse beside a row of the arms' mode ({@link ArmsModeMouse}), null outside it. */
		@Nullable SkillSprite armsMouse;

		public int y;
		public int keybindWidth;
		public int width;

		public int slotCount() {
			return abilities.size() + (standItem.isEmpty() ? 0 : 1);
		}
	}

	public static class HotbarUILine {
		public List<HotbarSlotUI> slots = new ArrayList<>();
		public HotbarSlotUI selected;
		public Component keybind;
		public Component switchHint;

		public int y;
		public int keybindWidth;
		public int width;

		public boolean isSelectingAbility;
		public boolean highlight;
		@Nullable public Hotbar source;
		/** The use key acts on an add-on's row picked after this one: no key beside it, its selection dimmed. */
		public boolean yieldsUseKey;
		/** Its last slots are an add-on's row that joined it ({@link SkillBarExtraRow#joined}). */
		public boolean hasJoinedRow;
		/** The compact bar hides slots on this side, marked by an arrow beside it (CompactStandHotbarWindow). */
		public boolean hiddenBefore;
		public boolean hiddenAfter;
		/** The room an arrow takes in the look the bar is drawn in. */
		public int markerWidth = CompactStandHotbarWindow.MARKER_WIDTH;
		/**
		 * The R775 look: the number keys stand in the gap over the slots, which is always there, so they move nothing and keep
		 * no line under the bar, as they do in the classic look.
		 */
		public boolean textOverSlots;

		/** Where the first slot starts, after the key and the arrow for slots hidden before it. */
		public int slotsX() {
			return keybindWidth + (hiddenBefore ? markerWidth : 0);
		}

		/** Whether the bar keeps a line of text under it. */
		public boolean hasTextLine() {
			return !textOverSlots && (isSelectingAbility || switchHint != null);
		}
	}

	/** An add-on's row of the bar (SkillBarExtraRows), laid out as a hotbar line under the HUD's own. */
	public static class ExtraRowUI {
		public SkillBarExtraRows.Active active;
		/** The use key, beside the row only while it acts on it. */
		@Nullable public Component keybind;
		public int keybindWidth;
		public int y;
		public int selected;
		public boolean focused;
		public boolean selecting;
		public boolean highlight;
		/** The number key of each slot while the bar selects (0 is the first key), -1 for none. */
		public int[] numberKeys = new int[0];
		/** The R775 look: the number keys over the slots ({@link HotbarUILine#textOverSlots}), no title and no line under them. */
		public boolean textOverSlots;

		/** The classic look's: a title says what the player sees of himself anyway (owner 12-22). */
		boolean showsTitle() {
			return !textOverSlots && !selecting;
		}
	}

	/** The share of its alpha the selection keeps on the row the use key has left. */
	public static final int OTHER_ROW_SELECTION_TINT = 0x50FFFFFF;
	/** The title under an add-on's row is cut to this width, with an ellipsis. */
	public static final int EXTRA_ROW_TITLE_WIDTH = 120;
	
	public static class HotbarSlotUI {
		/** The number key that selects the slot (0 is the first key), or -1 for a slot that cannot be selected. */
		public int numberKey;
		public BindUI bind;
		public AbilityBindUI sprite;
		public Map<InputMethod, AbilityBindUI> abilities = new EnumMap<>(InputMethod.class);
		/** The slot of an add-on's row that stands here, behind the bar's own ones; it has no ability. */
		@Nullable public SkillBarExtraRow.Slot extra;
		/** The R775 look: an add-on's slot that was just used. */
		boolean extraPressed;

		@Nullable
		SkillSprite rim() {
			return sprite != null ? sprite.rim : extra != null ? SkillBarFrames.extraRim(extra, extraPressed) : null;
		}
	}


	public List<BindUI> binds = new ArrayList<>();
	public List<HotbarUILine> hotbars = new ArrayList<>();
	public List<Pair<BindUI, ScreenRectangle>> hoverableAbilities = new ArrayList<>();
	public List<Pair<SkillBarExtraRow.Slot, ScreenRectangle>> hoverableExtraSlots = new ArrayList<>();
	@Nullable public ExtraRowUI extraRow;
	public List<Component> warningLines = new ArrayList<>();
	/** A warning in its place at the bar's default one: its box, and its text's lines right of its icon. */
	private record WarningUI(int x, int y, int width, int height, List<FormattedCharSequence> lines) {}
	private final List<WarningUI> warnings = new ArrayList<>();
	private int controlsHeight;

	public void clear() {
		binds.clear();
		hotbars.clear();
		hoverableAbilities.clear();
		hoverableExtraSlots.clear();
		extraRow = null;
		warningLines.clear();
		warnings.clear();
		controlsHeight = 0;
	}

	public void prepare(AbilityHud hud, ClientControlScheme controlScheme, Font font, 
			@Nonnull KeyModifier modifier, @Nullable StandSkin standSkin) {
		if (controlScheme == null) return;
		ClientControlScheme.MoveGroup curGroup = controlScheme.getCurGroup();
		AbilityIconSprites abilityIconSprites = StandSkinsLoader.getInstance().abilityIcons;
		
		InputHandler modInput = InputHandler.getInstance();
		// each key and slot shows the route its press takes (InputsByKeyModifier#resolveModifier): Variation or a chord
		HeldModifiers held = modInput.getShownModifiers();

		// separate keybinds
		Map<ClientKey, InputsByKeyModifier> binds = curGroup.getBinds();
		for (var bindEntry : binds.entrySet()) {
			ClientKey key = bindEntry.getKey();
			// a Stand that is away leaves the mouse buttons to the player (StandAwayMouseButtons): no rows for them
			if (InputHandler.isMouseButton(key) && controlScheme.powerClassCosmetic == PowerClass.STAND
					&& !modInput.standTakesMouseButtons()) {
				continue;
			}
			BindUI bindUI = new BindUI();
			InputsByKeyModifier bindsForInputMethod = bindEntry.getValue();
			InputModifier route = bindsForInputMethod.resolveModifier(held);
			
			for (InputMethod inputMethod : InputMethod.values()) {
				AbilityBindUI abilityBindUI = makeBindUI(inputMethod, bindsForInputMethod, 
						route, key, 
						abilityIconSprites, standSkin, 
						font, hud.forContainerMenu);
				if (abilityBindUI != null) {
					bindUI.modifier = null;
					bindUI.abilities.put(inputMethod, abilityBindUI);
				}
			}
			
			applyTemporal(bindsForInputMethod, route, key, bindUI.abilities, abilityIconSprites, standSkin, font,
					hud.forContainerMenu);
			// G6-D4: with a tagged item in the hand vanilla tries first, the bare press of the use key is the item's
			if (modInput.standOutItemTakesPress(controlScheme, modInput.isVanillaUseKey(key), modifier, modInput.isVariationKeyHeld())) {
				for (AbilityBindUI givenAway : bindUI.abilities.values()) {
					givenAway.givenToItem = true;
				}
			}
			if (bindUI.abilities.isEmpty()) {
				bindUI.standItem = StandVanillaClickInput.itemOnRightClick(controlScheme, key);
			}
			if (bindUI.slotCount() > 0) {
				bindUI.mainKey = getKeyName(key);
				bindUI.modifierKey = getModifierName(bindUI.modifier);
				bindUI.fullKeybind = getKeyName(key, bindUI.mainKey, bindUI.modifier, true);
				
				bindUI.keybindWidth = font.width(bindUI.mainKey);
				if (bindUI.modifierKey != null) 
					bindUI.keybindWidth = Math.max(bindUI.keybindWidth, font.width(bindUI.modifierKey));
				bindUI.keybindWidth += 4;
				
				bindUI.width = bindUI.keybindWidth + bindUI.slotCount() * SLOT_WIDTH + 4;
				bindUI.armsMouse = InputHandler.isMouseButton(key) && controlScheme.powerClassCosmetic == PowerClass.STAND
						&& modInput.standArmsTakeMouseButtons()
								? InputHandler.LMB.equals(key) ? SkillSprite.LEFT_CLICK_ARMS : SkillSprite.RIGHT_CLICK_ARMS : null;
				this.binds.add(bindUI);
			}
		}

		// hotbars
		boolean standHotbarDisplay = controlScheme.powerClassCosmetic == PowerClass.STAND;
		boolean compactHotbarDisplay = standHotbarDisplay
				&& ClientModSettings.getSettingsReadOnly().compactStandHotbar
				&& hud.forContainerMenu == TriState.DEFAULT
				&& (Minecraft.getInstance().screen == null
						|| Minecraft.getInstance().screen instanceof AbilitySelectionWheel);
		for (Hotbar hotbar : curGroup.hotbars) {
			if (!hotbar.slots.isEmpty()) {
				HotbarUILine hotbarUI = new HotbarUILine();
				hotbarUI.source = hotbar;

				ClientInputBind input = hotbar.useAbilityKey;
				HotbarSlot selectedSlot = hotbar.getSelected();
				
				hotbarUI.isSelectingAbility = modInput.isSelectingAbility(hotbar);
				hotbarUI.highlight = hotbarUI.isSelectingAbility && !hotbar.alwaysSwitchAbility();
				boolean[] selectable = hotbar.selectableSlots();

				for (ClientControlScheme.HotbarSlot slot : hotbar.slots) {
					HotbarSlotUI slotUI = new HotbarSlotUI();
					ClientKey key = input.getKey();
					slotUI.bind = new BindUI();
					slotUI.bind.mainKey = getKeyName(key);
					InputModifier slotRoute = hotbarDisplayModifier(standHotbarDisplay, slot.getBinds().resolveModifier(held));
					InputModifier slotModifier = slotRoute != InputModifier.NONE ? slotRoute : input.getInputModifier();
					slotUI.bind.modifierKey = getModifierName(slotModifier);
					slotUI.bind.fullKeybind = getKeyName(key, slotUI.bind.mainKey, slotModifier, true);
					slotUI.numberKey = HotbarSelectionRules.numberKeyOfSlot(slot.index, selectable);

					for (InputMethod inputMethod : InputMethod.values()) {
						AbilityControlsEntry abilityEntry = slot.getBinds().getFirst(slotRoute, inputMethod);
						if (abilityEntry != null) {
							AbilityConditionCheck ability = abilityEntry.getAbility();
							// an add-on's display setting keeps it off the bar; the key goes on as before
							if (!HotbarSlot.visibleOnBar(ability)) {
								continue;
							}
							AbilityBindUI bind = makeAbilityBindUI(key, null, 
									inputMethod, ability, 
									abilityIconSprites, standSkin, 
									font, hud.forContainerMenu);
							if (bind != null) {
								if (slotUI.sprite == null || inputMethod == InputMethod.HOLD 
										&& InputHandler.getInstance().isHeld(key, standHotbarDisplay ? null : modifier)) {
									slotUI.sprite = bind;
								}
								slotUI.abilities.put(inputMethod, bind);
								slotUI.bind.abilities.put(inputMethod, bind);
							}
						}
					}
					AbilityBindUI temporalBind = applyTemporal(slot.getBinds(), slotRoute, key, slotUI.abilities,
							abilityIconSprites, standSkin, font, hud.forContainerMenu);
					if (temporalBind != null) {
						slotUI.sprite = temporalBind;
						slotUI.bind.abilities.clear();
						slotUI.bind.abilities.putAll(slotUI.abilities);
					}
					// the row shows what can be used: a slot with nothing to draw takes no room, while selecting neither
					if (!slotUI.abilities.isEmpty()) {
						hotbarUI.slots.add(slotUI);
						if (slot == selectedSlot) {
							hotbarUI.selected = slotUI;
						}
					}
				}
				if (!hotbarUI.slots.isEmpty() && shownExtraRow != null && ExtraRowControls.joins(modInput, hotbar)) {
					addJoinedSlots(hotbarUI, hotbar, shownExtraRow.row());
				}
				CompactStandHotbarWindow.Range visibleRange = CompactStandHotbarWindow.visibleRange(
						hotbarUI.slots.size(), hotbarUI.slots.indexOf(hotbarUI.selected), compactHotbarDisplay);
				hotbarUI.slots = new ArrayList<>(hotbarUI.slots.subList(visibleRange.startInclusive(), visibleRange.endExclusive()));
				hotbarUI.hiddenBefore = visibleRange.hiddenBefore();
				hotbarUI.hiddenAfter = visibleRange.hiddenAfter();
				hotbarUI.markerWidth = CompactStandHotbarWindow.markerWidth(UiLook.classic());
				// nothing unlocked yet: no key, no hint and no room for them
				if (hotbarUI.slots.isEmpty()) {
					continue;
				}

				ClientKey hotbarKey = input.getKey();
				hotbarUI.keybind = getKeyName(hotbarKey, KeyModifier.NONE);
				hotbarUI.switchHint = null;
				hotbarUI.textOverSlots = !UiLook.classic();
				if (hotbar.switchAbilityKey != null && UiLook.classic()) {
					ClientKey boundKey = hotbar.switchAbilityKey.getKey();
					if (boundKey != null) {
						ClientModSettings.Settings settings = ClientModSettings.getSettingsReadOnly();
						hotbarUI.switchHint = Component.translatable(HotbarSelectionRules.switchHintKey(
								settings.abilitySelectionWheel, settings.abilitySelectionScroll),
								getKeyName(boundKey, hotbar.switchAbilityKey.getInputModifier()));
					}
				}

				hotbarUI.keybindWidth = font.width(hotbarUI.keybind) + 4;

				this.hotbars.add(hotbarUI);
			}
		}


//		int maxKeybindWidth = this.binds.stream().mapToInt(bind -> bind.keybindWidth).max().orElse(0);
		int maxKeybindWidth = 17;
		for (BindUI bindUI : this.binds) {
			bindUI.keybindWidth = maxKeybindWidth;
		}

		int maxHotbarKeybindWidth = this.hotbars.stream().mapToInt(hotbar -> hotbar.keybindWidth).max().orElse(0);
		for (var hotbarUI : this.hotbars) {
			hotbarUI.keybindWidth = maxHotbarKeybindWidth;
			hotbarUI.width = hotbarUI.slotsX() + hotbarUI.slots.size() * SLOT_WIDTH
					+ (hotbarUI.hiddenAfter ? hotbarUI.markerWidth : 4);
			if (hotbarUI.isSelectingAbility) {
				int labelX = 18 + hotbarUI.slotsX() - hotbarUI.keybindWidth;
				for (HotbarSlotUI slot : hotbarUI.slots) {
					String numberKeyLabel = modInput.hotbarNumberKeyLabel(slot.numberKey);
					if (numberKeyLabel != null) {
						hotbarUI.width = Math.max(hotbarUI.width, labelX + font.width(numberKeyLabel));
					}
					labelX += SLOT_WIDTH;
				}
			}
			else if (hotbarUI.switchHint != null) {
				hotbarUI.width = Math.max(font.width(hotbarUI.switchHint), hotbarUI.width);
			}
		}

		int y = 0;
		for (BindUI bind : this.binds) {
			bind.y = y;
			hoverableAbilities.add(Pair.of(bind, new ScreenRectangle(
					this.getX() + bind.keybindWidth, 
					this.getY() + y, 
					bind.slotCount() * SLOT_WIDTH + 2, SLOT_HEIGHT + 2)));
			y += SLOT_HEIGHT + 2;
		}
		for (HotbarUILine hotbar : this.hotbars) {
			y += lineGap(UiLook.classic());
			hotbar.y = y;
			int x = hotbar.slotsX();
			for (HotbarSlotUI slot : hotbar.slots) {
				ScreenRectangle onScreen = new ScreenRectangle(this.getX() + x, this.getY() + y, SLOT_WIDTH + 2, SLOT_HEIGHT + 2);
				if (slot.bind != null) {
					hoverableAbilities.add(Pair.of(slot.bind, onScreen));
				}
				if (slot.extra != null) {
					hoverableExtraSlots.add(Pair.of(slot.extra, onScreen));
				}
				x += SLOT_WIDTH;
			}
			y += SLOT_HEIGHT + 2;
			if (hotbar.hasTextLine()) {
				y += font.lineHeight + 2;
			}
		}
		controlsHeight = y;
	}

	/** Puts the slots of an add-on's row that joins this bar behind the bar's own: one line with one selection and one count of number keys. */
	private static void addJoinedSlots(HotbarUILine line, Hotbar hotbar, SkillBarExtraRow row) {
		boolean focused = ExtraRowControls.isFocused(hotbar);
		int powerSelectable = ExtraRowControls.powerSelectable(hotbar);
		for (int i = 0; i < row.slots().size(); i++) {
			HotbarSlotUI slotUI = new HotbarSlotUI();
			slotUI.extra = row.slots().get(i);
			slotUI.numberKey = ExtraRowRules.numberKeyOfSlot(i, powerSelectable);
			line.slots.add(slotUI);
			if (focused && i == ExtraRowControls.selectedSlot()) {
				line.selected = slotUI;
			}
		}
		line.hasJoinedRow = true;
	}

	/**
	 * An add-on's row under the HUD's own (SkillBarExtraRows), as a hotbar line: the use key beside whichever row it acts
	 * on, the number keys going on from the HUD's bar into the row while the bar selects, else the row's title under it (in
	 * the R775 look the keys over the row, no title). One that has joined the Stand's bar has no line of its own.
	 */
	void prepareExtraRow(@Nullable SkillBarExtraRows.Active active, InputHandler input, Font font) {
		if (active == null || this.hotbars.stream().anyMatch(line -> line.hasJoinedRow)) return;
		Hotbar primary = ExtraRowControls.primaryHotbar(input);
		ExtraRowUI row = new ExtraRowUI();
		row.active = active;
		row.textOverSlots = !UiLook.classic();
		row.focused = ExtraRowControls.isFocused(primary);
		row.selecting = ExtraRowControls.isSelecting(input, primary);
		row.selected = ExtraRowControls.selectedSlot();
		boolean switchBound = input.vanillaKeybinds != null && !input.vanillaKeybinds.switchSpecial.isUnbound();
		row.highlight = row.selecting && row.focused && switchBound;
		Component useKey = extraRowUseKeyName();
		row.keybind = row.focused ? useKey : null;
		int slots = active.row().slots().size();
		row.numberKeys = new int[slots];
		int powerSelectable = ExtraRowControls.powerSelectable(primary);
		for (int i = 0; i < slots; i++) {
			row.numberKeys[i] = ExtraRowRules.numberKeyOfSlot(i, powerSelectable);
		}
		if (row.focused && primary != null) {
			for (HotbarUILine line : this.hotbars) {
				if (line.source == primary) {
					line.yieldsUseKey = true;
					line.highlight = false;
				}
			}
		}
		row.keybindWidth = this.hotbars.stream().mapToInt(line -> line.keybindWidth).max().orElse(font.width(useKey) + 4);
		int y = controlsHeight + lineGap(UiLook.classic());
		row.y = y;
		int x = row.keybindWidth;
		for (SkillBarExtraRow.Slot slot : active.row().slots()) {
			hoverableExtraSlots.add(Pair.of(slot, new ScreenRectangle(getX() + x, getY() + y, SLOT_WIDTH + 2, SLOT_HEIGHT + 2)));
			x += SLOT_WIDTH;
		}
		controlsHeight = y + SLOT_HEIGHT + 2 + (row.textOverSlots ? 0 : font.lineHeight + 2);
		this.extraRow = row;
	}

	/**
	 * 1.16 ActionsOverlayGui.resolveVisibleActionInSlot: with the variation key held a slot shows its variation (the base
	 * one while that is locked), Stand hotbars included. Other modifiers, a physical chord on the Variation's key too,
	 * still leave a Stand hotbar on its base.
	 */
	static InputModifier hotbarDisplayModifier(boolean standHotbar, InputModifier route) {
		return standHotbar && route != InputModifier.VARIATION ? InputModifier.NONE : route;
	}

	private void updateWarnings(@Nullable Player player) {
		warningLines.clear();
		if (player == null || hud.forContainerMenu.isTrue()) return;

		Set<String> seenWarnings = new HashSet<>();
		for (HotbarUILine hotbar : this.hotbars) {
			if (hotbar.selected != null) {
				for (AbilityBindUI ability : hotbar.selected.abilities.values()) {
					appendWarnings(ability, player, seenWarnings);
				}
			}
		}
		for (BindUI bind : this.binds) {
			for (AbilityBindUI ability : bind.abilities.values()) {
				appendWarnings(ability, player, seenWarnings);
			}
		}
	}

	private void appendWarnings(AbilityBindUI abilityUi, Player player, Set<String> seenWarnings) {
		if (abilityUi == null || !isPrimaryClick(abilityUi.key)) return;

		Ability ability = abilityUi.ability.ability;
		Power<?> power = ClientPowerCache.getPower(ability.abilityId);
		List<Component> warnings = new ArrayList<>();
		ability.appendWarnings(warnings, power, player);
		for (Component warning : warnings) {
			String warningText = warning.getString();
			if (seenWarnings.add(warningText)) {
				warningLines.add(warning);
			}
		}
	}

	/** Puts the warnings beside the key rows as far as they hold them, the rest under the bar ({@link SkillBarWarnings}). */
	private void placeWarnings(Font font, int screenWidth) {
		warnings.clear();
		int rowsRight = 0;
		for (BindUI bind : this.binds) {
			rowsRight = Math.max(rowsRight, getX() + bind.keybindWidth + bind.slotCount() * SLOT_WIDTH + 2);
		}
		int rowsHeight = this.binds.size() * (SLOT_HEIGHT + 2);
		int room = UiLook.classic() || this.binds.isEmpty() ? 0 : SkillBarWarnings.textRoom(rowsRight, screenWidth);
		List<List<FormattedCharSequence>> wrapped = new ArrayList<>();
		if (room > 0) {
			for (Component warning : warningLines) {
				wrapped.add(CjkText.split(font, warning, room));
			}
		}
		int[] heights = wrapped.stream().mapToInt(lines -> SkillBarWarnings.height(lines.size(), font.lineHeight)).toArray();
		int beside = SkillBarWarnings.beside(heights, rowsHeight);
		if (beside > 0) {
			int y = getY() + SkillBarWarnings.top(heights[0], Arrays.stream(heights, 0, beside).sum(), rowsHeight);
			for (int i = 0; i < beside; i++) {
				addWarning(font, SkillBarWarnings.x(rowsRight), y, heights[i], wrapped.get(i));
				y += heights[i];
			}
		}
		int roomUnder = SkillBarWarnings.textRoomUnder(getX(), screenWidth, UiLook.classic());
		int y = getY() + controlsHeight + 4;
		for (Component warning : warningLines.subList(beside, warningLines.size())) {
			List<FormattedCharSequence> lines = CjkText.split(font, warning, roomUnder);
			int height = SkillBarWarnings.height(lines.size(), font.lineHeight);
			addWarning(font, getX(), y, height, lines);
			y += height;
		}
	}

	private void addWarning(Font font, int x, int y, int height, List<FormattedCharSequence> lines) {
		int widest = lines.stream().mapToInt(font::width).max().orElse(0);
		warnings.add(new WarningUI(x, y, SkillBarWarnings.TEXT_X + widest, height, lines));
	}

	private static boolean isPrimaryClick(ClientKey key) {
		return key == InputHandler.LMB || key == InputHandler.RMB;
	}


	/**
	 * R773 TS-SUSPEND: a slot whose ability runs a suspendable session shows what its press does now (Temporary Cancel, its
	 * locked form while the opener plays, Swift, or the original Cancel), from the same resolver the press goes through. With
	 * the variation key turning it into the original Cancel, the slot shows that, not the variation's own move.
	 */
	@Nullable
	private static AbilityBindUI applyTemporal(@Nullable InputsByKeyModifier binds, InputModifier route, ClientKey key,
			Map<InputMethod, AbilityBindUI> abilities, AbilityIconSprites abilitySprites, @Nullable StandSkin standSkin,
			Font font, TriState forContainerMenu) {
		if (binds == null) {
			return null;
		}
		TemporalSuspensionClientState.Slot temporal = binds.resolveTemporal(route);
		if (temporal == null) {
			return null;
		}
		AbilityBindUI shown = null;
		for (AbilityBindUI bind : abilities.values()) {
			if (bind.ability != null && bind.ability.ability == temporal.baseAbility()) {
				shown = bind;
				break;
			}
		}
		if (shown == null) {
			if (!temporal.modifierAllowsPress() || temporal.ability() == null) {
				return null;
			}
			InputMethod inputMethod = inputMethodOf(binds, temporal.baseAbility());
			shown = makeAbilityBindUI(key, KeyModifier.NONE, inputMethod, temporal.ability(), abilitySprites, standSkin, font,
					forContainerMenu);
			if (shown == null) {
				return null;
			}
			abilities.clear();
			abilities.put(inputMethod, shown);
		}
		shown.temporal = temporal;
		InputModifier shownModifier = temporal.action() == temporal.snapshot().normalAction()
				? InputModifier.NONE : InputModifier.VARIATION;
		shown.keybindName = getKeyName(key, shownModifier);
		shown.keybindAbilityName = Component.translatable("ripples_hud.key_ability", shown.keybindName,
				temporalActionName(temporal, temporal.action()));
		Ability base = temporal.baseAbility();
		shown.sprite = abilitySprites.getAbilityIcon(temporal.spriteId(),
				base.abilityId.powerClass() == PowerClass.STAND ? standSkin : null);
		return shown;
	}

	/** A temporal action's name as its Stand's skin words it (as Ability#abilityName does), else the language's. */
	static Component temporalActionName(TemporalSuspensionClientState.Slot temporal, TemporalSuspension.Action action) {
		ResourceLocation id = temporal.icons().idFor(action);
		String key = id.getNamespace() + ".ability." + id.getPath();
		if (temporal.baseAbility().abilityId.powerClass() == PowerClass.STAND
				&& ClientPowerCache.getPower(PowerClass.STAND) instanceof StandPower standPower
				&& StandSkinsLoader.getInstance() != null) {
			StandSkin skin = StandSkinsLoader.getInstance().getSkin(standPower);
			if (skin != null) {
				return skin.translatable(key);
			}
		}
		return Component.translatable(key);
	}

	// How the base ability is bound with no modifier: its own slot's input method.
	private static InputMethod inputMethodOf(InputsByKeyModifier binds, Ability base) {
		Map<InputMethod, List<AbilityControlsEntry>> plain = binds.movesByModifier.get(KeyModifier.NONE);
		if (plain != null) {
			for (Map.Entry<InputMethod, List<AbilityControlsEntry>> entry : plain.entrySet()) {
				for (AbilityControlsEntry bound : entry.getValue()) {
					if (bound.powerClass() == base.abilityId.powerClass() && bound.abilityName().equals(base.name())) {
						return entry.getKey();
					}
				}
			}
		}
		return InputMethod.HOLD;
	}

	@Nullable
	private static AbilityBindUI makeBindUI(InputMethod inputMethod, InputsByKeyModifier binds, 
			InputModifier route, ClientKey key, 
			AbilityIconSprites abilitySprites, @Nullable StandSkin standSkin, 
			Font font, TriState forContainerMenu) {
		List<AbilityControlsEntry> boundAbilities = binds.getAll(route, inputMethod);
		if (boundAbilities.isEmpty()) {
			return null;
		}
		InputHandler.BaseAndActiveAbility choice = new InputHandler.BaseAndActiveAbility();
		ClientControlScheme.setPrioritizedAbility(choice, boundAbilities,
				state -> AbilityInputState.showAbilityInHUD(state, forContainerMenu));
		InputHandler.getInstance().keepWhatArmsDo(key, choice);
		AbilityConditionCheck ability = choice.curActiveAbility;
		AbilityBindUI bindUI = makeAbilityBindUI(key, KeyModifier.NONE,
				inputMethod, ability,
				abilitySprites, standSkin,
				font, forContainerMenu);
		// a slot's variant (Shift, Ctrl) with no icon of its own shows the slot's base ability's icon, not the missing one
		if (bindUI != null && route != InputModifier.NONE && abilitySprites.isMissing(bindUI.sprite)) {
			List<AbilityControlsEntry> baseAbilities = binds.getAll(InputModifier.NONE, inputMethod);
			AbilityConditionCheck base = baseAbilities.isEmpty() ? null : ClientControlScheme.prioritizedAbility(baseAbilities,
					state -> AbilityInputState.showAbilityInHUD(state, forContainerMenu));
			if (base != null && base.ability != null) {
				AbilityIconSprites.reportMissingIcon(bindUI.ability.ability.getSpriteId(
						ClientPowerCache.getPower(bindUI.ability.ability.abilityId)));
				bindUI.sprite = abilitySprites.getAbilityIcon(base.ability,
						ClientPowerCache.getPower(base.ability.abilityId), standSkin);
			}
		}
		return bindUI;
	}

	@Nullable
	private static AbilityBindUI makeAbilityBindUI(ClientKey key, KeyModifier modifier, 
			InputMethod inputMethod, AbilityConditionCheck ability, 
			AbilityIconSprites abilitySprites, @Nullable StandSkin standSkin, 
			Font font, TriState forContainerMenu) {
		if (ability != null && ability.ability != null) {
			boolean showAbility = AbilityInputState.showAbilityInHUD(ability, forContainerMenu);

			if (showAbility) {
				Component keyName = getKeyName(key, modifier);
				Component bindName = inputMethod == InputMethod.HOLD ? Component.translatable("ripples_hud.hold_key", keyName) : keyName;
				Power<?> abilityCtx = ClientPowerCache.getPower(ability.ability.abilityId);

				AbilityBindUI bindUI = new AbilityBindUI();

				bindUI.ability = ability;
				bindUI.sprite = abilitySprites.getAbilityIcon(ability.ability, abilityCtx, standSkin);
				bindUI.key = key;
				bindUI.modifier = modifier;
				bindUI.inputMethod = inputMethod;
				bindUI.keybindName = bindName;
				bindUI.keybindAbilityName = Component.translatable("ripples_hud.key_ability", bindName, ability.ability.getName(abilityCtx));

				return bindUI;
			}
		}
		return null;
	}


	/** The arms' mode, in either look: over the mouse drawn as text at (x, textY). */
	private static void colorArmsMouse(GuiGraphics guiGraphics, SkillSprite grey, int x, int textY, int standColor, int alpha) {
		SkillBarArt.draw(guiGraphics.pose(), grey, x + ArmsModeMouse.SPRITE_X, textY + ArmsModeMouse.SPRITE_Y,
				ArmsModeMouse.tint(standColor) | alpha & 0xFF000000);
	}

	public void renderControls(int x, int y, Minecraft mc, GuiGraphics guiGraphics,
			DeltaTracker deltaTracker, Font font, int textColor, float partialTick) {
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		
		InputHandler modInput = InputHandler.getInstance();
		boolean controlsEnabled = !InputHandler.inputsDisabled;
		int alpha = controlsEnabled ? BlitFloat.NO_TINT : 0x40FFFFFF;
		int standColor = textColor;
		textColor &= alpha;
		boolean steel = !UiLook.classic();
		RunningRims.prepare(this.binds, this.hotbars, mc, partialTick);

		for (BindUI bind : this.binds) {
			GuiIcon hotbarSprite = getHotbarSprite(bind.slotCount());
			if (hotbarSprite != null) {
				int x0 = x;
				int y0 = y;

				y += bind.y;
				if (bind.modifierKey == null) {
					int centered = (bind.keybindWidth - font.width(bind.fullKeybind)) / 2;
					int textY = y + (SLOT_HEIGHT - font.lineHeight) / 2 + 2;
					guiGraphics.drawString(font, bind.fullKeybind,
							x + centered, textY,
							textColor);
					if (bind.armsMouse != null) {
						colorArmsMouse(guiGraphics, bind.armsMouse, x + centered, textY, standColor, alpha);
					}
				}
				else {
					int centered = (bind.keybindWidth - font.width(bind.modifierKey)) / 2;
					guiGraphics.drawString(font, bind.modifierKey, 
							x + centered, y + (SLOT_HEIGHT - font.lineHeight) / 2 - 3, 
							textColor);
					centered = (bind.keybindWidth - font.width(bind.mainKey)) / 2;
					guiGraphics.drawString(font, bind.mainKey, 
							x + centered, y + (SLOT_HEIGHT - font.lineHeight) / 2 + 7, 
							textColor);
				}
				x += bind.keybindWidth;

				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
				if (!steel) {
					renderClassicBindRow(guiGraphics, bind, x, y, mc, alpha);
				}
				else {
					renderSteelBindRow(guiGraphics, bind, x, y, mc, partialTick, alpha, controlsEnabled);
					x = x0;
					y = y0;
					continue;
				}

				for (Map.Entry<InputMethod, AbilityBindUI> abilitySprite : bind.abilities.entrySet()) {
					AbilityBindUI ability = abilitySprite.getValue();
					boolean heldReadyToFire = slotHeldReadyToFire(ability, mc);
					if (!heldReadyToFire && goesOn(ability, mc)) {
						fillRunningWithStandRecalled(guiGraphics, x, y);
					}
					ItemStack claimingItem = HeldItemButtonClaims.claimingItem(mc.player, claimedButton(ability.key));
					if (!claimingItem.isEmpty()) {
						// the held item takes this button's press: its slot shows the item, not the Stand move
						if (!renderClaimPicture(guiGraphics, mc, ability, claimingItem, x + 3, y + 3, alpha)) {
							GuiItemIcon.render(guiGraphics, null, claimingItem, x + 3, y + 3, alpha);
						}
						RenderSystem.enableBlend();
						RenderSystem.defaultBlendFunc();
					}
					else {
						renderAbility(guiGraphics, x, y, ability, mc, partialTick, alpha);
					}

					boolean isClicked = controlsEnabled && isPressed(ability, modInput);
					AbilityConditionCheck condition = ability.ability;
					Power<?> power = ClientPowerCache.getPower(
							condition.ability.abilityId);
					OptionalInt selectionTint =
							AbilitySelectionVisualPolicies
									.selectionTintOverride(
											condition.ability,
											power,
											drawnCondition(condition),
											AbilitySelectionSurface
													.DIRECT_BIND_ACTIVE,
											alpha);
					int frameTint = selectionTint.isPresent() ? selectionTint.getAsInt() : alpha;
					ability.framed = selectionTint.isPresent() || isClicked;
					if (ability.framed) {
						boolean green = classicGreen(heldReadyToFire, frameTint, alpha);
						ClassicHotbar.drawSelection(guiGraphics.pose(), green, x, y, green ? alpha : frameTint);
					}
					renderTemporalHoldBorder(guiGraphics, x, y, ability, partialTick, alpha);

					x += SLOT_WIDTH;
				}
				if (!bind.standItem.isEmpty()) {
					guiGraphics.renderItem(bind.standItem, x + 3, y + 3);
					RenderSystem.enableBlend();
					RenderSystem.defaultBlendFunc();
				}

				x = x0;
				y = y0;
			}
		}
		RunningRims.drawOnKeys(guiGraphics, this.binds, x, y, alpha);

		for (HotbarUILine hotbar : this.hotbars) {
			int x0 = x;
			int y0 = y;

			GuiIcon hotbarSprite = getHotbarSprite(hotbar.slots.size());
			if (hotbarSprite != null) {
				y += hotbar.y;
				if (hotbar.keybind != null && !hotbar.yieldsUseKey) {
					int centered = (hotbar.keybindWidth - font.width(hotbar.keybind)) / 2;
					guiGraphics.drawString(font, hotbar.keybind, 
							x + centered, y + (SLOT_HEIGHT - font.lineHeight) / 2, 
							textColor);
				}
				x += hotbar.slotsX();

				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
				if (!steel) {
					renderClassicHotbarRow(guiGraphics, hotbar, x, y, mc, alpha);
				}
				else {
					renderSteelHotbarRow(guiGraphics, hotbar, x, y, mc, partialTick, alpha, controlsEnabled);
				}
				renderOverflowMarkers(guiGraphics, hotbar, x, y, textColor);

				if (!steel) {
					for (HotbarSlotUI slot : hotbar.slots) {
						boolean heldReadyToFire = slot.sprite != null
								&& slotHeldReadyToFire(slot.sprite, mc);
						if (slot.sprite != null && !heldReadyToFire && goesOn(slot.sprite, mc)) {
							fillRunningWithStandRecalled(guiGraphics, x, y);
						}
						if (slot.sprite != null) {
							renderAbility(guiGraphics, x, y, slot.sprite, mc, partialTick, alpha);
						}
						if (slot.extra != null) {
							renderClassicExtraSlot(guiGraphics, x, y, mc, slot.extra, alpha);
						}
						if (slot == hotbar.selected) {
							int selectionTint = alpha;
							if (slot.sprite != null) {
								AbilityConditionCheck ability =
										slot.sprite.ability;
								Power<?> power = ClientPowerCache.getPower(
										ability.ability.abilityId);
								selectionTint =
										AbilitySelectionVisualPolicies
												.selectionTint(
														ability.ability,
														power,
														drawnCondition(ability),
														AbilitySelectionSurface
																.HOTBAR_SELECTED,
														alpha);
							}
							boolean green = classicGreen(heldReadyToFire, selectionTint, alpha);
							ClassicHotbar.drawSelection(guiGraphics.pose(), green, x, y,
									yieldedSelectionTint(hotbar, green ? alpha : selectionTint));
						
							if (controlsEnabled && hotbar.highlight) {
								float time = modInput.getHotbarsSelectionTime();
								int highlightAlpha = (int) (ClientUtil.getHighlightAlpha(time + 20F, 40F, 40F, 0.25F, 0.5F) * 255F);
								guiGraphics.fill(x - 1, y - 1, x + 23, y + 23, ARGB.white(highlightAlpha));
								RenderSystem.enableBlend();
//							ClientUtil.fillSingleRect(x + hotbarFold.getSlotWithIndex(selected).pos - 4, y - 4, 24, 23, 255, 255, 255, highlightAlpha);
							}
							if (slot.sprite != null) {
								RunningRims.draw(guiGraphics, x, y, slot.sprite, true, alpha);
							}
							if (slot.extra != null) {
								RunningRims.drawClassic(guiGraphics, x, y, slot.extra, true, alpha);
							}
						}
						if (slot.sprite != null) {
							renderTemporalHoldBorder(guiGraphics, x, y, slot.sprite, partialTick, alpha);
						}
						x += SLOT_WIDTH;
					}
				}

				x = x0;
				y += hotbar.textOverSlots ? -NUMBERS_RISE : SLOT_HEIGHT + 4;
				if (hotbar.isSelectingAbility) {
					x += 18 + hotbar.slotsX() - hotbar.keybindWidth;
					for (HotbarSlotUI slot : hotbar.slots) {
						String numberKeyLabel = modInput.hotbarNumberKeyLabel(slot.numberKey);
						if (numberKeyLabel != null) {
							guiGraphics.drawString(font, numberKeyLabel, x, y, textColor);
						}
						x += SLOT_WIDTH;
					}
					x = x0;
				}
				else if (hotbar.switchHint != null) {
					guiGraphics.drawString(font, hotbar.switchHint, x, y, textColor);
				}
			}

			x = x0;
			y = y0;
		}

		renderExtraRow(x, y, mc, guiGraphics, font, textColor, alpha, controlsEnabled);
		RenderSystem.disableBlend();
	}

	/** Arrows beside a compact bar where it hides slots; slotsX is where its first slot starts. */
	private static void renderOverflowMarkers(GuiGraphics guiGraphics, HotbarUILine hotbar, int slotsX, int y, int colour) {
		if (!UiLook.classic()) {
			// the R775 arrows keep their own light colour and ink outline, dimmed with the bar
			int tint = colour | 0xFFFFFF;
			if (hotbar.hiddenBefore) {
				SkillBarArt.arrow(guiGraphics.pose(), slotsX, y, hotbar.slots.size(), true, tint);
			}
			if (hotbar.hiddenAfter) {
				SkillBarArt.arrow(guiGraphics.pose(), slotsX, y, hotbar.slots.size(), false, tint);
			}
			return;
		}
		int markerY = y + (SLOT_HEIGHT - CompactStandHotbarWindow.MARKER_HEIGHT) / 2;
		if (hotbar.hiddenBefore) {
			fillMarker(guiGraphics, slotsX - CompactStandHotbarWindow.MARKER_WIDTH, markerY, true, colour);
		}
		if (hotbar.hiddenAfter) {
			fillMarker(guiGraphics, slotsX + hotbar.slots.size() * SLOT_WIDTH + 3, markerY, false, colour);
		}
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
	}

	private static void fillMarker(GuiGraphics guiGraphics, int x, int y, boolean pointsLeft, int colour) {
		for (int[] px : CompactStandHotbarWindow.markerPixels(pointsLeft)) {
			guiGraphics.fill(x + px[0], y + px[1], x + px[0] + px[2], y + px[1] + px[3], colour);
		}
	}

	/** The selection of a bar that gave the use key to an add-on's row, dimmed. */
	static int yieldedSelectionTint(HotbarUILine hotbar, int tint) {
		return hotbar.yieldsUseKey ? ARGB32.multiply(tint, OTHER_ROW_SELECTION_TINT) : tint;
	}

	private void renderExtraRow(int x, int y, Minecraft mc, GuiGraphics guiGraphics, Font font, int textColor, int alpha,
			boolean controlsEnabled) {
		ExtraRowUI row = this.extraRow;
		if (row == null) {
			return;
		}
		List<SkillBarExtraRow.Slot> slots = row.active.row().slots();
		int x0 = x;
		y += row.y;
		if (row.keybind != null) {
			int centered = (row.keybindWidth - font.width(row.keybind)) / 2;
			guiGraphics.drawString(font, row.keybind, x + centered, y + (SLOT_HEIGHT - font.lineHeight) / 2, textColor);
		}
		x += row.keybindWidth;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		if (!UiLook.classic()) {
			renderSteelExtraRow(guiGraphics, row, x, y, mc, alpha, controlsEnabled);
		}
		else {
			ClassicHotbar.drawRow(guiGraphics.pose(), x, y, slots.size(), null, alpha);
			for (int i = 0; i < slots.size(); i++) {
				if (i != row.selected) {
					RunningRims.drawClassic(guiGraphics, x + i * SLOT_WIDTH, y, slots.get(i), false, alpha);
				}
			}
			for (int i = 0; i < slots.size(); i++) {
				SkillBarExtraRow.Slot slot = slots.get(i);
				renderClassicExtraSlot(guiGraphics, x, y, mc, slot, alpha);
				if (i == row.selected) {
					int frameTint = row.focused ? alpha : ARGB32.multiply(alpha, OTHER_ROW_SELECTION_TINT);
					ClassicHotbar.drawSelection(guiGraphics.pose(), false, x, y, frameTint);
					if (controlsEnabled && row.highlight) {
						float time = InputHandler.getInstance().getHotbarsSelectionTime();
						int highlightAlpha = (int) (ClientUtil.getHighlightAlpha(time + 20F, 40F, 40F, 0.25F, 0.5F) * 255F);
						guiGraphics.fill(x - 1, y - 1, x + 23, y + 23, ARGB.white(highlightAlpha));
						RenderSystem.enableBlend();
					}
					RunningRims.drawClassic(guiGraphics, x, y, slot, true, alpha);
				}
				x += SLOT_WIDTH;
			}
		}
		int underY = y + SLOT_HEIGHT + 4;
		if (row.selecting) {
			x = x0 + 18;
			for (int numberKey : row.numberKeys) {
				String label = InputHandler.getInstance().hotbarNumberKeyLabel(numberKey);
				if (label != null) {
					guiGraphics.drawString(font, label, x, row.textOverSlots ? y - NUMBERS_RISE : underY, textColor);
				}
				x += SLOT_WIDTH;
			}
		}
		if (row.showsTitle()) {
			guiGraphics.drawString(font, fitted(font, row.active.row().title(), EXTRA_ROW_TITLE_WIDTH), x0, underY, textColor);
		}
	}

	/**
	 * What stands in an add-on's slot in the classic look: its icon, dim while it cannot be used, before the gold of a skill that
	 * goes on while the slot's does, under the cooldown's fill.
	 */
	private static void renderClassicExtraSlot(GuiGraphics guiGraphics, int x, int y, Minecraft mc, SkillBarExtraRow.Slot slot, int alpha) {
		boolean goesOn = slot.timeLeft() > 0;
		if (goesOn) {
			fillRunningWithStandRecalled(guiGraphics, x, y);
		}
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BlitFloat.blit(guiGraphics.pose(), mc, slot.icon(), x + 3, y + 3, 16, 16, 0,
				goesOn || slot.usable() ? alpha : ARGB32.multiply(alpha, unusableIconTint()));
		renderCooldownFill(guiGraphics, x, y, slot.cooldown());
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
	}

	/** The text cut to the width with an ellipsis, whole when it fits. */
	public static FormattedCharSequence fitted(Font font, Component text, int width) {
		if (font.width(text) <= width) {
			return text.getVisualOrderText();
		}
		FormattedText ellipsis = FormattedText.of("...");
		FormattedText cut = font.substrByWidth(text, width - font.width(ellipsis));
		return Language.getInstance().getVisualOrder(FormattedText.composite(cut, ellipsis));
	}

	private void renderWarnings(GuiGraphics guiGraphics, Font font, int alpha) {
		int textColor = ARGB32.multiply(0xFFFF5555, alpha);
		for (WarningUI warning : warnings) {
			WARNING_ICON.render(guiGraphics.pose(), warning.x(), warning.y() + (warning.height() - SkillBarWarnings.ROW) / 2, alpha);
			int y = warning.y() + (warning.height() - warning.lines().size() * font.lineHeight + 1) / 2;
			for (FormattedCharSequence line : warning.lines()) {
				guiGraphics.drawString(font, line, warning.x() + SkillBarWarnings.TEXT_X, y, textColor);
				y += font.lineHeight;
			}
		}
	}

	/*
	 * 1.16 ActionsOverlayGui.renderActionIcon: a hold-to-fire action held past its getHoldDurationToFire (heldReadyToFire)
	 * filled its slot green behind its icon. The classic look draws that slot and its selection from the official green
	 * sheet (classicGreen), the R775 look turns its rim green (steelRim).
	 */
	private static boolean slotHeldReadyToFire(AbilityBindUI abilityUi, Minecraft mc) {
		return mc.player != null && abilityUi.ability.ability.isHeldReadyToFire(mc.player);
	}

	@Nullable
	static HeldItemButtonClaims.Button claimedButton(@Nullable ClientKey key) {
		return InputHandler.LMB.equals(key) ? HeldItemButtonClaims.Button.LEFT
				: InputHandler.RMB.equals(key) ? HeldItemButtonClaims.Button.RIGHT : null;
	}

	/** Draws the picture the held item's claim gives for this way of pressing the button; false when it gives none. */
	private static boolean renderClaimPicture(GuiGraphics guiGraphics, Minecraft mc, AbilityBindUI ability, ItemStack claimingItem,
			int iconX, int iconY, int alpha) {
		ResourceLocation picture = HeldItemButtonClaims.claimingPicture(mc.player, claimingItem, claimedButton(ability.key), ability.inputMethod);
		if (picture == null) {
			return false;
		}
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BlitFloat.blit(guiGraphics.pose(), mc, picture, iconX, iconY, SkillSprite.ICON_SIZE, SkillSprite.ICON_SIZE, 0, alpha);
		return true;
	}

	/*
	 * The owner's 收回仍持續: a skill that goes on with its Stand recalled (Ability#cl_runsWithStandRecalled) has its slot
	 * lit while the Stand is away: behind the icon in gold in the classic look, by its jade rim in the R775 one. So has one
	 * whose time runs (RunningRim), which is lit with the Stand out too.
	 */
	private static boolean runsWithStandRecalled(AbilityBindUI abilityUi, Minecraft mc) {
		Ability ability = abilityUi.ability.ability;
		return mc.player != null && showsRunningWithStandRecalled(StandUtil.getSummonedStand(mc.player) != null,
				ability.abilityId.powerClass() == PowerClass.STAND,
				() -> abilityUi.timeLeft > 0 || ability.cl_runsWithStandRecalled(mc.player));
	}

	/** The classic look has one sign for both, the gold behind the icon. */
	private static boolean goesOn(AbilityBindUI ability, Minecraft mc) {
		return ability.timeLeft > 0 || runsWithStandRecalled(ability, mc);
	}

	private static void fillRunningWithStandRecalled(GuiGraphics guiGraphics, int x, int y) {
		guiGraphics.fill(x + 1, y + 1, x + 21, y + 21, RUNNING_WITH_STAND_RECALLED_FILL);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
	}

	private static boolean isPressed(AbilityBindUI ability, InputHandler input) {
		return switch (ability.inputMethod) {
			case CLICK -> input.wasKeyClickedRecently(ability.key);
			case HOLD -> {
				HeldKeyTimer heldKeyTimer = input.getHeldKeyTimer(ability.key);
				yield heldKeyTimer != null && heldKeyTimer.isDefinitelyHold();
			}
		};
	}

	/** The same for the R775 look, where a slot also shows its key held down ({@link SkillBarFrames#pressed}). */
	private static boolean isPressedOrHeld(AbilityBindUI ability, boolean oneSlot, InputHandler input) {
		return SkillBarFrames.pressed(isPressed(ability, input), input.isHeld(ability.key, null), oneSlot);
	}

	/** A key's row in the R775 look: the connected row, the rims of what its slots do, their icons, what their lower edges say. */
	private static void renderSteelBindRow(GuiGraphics guiGraphics, BindUI bind, int x, int y, Minecraft mc, float partialTick,
			int alpha, boolean controlsEnabled) {
		SkillBarArt.row(guiGraphics.pose(), x, y, bind.slotCount(), SkillFrames.Material.STONE, alpha);
		for (AbilityBindUI ability : bind.abilities.values()) {
			ability.pressed = controlsEnabled && isPressedOrHeld(ability, bind.abilities.size() == 1, InputHandler.getInstance());
			ability.rim = steelRim(ability, false, selectionTint(ability, AbilitySelectionSurface.DIRECT_BIND_ACTIVE, alpha).isPresent(), mc);
		}
		for (int layer = 0; layer < 2; layer++) {
			int slotX = x;
			for (AbilityBindUI ability : bind.abilities.values()) {
				renderSteelRim(guiGraphics, slotX, y, ability.rim, layer == 1, alpha);
				slotX += SLOT_WIDTH;
			}
		}
		for (AbilityBindUI ability : bind.abilities.values()) {
			ItemStack claimingItem = HeldItemButtonClaims.claimingItem(mc.player, claimedButton(ability.key));
			if (!claimingItem.isEmpty()) {
				// the held item takes this button's press: its slot shows the item, not the Stand move
				if (!renderClaimPicture(guiGraphics, mc, ability, claimingItem, x + SkillSprite.ICON_OFFSET, iconY(y, ability), alpha)) {
					GuiItemIcon.render(guiGraphics, null, claimingItem, x + SkillSprite.ICON_OFFSET, iconY(y, ability), alpha);
				}
				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
			}
			else {
				renderSteelIcon(guiGraphics, x, y, ability, false, partialTick, alpha);
				renderOpenerEdge(guiGraphics, x, y, ability, partialTick, alpha);
			}
			renderTemporalHoldBorder(guiGraphics, x, y, ability, partialTick, alpha);
			x += SLOT_WIDTH;
		}
		if (!bind.standItem.isEmpty()) {
			guiGraphics.renderItem(bind.standItem, x + SkillSprite.ICON_OFFSET, y + SkillSprite.ICON_OFFSET);
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
		}
	}

	/** A hotbar's row in the R775 look, as a key's; the chosen slot's gold frame over every other one, what it does over that. */
	private static void renderSteelHotbarRow(GuiGraphics guiGraphics, HotbarUILine hotbar, int x, int y, Minecraft mc,
			float partialTick, int alpha, boolean controlsEnabled) {
		SkillBarArt.row(guiGraphics.pose(), x, y, hotbar.slots.size(), SkillFrames.Material.STONE, alpha);
		for (HotbarSlotUI slot : hotbar.slots) {
			AbilityBindUI ability = slot.sprite;
			if (ability != null) {
				boolean chosen = slot == hotbar.selected;
				ability.pressed = chosen && !hotbar.yieldsUseKey && controlsEnabled
						&& isPressedOrHeld(ability, true, InputHandler.getInstance());
				ability.rim = steelRim(ability, isLocked(slot), chosen && hotbarSelectionTint(ability, alpha).isPresent(), mc);
			}
			slot.extraPressed = slot.extra != null && slot == hotbar.selected && controlsEnabled && hotbar.source != null
					&& InputHandler.getInstance().wasKeyClickedRecently(hotbar.source.useAbilityKey.getKey());
		}
		for (int layer = 0; layer < 2; layer++) {
			int slotX = x;
			for (HotbarSlotUI slot : hotbar.slots) {
				renderSteelRim(guiGraphics, slotX, y, slot.rim(), layer == 1, alpha);
				slotX += SLOT_WIDTH;
			}
		}
		int slotX = x;
		for (HotbarSlotUI slot : hotbar.slots) {
			if (slot.sprite != null) {
				renderSteelIcon(guiGraphics, slotX, y, slot.sprite, isLocked(slot), partialTick, alpha);
			}
			if (slot.extra != null) {
				renderSteelExtraIcon(guiGraphics, slotX, y, mc, slot.extra, slot.extraPressed, alpha);
			}
			slotX += SLOT_WIDTH;
		}
		RunningRims.drawOnOthers(guiGraphics, hotbar, x, y, alpha);
		int chosen = hotbar.selected != null ? hotbar.slots.indexOf(hotbar.selected) : -1;
		if (chosen >= 0) {
			AbilityBindUI ability = hotbar.selected.sprite;
			int chosenX = x + chosen * SLOT_WIDTH;
			if (RunningRims.replacesChosen(ability)) {
				RunningRims.draw(guiGraphics, chosenX, y, ability, true, alpha);
				renderOverChosen(guiGraphics, chosenX, y, ability.rim, alpha);
			}
			else {
				renderChosen(guiGraphics, chosenX, y, hotbar.selected.rim(), controlsEnabled && hotbar.highlight,
						yieldedSelectionTint(hotbar, alpha), alpha);
			}
		}
		for (HotbarSlotUI slot : hotbar.slots) {
			if (slot.sprite != null) {
				renderOpenerEdge(guiGraphics, x, y, slot.sprite, partialTick, alpha);
				renderTemporalHoldBorder(guiGraphics, x, y, slot.sprite, partialTick, alpha);
			}
			if (slot.extra != null) {
				renderExtraTimeLeft(guiGraphics, x, y, slot.extra, alpha);
			}
			if (isLocked(slot)) {
				SkillBarArt.padlock(guiGraphics.pose(), x, y, alpha);
			}
			x += SLOT_WIDTH;
		}
	}

	/** An add-on's row in the R775 look. */
	private static void renderSteelExtraRow(GuiGraphics guiGraphics, ExtraRowUI row, int x, int y, Minecraft mc, int alpha,
			boolean controlsEnabled) {
		List<SkillBarExtraRow.Slot> slots = row.active.row().slots();
		SkillBarArt.row(guiGraphics.pose(), x, y, slots.size(), SkillFrames.Material.STONE, alpha);
		for (int layer = 0; layer < 2; layer++) {
			for (int i = 0; i < slots.size(); i++) {
				renderSteelRim(guiGraphics, x + i * SLOT_WIDTH, y, SkillBarFrames.extraRim(slots.get(i), false), layer == 1, alpha);
			}
		}
		for (int i = 0; i < slots.size(); i++) {
			renderSteelExtraIcon(guiGraphics, x + i * SLOT_WIDTH, y, mc, slots.get(i), false, alpha);
		}
		if (row.selected >= 0 && row.selected < slots.size()) {
			renderChosen(guiGraphics, x + row.selected * SLOT_WIDTH, y, null, controlsEnabled && row.highlight,
					row.focused ? alpha : ARGB32.multiply(alpha, OTHER_ROW_SELECTION_TINT), alpha);
		}
		for (int i = 0; i < slots.size(); i++) {
			renderExtraTimeLeft(guiGraphics, x + i * SLOT_WIDTH, y, slots.get(i), alpha);
		}
	}

	/** The icon of an add-on's slot in the R775 look, as the bar's own: a pixel lower while pressed, the rows that still cool grey. */
	private static void renderSteelExtraIcon(GuiGraphics guiGraphics, int x, int y, Minecraft mc, SkillBarExtraRow.Slot slot,
			boolean pressed, int alpha) {
		int iconX = x + SkillSprite.ICON_OFFSET;
		int iconY = y + SkillSprite.ICON_OFFSET + (pressed ? SkillSprite.PRESSED_DROP : 0);
		int tint = SkillBarFrames.extraSlotUsable(slot) ? alpha : ARGB32.multiply(alpha, UNUSABLE_ICON_TINT);
		CoolingIcon.draw(guiGraphics, iconX, iconY, slot.cooldown(), () -> BlitFloat.blit(guiGraphics.pose(), mc, slot.icon(),
				iconX, iconY, SkillSprite.ICON_SIZE, SkillSprite.ICON_SIZE, 0, tint));
	}

	/** What is left of the time of an add-on's slot that goes on, in its lower edge and over the chosen frame's. */
	private static void renderExtraTimeLeft(GuiGraphics guiGraphics, int x, int y, SkillBarExtraRow.Slot slot, int alpha) {
		if (slot.timeLeft() > 0) {
			SkillBarArt.timeEdge(guiGraphics.pose(), x, y, slot.timeLeft(), alpha);
		}
	}

	/** Shown but not selectable: a locked ability ("Show locked abilities"). An add-on's slot past the number keys is not. */
	private static boolean isLocked(HotbarSlotUI slot) {
		return slot.extra == null && slot.numberKey < 0;
	}

	/** The rim of a slot in the R775 look, by what it is doing; null at rest, when the row's own frame is all there is. */
	@Nullable
	private static SkillSprite steelRim(AbilityBindUI ability, boolean locked, boolean active, Minecraft mc) {
		boolean heldReadyToFire = slotHeldReadyToFire(ability, mc);
		return SkillBarFrames.rim(locked, heldReadyToFire, ability.pressed, !heldReadyToFire && runsWithStandRecalled(ability, mc),
				active || ability.timeLeft > 0, slotUsable(ability), SkillBarFrames.heldLit(Util.getMillis()));
	}

	private static void renderSteelRim(GuiGraphics guiGraphics, int x, int y, @Nullable SkillSprite rim, boolean over, int alpha) {
		if (rim != null && SkillBarFrames.liesOver(rim) == over) {
			SkillBarArt.draw(guiGraphics.pose(), rim, x, y, alpha);
		}
	}

	/** A slot's icon in the R775 look: a pixel lower while pressed, the rows its cooldown still holds back grey. */
	private static void renderSteelIcon(GuiGraphics guiGraphics, int x, int y, AbilityBindUI abilityUi, boolean locked,
			float partialTick, int alpha) {
		Ability ability = abilityUi.ability.ability;
		Power<?> power = ClientPowerCache.getPower(ability.abilityId);
		int tint = locked ? ARGB32.multiply(alpha, LOCKED_ICON_TINT) : slotColor(alpha, abilityUi);
		int iconX = x + SkillSprite.ICON_OFFSET;
		int iconY = iconY(y, abilityUi);
		CoolingIcon.draw(guiGraphics, iconX, iconY, cooldownRatio(ability, power, partialTick),
				() -> ability.renderAbilityIcon(power, guiGraphics, abilityUi.sprite, iconX, iconY, tint));
		if (showsReturnArrow(abilityUi.temporal)) {
			SkillBarArt.returnOutline(guiGraphics.pose(), iconX, iconY, tint);
		}
		// item icons end with blending off
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
	}

	/** Whether the slot shows a ready Temporary Cancel, the icon with the white arrow. One icon for both its states has none. */
	private static boolean showsReturnArrow(@Nullable TemporalSuspensionClientState.Slot temporal) {
		return temporal != null && temporal.spriteId().equals(temporal.icons().temporaryCancel())
				&& !temporal.icons().temporaryCancel().equals(temporal.icons().temporaryCancelLocked());
	}

	private static int iconY(int y, AbilityBindUI ability) {
		return y + SkillSprite.ICON_OFFSET + (ability.pressed ? SkillSprite.PRESSED_DROP : 0);
	}

	/** How far a locked Temporary Cancel's opener is, in its slot's lower edge. A cooldown is the icon's alone (owner 12-22). */
	private static void renderOpenerEdge(GuiGraphics guiGraphics, int x, int y, AbilityBindUI abilityUi, float partialTick, int alpha) {
		float opened = openerShare(abilityUi, partialTick);
		if (opened >= 0) {
			SkillBarArt.openerEdge(guiGraphics.pose(), x, y, 1 - opened, alpha);
		}
	}

	/**
	 * The gold frame of the chosen slot, sunk with its key, and over it what else the slot does, which the frame hides
	 * ({@code rim}). While the bar selects, the gold goes down and up in steps.
	 */
	private static void renderChosen(GuiGraphics guiGraphics, int x, int y, @Nullable SkillSprite rim, boolean selecting, int tint,
			int alpha) {
		int light = selecting ? SkillBarFrames.chosenPulse(InputHandler.getInstance().getHotbarsSelectionTime()) : BlitFloat.NO_TINT;
		SkillBarArt.chosen(guiGraphics.pose(), x, y, rim == SkillSprite.PRESSED, ARGB32.multiply(tint, light));
		renderOverChosen(guiGraphics, x, y, rim, alpha);
	}

	private static void renderOverChosen(GuiGraphics guiGraphics, int x, int y, @Nullable SkillSprite rim, int alpha) {
		SkillSprite over = SkillBarFrames.overChosen(rim);
		if (over != null) {
			SkillBarArt.overChosen(guiGraphics.pose(), x, y, over, alpha);
		}
	}

	/**
	 * The classic look's green, the official port's green sheet (DrawHotbar), for 1.16's cues: a slot held ready to fire,
	 * and a selection a policy tints green (greenSelection); the sheet's green is drawn untinted.
	 */
	static boolean classicGreen(boolean heldReadyToFire, int selectionTint, int alpha) {
		return heldReadyToFire || selectionTint == ARGB32.multiply(alpha, GREEN_SELECTION);
	}

	/** A key's classic row, cut per slot: a slot green as its selection would be (classicGreen) from the green sheet. */
	private static void renderClassicBindRow(GuiGraphics guiGraphics, BindUI bind, int x, int y, Minecraft mc, int alpha) {
		boolean[] green = new boolean[bind.slotCount()];
		int slot = 0;
		for (AbilityBindUI ability : bind.abilities.values()) {
			green[slot++] = classicGreen(slotHeldReadyToFire(ability, mc), bindSelectionTint(ability, alpha), alpha);
		}
		ClassicHotbar.drawRow(guiGraphics.pose(), x, y, green.length, green, alpha);
	}

	/** A hotbar's classic row, cut per slot: a held-ready slot, and the selected one under a green selection, green. */
	private static void renderClassicHotbarRow(GuiGraphics guiGraphics, HotbarUILine hotbar, int x, int y, Minecraft mc, int alpha) {
		boolean[] green = new boolean[hotbar.slots.size()];
		for (int slot = 0; slot < green.length; slot++) {
			AbilityBindUI sprite = hotbar.slots.get(slot).sprite;
			green[slot] = sprite != null && classicGreen(slotHeldReadyToFire(sprite, mc),
					hotbar.slots.get(slot) == hotbar.selected ? hotbarSelectionTint(sprite, alpha).orElse(alpha) : alpha, alpha);
		}
		ClassicHotbar.drawRow(guiGraphics.pose(), x, y, green.length, green, alpha);
		RunningRims.drawOnOthers(guiGraphics, hotbar, x, y, alpha);
	}

	/** The tint a policy gives a key's slot while its bind is active, else the bar's alpha. */
	private static int bindSelectionTint(AbilityBindUI abilityUi, int alpha) {
		return selectionTint(abilityUi, AbilitySelectionSurface.DIRECT_BIND_ACTIVE, alpha).orElse(alpha);
	}

	/** The tint an add-on gives the bar's selected ability, if any (AbilitySelectionVisualPolicies). */
	private static OptionalInt hotbarSelectionTint(AbilityBindUI abilityUi, int alpha) {
		return selectionTint(abilityUi, AbilitySelectionSurface.HOTBAR_SELECTED, alpha);
	}

	private static OptionalInt selectionTint(AbilityBindUI abilityUi, AbilitySelectionSurface surface, int alpha) {
		Ability ability = abilityUi.ability.ability;
		return AbilitySelectionVisualPolicies.selectionTintOverride(ability, ClientPowerCache.getPower(ability.abilityId),
				drawnCondition(abilityUi.ability), surface, alpha);
	}

	/**
	 * Whether a slot of the R775 look is drawn usable: its skill's time runs, or it can be used ({@link #drawnUsable}) and its
	 * press is not given to a held item.
	 */
	static boolean slotUsable(AbilityBindUI abilityUi) {
		return abilityUi.timeLeft > 0 || !abilityUi.givenToItem && drawnUsable(abilityUi.ability);
	}

	/**
	 * Whether the R775 look draws the ability as one that can be used: a queued press is only a little dimmed, and a cooldown
	 * that alone refuses it shows in the icon's grey rows.
	 */
	public static boolean drawnUsable(AbilityConditionCheck ability) {
		ConditionCheck drawn = drawnCondition(ability);
		return drawn.isPositive() || drawn == ConditionCheck.NEGATIVE_QUEUED || drawn.isCooldownOnly();
	}

	// only a Stand-power ability, only with no Stand out: with the Stand out its own slot drawing tells the state
	static boolean showsRunningWithStandRecalled(boolean standOut, boolean standPowerAbility, BooleanSupplier runs) {
		return !standOut && standPowerAbility && runs.getAsBoolean();
	}

	public static void renderAbility(GuiGraphics guiGraphics, float x, float y, AbilityBindUI abilityUi, Minecraft mc, float partialTick, int alpha) {
		AbilityConditionCheck abilityCheck = abilityUi.ability;
		Ability ability = abilityCheck.ability;
		Power<?> power = ClientPowerCache.getPower(ability.abilityId);
		ability.renderAbilityIcon(power, guiGraphics, abilityUi.sprite,
				x + 3, y + 3, slotColor(alpha, abilityUi));
		renderAbilityCooldownOverlay(guiGraphics, x, y, ability, power, partialTick);
		renderTemporalProgress(guiGraphics, x, y, abilityUi, partialTick, alpha);
		// item icons and the cooldown fill end with blending off; the next tinted icon and the selection frame need it
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
	}

	private static void renderAbilityCooldownOverlay(GuiGraphics guiGraphics, float x, float y, Ability ability, Power<?> power, float partialTick) {
		renderCooldownFill(guiGraphics, x, y, cooldownRatio(ability, power, partialTick));
	}

	/** The share of the ability's cooldown still to run for its power, 0 when none runs. */
	public static float cooldownRatio(Ability ability, @Nullable Power<?> power, float partialTick) {
		if (power instanceof StandPower standPower) {
			return standPower.getAbilityCooldownRatio(ability.name(), partialTick);
		}
		if (power instanceof PlayerPower playerPower
				&& playerPower.getDataForAbility(ability)
						instanceof PlayerPowerData playerPowerData) {
			return playerPowerData.getAbilityCooldownRatio(ability.name(), playerPower.getCooldownPartialTick(partialTick));
		}
		return 0.0F;
	}

	/**
	 * A cooldown still to run, over an icon that is drawn already, at its slot's corner: in the R775 look the rows that wait
	 * dark, in the classic look the official port's white fill. An icon that draws a cooldown of its own shows it as the
	 * skill bar does with {@link #renderCoolingIcon}.
	 */
	public static void renderCooldownFill(GuiGraphics guiGraphics, float x, float y, float ratio) {
		if (!UiLook.classic()) {
			int rows = CoolingIcon.rows(ratio);
			if (rows > 0) {
				ClassicHotbar.fillRect(guiGraphics, x + SkillSprite.ICON_OFFSET, y + SkillSprite.ICON_OFFSET, SkillSprite.ICON_SIZE, rows,
						WAITING_ROWS_VEIL);
			}
			return;
		}
		renderClassicCooldownFill(guiGraphics, x, y, ratio);
	}

	/**
	 * An ability's icon with a cooldown that is not the ability's own, as the skill bar shows one: in the R775 look the rows
	 * that still wait grey, in the classic look the white fill over the icon. Client only.
	 *
	 * @param iconX the icon's own corner, GUI units
	 * @param ratio the share of the cooldown still to run, 0 for none
	 * @param icon  draws the icon there; it may run twice
	 */
	public static void renderCoolingIcon(GuiGraphics guiGraphics, float iconX, float iconY, float ratio, Runnable icon) {
		if (!UiLook.classic()) {
			CoolingIcon.draw(guiGraphics, iconX, iconY, ratio, icon);
			return;
		}
		icon.run();
		renderClassicCooldownFill(guiGraphics, iconX - SkillSprite.ICON_OFFSET, iconY - SkillSprite.ICON_OFFSET, ratio);
	}

	/** The official port's cooldown fill (ClassicHotbar): the classic look's, and in either look a Stand skin's own wheel's. */
	public static void renderClassicCooldownFill(GuiGraphics guiGraphics, float x, float y, float ratio) {
		ClassicHotbar.drawCooldown(guiGraphics, x, y, ratio);
	}
	
	/**
	 * R773 TS-SUSPEND: while the opener plays, the locked Temporary Cancel fills from the bottom as it does (in the R775 look
	 * its slot's lower edge does, renderOpenerEdge). Timing is the server's snapshot; the client only eases it between snapshots.
	 */
	private static void renderTemporalProgress(GuiGraphics guiGraphics, float x, float y, AbilityBindUI abilityUi,
			float partialTick, int alpha) {
		int iconX = Mth.floor(x + 3.0F);
		int iconY = Mth.floor(y + 3.0F);
		int height = Math.round(16.0F * openerShare(abilityUi, partialTick));
		if (height > 0) {
			guiGraphics.fill(iconX, iconY + 16 - height, iconX + 16, iconY + 16, ARGB32.multiply(TEMPORAL_OPENER_FILL, alpha));
		}
	}

	/** How far the opener is that a Temporary Cancel in this slot still waits for, 0 to 1; -1 for none. */
	private static float openerShare(AbilityBindUI abilityUi, float partialTick) {
		TemporalSuspensionClientState.Slot temporal = abilityUi.temporal;
		if (temporal == null || !temporal.snapshot().isOpeningLocked(temporal.action())) {
			return -1;
		}
		return TemporalSlotProgress.openerShare(temporal.openingProgress(partialTick), temporal.snapshot().openerTotalTicks());
	}

	/**
	 * While a suspension holds, a gold border drains clockwise from the top middle as the hold runs out. Drawn after the
	 * selection frame: the slot of a running session is the selected one, whose frame would hide it.
	 */
	public static void renderTemporalHoldBorder(GuiGraphics guiGraphics, float x, float y, AbilityBindUI abilityUi,
			float partialTick, int alpha) {
		TemporalSuspensionClientState.Slot temporal = abilityUi.temporal;
		if (temporal == null || temporal.snapshot().phase() != TemporalSuspension.Phase.SUSPENDED) {
			return;
		}
		float share = TemporalSlotProgress.holdShare(temporal.holdRemaining(partialTick), temporal.snapshot().holdWindowTotalTicks());
		int color = ARGB32.multiply(TEMPORAL_HOLD_BORDER, alpha);
		for (int[] part : TemporalSlotProgress.drainBorder(share, Mth.floor(x + 1.0F), Mth.floor(y + 1.0F), 20, 2)) {
			guiGraphics.fill(part[0], part[1], part[2], part[3], color);
		}
	}

	static final WindupIndicator windupIndicator = new WindupIndicator();
	public static void renderWindupIndicator(GuiGraphics guiGraphics, float x, float y, float value, float maxValue, Minecraft mc, int color) {
		if (maxValue > 0) {
			float ratio;
			if (value < 0) {
				ratio = 0;
				color = FastColor.ARGB32.multiply(color, 0xC0FFFFFF);
			}
			else {
				ratio = Mth.clamp(value / maxValue, 0, 1);
			}

			BlitFloat.blit(guiGraphics.pose(), mc, WINDUP_RADIAL.file,
					x, y, WINDUP_RADIAL.width, WINDUP_RADIAL.height, 10,
					0, 0, WINDUP_RADIAL.width, WINDUP_RADIAL.height, 256, 256, color);
			BlitFloat.blitRadial(guiGraphics.pose(), mc, WINDUP_RADIAL.file,
					x, y, WINDUP_RADIAL.width, WINDUP_RADIAL.height, 10,
					234, 234, WINDUP_RADIAL.width, WINDUP_RADIAL.height, 256, 256,
					0, ratio, color);
		}
	}
	
	public static final GuiIcon WINDUP_RADIAL = new GuiIcon(JojoMod.resLoc("textures/gui/radial_indicator.png"), 13, 13);
	public static final GuiIcon WINDUP_EMPTY = new GuiIcon(JojoMod.resLoc("textures/gui/windup_empty.png"), 13, 13);
	public static final GuiIcon WINDUP_FULL = new GuiIcon(JojoMod.resLoc("textures/gui/windup_full.png"), 13, 13);




	/** An action that cannot be used in the R775 look: at 1.16's half alpha, a third as bright (1.16: a fifth). */
	public static final int UNUSABLE_ICON_TINT = 0x80555555;
	/** Over the rows of a drawn icon that still wait, as dark as {@link CoolingIcon#DARK} leaves them. */
	private static final int WAITING_ROWS_VEIL = 0x8C101218;
	/** The R775 look's icon of what the player has not unlocked. */
	public static final int LOCKED_ICON_TINT = 0x90606060;
	/** The official port's abilityColor: an action that cannot be used at brightness 0x60, opaque; the classic look's. */
	public static final int CLASSIC_UNUSABLE_ICON_TINT = 0xFF606060;
	/** 1.16 ActionsOverlayGui: brightness 0.75 and alpha 0.75 for a queued action (NEGATIVE_QUEUEABLE). */
	public static final int QUEUED_ICON_TINT = 0xBFBFBFBF;

	/** The tint of an icon that cannot be used, in the look shown. */
	public static int unusableIconTint() {
		return unusableIconTint(UiLook.classic());
	}

	public static int unusableIconTint(boolean classic) {
		return classic ? CLASSIC_UNUSABLE_ICON_TINT : UNUSABLE_ICON_TINT;
	}

	/**
	 * A slot's icon tint: plain for as long as its skill's time runs, whatever else its user does; as an unusable slot's when its
	 * press goes to a held item; else by its ability's condition.
	 */
	static int slotColor(int alpha, AbilityBindUI abilityUi) {
		return slotColor(alpha, abilityUi, UiLook.classic());
	}

	static int slotColor(int alpha, AbilityBindUI abilityUi, boolean classic) {
		if (abilityUi.timeLeft > 0) return alpha;
		return abilityUi.givenToItem ? ARGB32.multiply(alpha, unusableIconTint(classic)) : abilityColor(alpha, abilityUi.ability, classic);
	}

	public static int abilityColor(int color, AbilityConditionCheck ability) {
		return abilityColor(color, ability, UiLook.classic());
	}

	public static int abilityColor(int color, AbilityConditionCheck ability, boolean classic) {
		ConditionCheck drawn = drawnCondition(ability);
		if (drawn == ConditionCheck.NEGATIVE_QUEUED) {
			color = ARGB32.multiply(color, QUEUED_ICON_TINT);
		}
		// the R775 look tells a cooldown by the rows that still wait; what is ready again has its full colour
		else if (!drawn.isPositive() && (classic || !drawn.isCooldownOnly())) {
			color = ARGB32.multiply(color, unusableIconTint(classic));
		}
		return color;
	}

	/**
	 * The condition a slot is drawn by for the client's player ({@link AbilityConditionCheck#drawnCondition}), as 1.16's
	 * renderActionIcon drew it from checkRequirements.
	 */
	public static ConditionCheck drawnCondition(AbilityConditionCheck ability) {
		// no game instance when the colour rule runs on its own (UnusableAbilityIconTintSmokeTest)
		Minecraft mc = Minecraft.getInstance();
		return ability.drawnCondition(mc != null ? mc.player : null);
	}

	public static final Component NOT_BOUND = Component.translatable("key.keyboard.unknown");
	
	public static Component getKeyName(@Nullable ClientKey key, Component keyName, KeyModifier modifier) {
		return getKeyName(key, keyName, modifier, false);
	}

	private static Component getKeyName(@Nullable ClientKey key, Component keyName, KeyModifier modifier, boolean shortenVariationName) {
		if (key == null) {
			return NOT_BOUND;
		}
		if (modifier == VariationKey.modifier()) {
			Component variationName = VariationKey.displayName();
			if (shortenVariationName) {
				variationName = getModifierName(modifier);
			}
			return Component.empty().append(variationName).append(" + ").append(keyName);
		}
		return modifier != null ? modifier.getCombinedName(key.getVanillaKey(), () -> keyName) : keyName;
	}
	
	public static Component getKeyName(@Nullable ClientKey key, KeyModifier modifier) {
		return getKeyName(key, getKeyName(key), modifier, true);
	}

	/** A route's key: Variation by its own key's name, a physical chord by its modifier's, also when Variation borrows it. */
	public static Component getKeyName(@Nullable ClientKey key, Component keyName, InputModifier modifier) {
		return getKeyName(key, keyName, modifier, false);
	}

	public static Component getKeyName(@Nullable ClientKey key, InputModifier modifier) {
		return getKeyName(key, getKeyName(key), modifier, true);
	}

	private static Component getKeyName(@Nullable ClientKey key, Component keyName, InputModifier modifier,
			boolean shortenVariationName) {
		if (key == null) {
			return NOT_BOUND;
		}
		if (modifier == InputModifier.VARIATION) {
			Component variationName = shortenVariationName ? getModifierName(modifier) : VariationKey.displayName();
			return Component.empty().append(variationName).append(" + ").append(keyName);
		}
		return modifier.physical().getCombinedName(key.getVanillaKey(), () -> keyName);
	}

	@Nullable
	public static Component getModifierName(InputModifier modifier) {
		if (modifier == InputModifier.VARIATION) {
			return VariationKey.isBorrowing() ? ShortenText.shortenIfAble(VariationKey.displayName())
					: physicalModifierName(VariationKey.modifier());
		}
		return physicalModifierName(modifier.physical());
	}

	public static Component getKeyName(ClientKey key) {
		// an unbound use key (ClientInputBind.getKey) reaches here from the nullable overloads
		if (key == null) return NOT_BOUND;
		if (key == InputHandler.LMB) {
			return Component.literal(Character.toString(IconSymbols.LMB_CLICK_LARGE));
		}
		else if (key == InputHandler.RMB) {
			return Component.literal(Character.toString(IconSymbols.RMB_CLICK_LARGE));
		}
		else if (key == InputHandler.MMB) {
			return Component.literal(Character.toString(IconSymbols.MMB_CLICK_LARGE));
		}
		else {
			return ShortenText.shortenIfAble(key.keyName());
		}
	}
	
	public static final Component CONTROL = Component.translatable("neoforge.controlsgui.control.noplus");
	public static final Component CONTROL_MAC = Component.translatable("neoforge.controlsgui.control.mac.noplus");
	public static final Component SHIFT = Component.translatable("neoforge.controlsgui.shift.noplus");
	public static final Component ALT = Component.translatable("neoforge.controlsgui.alt.noplus");
	
	@Nullable
	public static Component getModifierName(KeyModifier modifier) {
		if (modifier == null) return null;
		if (modifier == VariationKey.modifier() && VariationKey.isBorrowing()) return ShortenText.shortenIfAble(VariationKey.displayName());
		return physicalModifierName(modifier);
	}

	@Nullable
	private static Component physicalModifierName(KeyModifier modifier) {
		return switch (modifier) {
			case CONTROL -> Minecraft.ON_OSX ? CONTROL_MAC : CONTROL;
			case SHIFT -> SHIFT;
			case ALT -> ALT;
			case NONE -> null;
		};
	}
	
	
	public static final String CONTROL_NOSPACE = "neoforge.controlsgui.control.nospace";
	public static final String CONTROL_MAC_NOSPACE = "neoforge.controlsgui.control.mac.nospace";
	public static final String SHIFT_NOSPACE = "neoforge.controlsgui.shift.nospace";
	public static final String ALT_NOSPACE = "neoforge.controlsgui.alt.nospace";
	
	public static Component getKeybindNoSpaceAtModifierPlus(KeyMapping keybind) {
		KeyModifier modifier = keybind.getKeyModifier();
		if (modifier == null || modifier == KeyModifier.NONE) {
			return Component.keybind(keybind.getName());
		}
		else {
			String key = switch (modifier) {
				case CONTROL -> Minecraft.ON_OSX ? CONTROL_MAC_NOSPACE : CONTROL_NOSPACE;
				case SHIFT -> SHIFT_NOSPACE;
				case ALT -> ALT_NOSPACE;
				default -> null;
			};
			return Component.translatable(key, keybind.getKey().getDisplayName());
		}
	}

}
