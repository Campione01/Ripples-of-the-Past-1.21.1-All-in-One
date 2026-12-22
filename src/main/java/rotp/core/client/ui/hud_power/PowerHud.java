package rotp.core.client.ui.hud_power;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.api.stand.ZeroingSpectatorAccess;
import rotp.core.client.ClientGlobals;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.ClientProxy;
import rotp.core.client.ClientTickHandler;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.LeapChoice;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudLayoutPreviews;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.hud_power.PowerHudControlsElement.AbilityBindUI;
import rotp.core.client.ui.hud_power.PowerHudControlsElement.BindUI;
import rotp.core.client.ui.hud_power.PowerHudControlsElement.HotbarUILine;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.ui.utils.tooltip.MultiLineScreenTooltip;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.client.util.functions.RGBUtil;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.ResolveHudLayout;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.resolve.ResolveModeEffect;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.PowerType;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.api.leap.LeapAccessPolicies;
import rotp.core.api.leap.LeapSource;
import rotp.core.init.ModStatusEffects;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.pillarman.PillarmanPowerType;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.impl.powers.vampirism.VampirismPowerType;
import rotp.core.impl.powers.zombie.ZombieData;
import rotp.core.impl.powers.zombie.ZombiePowerType;
import rotp.core.compat.v1_21_4.missingmethods.ARGB;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.ChatFormatting;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.util.TriState;

@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public class PowerHud {
	public static AbilityHud abilityHUDInstance;

	public static void triggerHamonNoEnergyFeedback() {
		triggerHamonRedHighlight(4);
	}

	// 1.16 BarsRenderer triggerRedHighlight on the Hamon bar (mask cue uses 4 or 999999 cycles)
	public static void triggerHamonRedHighlight(int cycles) {
		if (abilityHUDInstance != null) {
			abilityHUDInstance.hamonEnergy.triggerNoEnergyFeedback(cycles);
		}
	}

	public static void resetHamonRedHighlight() {
		if (abilityHUDInstance != null) {
			abilityHUDInstance.hamonEnergy.clearNoEnergyFeedback();
		}
	}

	public static void setHamonOutOfBreath(boolean mask) {
		if (abilityHUDInstance != null) {
			abilityHUDInstance.setHamonOutOfBreath(mask);
		}
	}

	public static void tickHamonOutOfBreath() {
		if (abilityHUDInstance != null) {
			abilityHUDInstance.tickOutOfBreathEffect();
		}
	}

	public static void tickHamonNoEnergyFeedback() {
		if (abilityHUDInstance != null) {
			abilityHUDInstance.hamonEnergy.tickFeedback();
			// same unpaused client tick drives the low stamina flash
			abilityHUDInstance.staminaBar.tickDebuffHighlight();
			abilityHUDInstance.tickBarMotion();
		}
	}

	@SubscribeEvent
	public static void addHud(RegisterGuiLayersEvent event) {
		event.registerBelow(VanillaGuiLayers.BOSS_OVERLAY, 
				JojoMod.resLoc("ability_hud"), abilityHUDInstance = new AbilityHud());
	}
	
	
	public static boolean hasElementTooltips(Screen screen) {
		return screen instanceof ChatScreen
				|| /*F3+Esc*/ screen instanceof PauseScreen pause && !pause.showsPauseMenu();
	}
	
	public static boolean canDragElementsOn(Screen screen) {
		return screen instanceof ChatScreen
				|| screen instanceof PauseScreen pause && !pause.showsPauseMenu();
	}
	
	public static boolean isInContainerScreen() {
		return Minecraft.getInstance().screen instanceof AbstractContainerScreen;
	}
	
	@SubscribeEvent
	public static void onContainerMenuRender(ContainerScreenEvent.Render.Foreground event) {
		GuiGraphics graphics = event.getGuiGraphics();
		AbstractContainerScreen<?> screen = event.getContainerScreen();
		graphics.pose().pushPose();
		graphics.pose().translate(-screen.getGuiLeft(), -screen.getGuiTop(), 0.0F);
		abilityHUDInstance.setupRender(TriState.TRUE);
		// the container screen's own pass: its elements see their container state, and pack again with it
		HudLayout.beginPass(HudLayout.Pass.CONTAINER);
		try {
			abilityHUDInstance.renderAbilitiesHUD(graphics, Minecraft.getInstance().getTimer()/*getDeltaTracker()*/);
		}
		finally {
			HudLayout.endPass();
			graphics.pose().popPose();
		}
	}

	/** Before any HUD layer of the frame draws (HudLayoutClient): the ability HUD's state for this frame's main pass. */
	public static void prepareFrame() {
		if (abilityHUDInstance != null) {
			abilityHUDInstance.prepareMainPass();
		}
	}
	
	@SubscribeEvent
	public static void addDraggableToScreen(ScreenEvent.Init.Post event) {	
		Screen screen = event.getScreen();
		if (canDragElementsOn(screen)) {
			for (HudElement element : abilityHUDInstance.elements.values()) {
				event.addListener(element);
			}
		}
	}
	
	public static boolean canHaveHudOpen() {
		Player player = Minecraft.getInstance().player;
		return player != null && (!player.isSpectator() || ZeroingSpectatorAccess.canShow(StandPower.get(player)));
	}
	
	
	public static class AbilityHud implements LayeredDraw.Layer {
		private static final int OUT_OF_BREATH_SPRITE_TICKS = 15;
		private static final ResourceLocation ADDITIONAL_UI = JojoMod.resLoc("textures/gui/additional.png");
		private static final ResourceLocation VIGNETTE_LOCATION = JojoMod.resLoc("textures/vignette.png");
		// in the order they were added: the order they draw in
		public Map<String, HudElement> elements = new LinkedHashMap<>();
		private final WindupIndicator activeActionWindup = new WindupIndicator();
		private boolean outOfBreath;
		private boolean outOfBreathMaskSprite;
		private int outOfBreathSpriteTicks;
		private float prevAir;
		private float vignetteBeforeFadeAway = -1.0F;
		// whether each element shows in this pass, asked once: shouldRender may move an element's own animation on
		private final Map<HudElement, Boolean> shownThisPass = new IdentityHashMap<>();
		private long shownFrame = -1;
		private HudLayout.Pass shownPass;
		// unpaused client ticks, for the bars' resolve sheen
		private int barTicks;
		// the elements below are made at the R775 look's places
		private UiLook placedLook = UiLook.NEW;

		/** Adds an element, and registers it with the HUD layout, which makes it movable in the layout editor. */
		public <T extends HudElement> T addElement(T element) {
			element.hud = this;
			elements.put(element.name, element);
			HudLayout.register(element.buildLayoutSpec());
			return element;
		}

		/** Whether the element draws in this pass: the HUD's own gate and the element's shouldRender, asked once a pass. */
		public boolean isElementShown(HudElement element) {
			long frame = HudLayout.frameNumber();
			HudLayout.Pass pass = HudLayout.pass();
			if (frame != shownFrame || pass != shownPass) {
				shownThisPass.clear();
				shownFrame = frame;
				shownPass = pass;
			}
			Boolean shown = shownThisPass.get(element);
			if (shown == null) {
				shown = gate(element);
				shownThisPass.put(element, shown);
			}
			return shown;
		}

		private boolean gate(HudElement element) {
			Minecraft mc = Minecraft.getInstance();
			if (mc.player == null || mc.options.hideGui) {
				return false;
			}
			if (mc.player.isSpectator() && (!canHaveHudOpen() || element != controls)) {
				return false;
			}
			return element.shouldRender();
		}

		/** The main pass's state: no container menu (or one, which draws the skill bar itself), and the mouse for tooltips. */
		void prepareMainPass() {
			applyLook(UiLook.current());
			Minecraft mc = Minecraft.getInstance();
			int mouseX = -1;
			int mouseY = -1;
			boolean isContainer = mc.screen instanceof AbstractContainerScreen;
			if (!isContainer && mc.screen != null && hasElementTooltips(mc.screen)) {
				mouseX = (int)(mc.mouseHandler.xpos()
						* (double)mc.getWindow().getGuiScaledWidth()
						/ (double)mc.getWindow().getScreenWidth());
				mouseY = (int)(mc.mouseHandler.ypos()
						* (double)mc.getWindow().getGuiScaledHeight()
						/ (double)mc.getWindow().getScreenHeight());
			}
			setupRender(isContainer ? TriState.FALSE : TriState.DEFAULT, mouseX, mouseY);
			if (placedLook == UiLook.CLASSIC) {
				placeClassicRows();
			}
		}

		
		public TriState forContainerMenu = TriState.DEFAULT;
		private int mouseX;
		private int mouseY;
		
		public void setupRender(TriState forContainerMenu) {
			setupRender(forContainerMenu, -1, -1);
		}
		
		public void setupRender(TriState forContainerMenu, int mouseX, int mouseY) {
			this.forContainerMenu = forContainerMenu;
			this.mouseX = mouseX;
			this.mouseY = mouseY;
		}

	
		public PowerHudControlsElement controls = 	addElement(new PowerHudControlsElement("controls",
				CoreHudLayout.SKILL_BAR_X, CoreHudLayout.SKILL_BAR_Y, -1, -1));
		public PowerIcon powerIcon = 			addElement(new PowerIcon("powerIcon", 11, 12, 16, 16));
		public Resolve resolveBar = 			addElement(new Resolve("resolve_bar", 31, 12, 32, 16));
		public Stamina staminaBar = 			addElement(new Stamina("stamina_bar",
				CoreHudLayout.BAR_X, CoreHudLayout.STAMINA_Y, SteelBars.LENGTH + 8, SteelBars.WIDTH));
		public StaminaMiniBar staminaMiniBar = 	addElement(new StaminaMiniBar("stamina_mini_bar",
				CoreHudLayout.BAR_X + 8, CoreHudLayout.STAMINA_Y));
		public HamonEnergy hamonEnergy = 		addElement(new HamonEnergy("energy_hamon",
				CoreHudLayout.BAR_X, CoreHudLayout.ENERGY_Y, SteelBars.LENGTH + 8, SteelBars.WIDTH));
		public VampireEnergy vampireEnergy = 	addElement(new VampireEnergy("energy_vampire",
				CoreHudLayout.BAR_X, CoreHudLayout.ENERGY_Y, SteelBars.LENGTH + 8, SteelBars.WIDTH));
		public ZombieEnergy zombieEnergy = 		addElement(new ZombieEnergy("energy_zombie",
				CoreHudLayout.BAR_X, CoreHudLayout.ENERGY_Y, SteelBars.LENGTH + 8, SteelBars.WIDTH));
		public PillarmanEnergy pillarmanEnergy = addElement(new PillarmanEnergy("energy_pillarman",
				CoreHudLayout.BAR_X, CoreHudLayout.ENERGY_Y, SteelBars.LENGTH + 8, SteelBars.WIDTH));
		// right of the stamina bar and its number
		public StandRange standRange = 			addElement(new StandRange("stand_range",
				CoreHudLayout.RIGHT_COLUMN_X, CoreHudLayout.STAMINA_Y, -1, -1));
		public Finisher finisherBar = 			addElement(new Finisher("stand_finisher",
				HudElement.SnappingH.CENTER, HudElement.SnappingV.CENTER, -16, -16, 32, 32));
		public Leap leapIcon = 					addElement(new Leap("leap", Leap.SIZE, Leap.SIZE));
		// R775 look: right of the stamina bar's number; classic: under the skill bar (placeClassicRows)
		public StandTogglesHud standToggles =	addElement(new StandTogglesHud("stand_toggles",
				CoreHudLayout.RIGHT_COLUMN_X, CoreHudLayout.standToggles(1).y()));

		public AbilityHud() {
			registerSharedSpecs();
		}

		/**
		 * The stamina bar and its mini bar are one element of the layout, as are the four energy bars: only one of each
		 * shows at a time, in the same place.
		 */
		private void registerSharedSpecs() {
			HudLayout.register(CoreHudLayout.template(CoreHudLayout.STAMINA)
					.box(frame -> isElementShown(staminaMiniBar) && !isElementShown(staminaBar)
							? staminaMiniBar.occupiedBox() : staminaBar.occupiedBox())
					.reserved(frame -> isElementShown(staminaMiniBar) && !isElementShown(staminaBar)
							? staminaMiniBar.occupiedBox() : staminaBar.reservedBox())
					.compact(frame -> isElementShown(staminaMiniBar) && !isElementShown(staminaBar)
							? null : staminaBar.compactBox())
					.visible(() -> isElementShown(staminaBar) || isElementShown(staminaMiniBar))
					.relevant(CoreHudSpecs::hasStand)
					.preview((graphics, frame, box) -> staminaBar.renderPreview(graphics, Minecraft.getInstance().getTimer()))
					.build());
			HudLayout.register(CoreHudLayout.template(CoreHudLayout.POWER_ENERGY)
					.box(frame -> energyBar().occupiedBox())
					.visible(() -> isElementShown(energyBar()))
					.relevant(() -> CoreHudSpecs.energyPower() != null)
					.preview((graphics, frame, box) -> energyBar().renderPreview(graphics, Minecraft.getInstance().getTimer()))
					.build());
		}

		/**
		 * Puts the bars, the column right of them and the skill bar where the look has them, when the player switches
		 * looks: the classic look has the official port's places (CoreHudLayout's CLASSIC_* set), the R775 look its own.
		 */
		void applyLook(UiLook look) {
			if (look == placedLook) {
				return;
			}
			placedLook = look;
			boolean classic = look == UiLook.CLASSIC;
			int barWidth = CoreHudLayout.barLength(classic) + 8;
			int barHeight = classic ? Bars.HORIZONTAL_WIDTH : SteelBars.WIDTH;
			place(staminaBar, CoreHudLayout.BAR_X, CoreHudLayout.STAMINA_Y, barWidth, barHeight);
			for (HudElement energy : List.of(hamonEnergy, vampireEnergy, zombieEnergy, pillarmanEnergy)) {
				place(energy, CoreHudLayout.BAR_X, CoreHudLayout.energyY(classic), barWidth, barHeight);
			}
			place(standRange, CoreHudLayout.rightColumnX(classic), CoreHudLayout.STAMINA_Y, standRange.getWidth(), standRange.getHeight());
			HudBox toggles = CoreHudLayout.standToggles(1, classic);
			place(standToggles, toggles.x(), toggles.y(), standToggles.getWidth(), standToggles.getHeight());
			place(controls, CoreHudLayout.SKILL_BAR_X, CoreHudLayout.skillBarY(classic), controls.getWidth(), controls.getHeight());
		}

		/**
		 * The classic places that follow what shows this frame: the energy bar on the stamina bar's row, or under it while
		 * that shows too; the toggles under the skill bar, or at (4, 4) without it, as the official port's.
		 */
		private void placeClassicRows() {
			int energyY = CoreHudLayout.classicEnergyY(gate(staminaBar) || gate(staminaMiniBar));
			for (HudElement energy : List.of(hamonEnergy, vampireEnergy, zombieEnergy, pillarmanEnergy)) {
				place(energy, CoreHudLayout.BAR_X, energyY, energy.getWidth(), energy.getHeight());
			}
			int skillBarBottom = gate(controls) ? controls.occupiedBox().bottom() : -1;
			HudBox toggles = CoreHudLayout.classicStandToggles(1, skillBarBottom);
			place(standToggles, toggles.x(), toggles.y(), standToggles.getWidth(), standToggles.getHeight());
		}

		private static void place(HudElement element, int x, int y, int width, int height) {
			element.xOffsetL = x;
			element.yOffsetU = y;
			element.updateRectangle(width, height);
		}

		/** Moves the bars' motion cues on: once per unpaused client tick, so they step on whole ticks and stop with the game. */
		void tickBarMotion() {
			barTicks++;
			staminaBar.tickMotion();
			hamonEnergy.tickMotion();
			vampireEnergy.tickMotion();
			zombieEnergy.tickMotion();
			pillarmanEnergy.tickMotion();
		}

		/** The resolve sheen's frame now. */
		int sheenFrame() {
			return BarMotion.sheenFrame(barTicks);
		}

		/** The energy bar of the player's power, the Hamon one for a player with none of the four. */
		private HudElement energyBar() {
			CoreHudLayout.Energy energy = CoreHudSpecs.energyPower();
			return energy == null ? hamonEnergy : switch (energy) {
				case HAMON -> hamonEnergy;
				case VAMPIRE -> vampireEnergy;
				case ZOMBIE -> zombieEnergy;
				case PILLAR_MAN -> pillarmanEnergy;
			};
		}

		@Override
		public void render(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			Minecraft mc = Minecraft.getInstance();
			if (!canHaveHudOpen()) return;

			WindupAtCrosshair.setRender(null);
			prepareMainPass();
			float partialTick = ClientUtil.partialTick(deltaTracker, false);
			renderAbilitiesHUD(guiGraphics, deltaTracker);
			if (mc.player.isSpectator()) return;
			updateActiveActionWindupAtCrosshair(mc, partialTick);
			WindupAtCrosshair.renderCrosshair(guiGraphics, deltaTracker, mc);
			if (!mc.options.hideGui) {
				renderOutOfBreathBurst(guiGraphics);
				renderOutOfBreathVignette(guiGraphics, partialTick);
			}
		}

		/** Whether the out-of-breath bubble pops now: the layout's test, and the burst's own. */
		public boolean showsOutOfBreathBurst() {
			Minecraft mc = Minecraft.getInstance();
			return outOfBreathSpriteTicks > 0 && mc.player != null && !mc.player.isSpectator() && !mc.options.hideGui;
		}

		public void setHamonOutOfBreath(boolean mask) {
			outOfBreath = true;
			outOfBreathMaskSprite = mask;
			outOfBreathSpriteTicks = OUT_OF_BREATH_SPRITE_TICKS;
			vignetteBeforeFadeAway = -1.0F;
			prevAir = 0.0F;
			hamonEnergy.clearNoEnergyFeedback();
			ClientProxy.setOverlayMessage(Component.translatable("hamon.out_of_breath"), false);
		}

		public boolean isPlayerOutOfBreath() {
			return outOfBreath;
		}

		private void tickOutOfBreathEffect() {
			Player player = Minecraft.getInstance().player;
			if (player == null) {
				return;
			}
			if (outOfBreath && outOfBreathSpriteTicks == 0) {
				prevAir = player.getAirSupply();
				if (prevAir >= player.getMaxAirSupply()) {
					outOfBreath = false;
				}
			}
			if (outOfBreathSpriteTicks > 0) {
				outOfBreathSpriteTicks--;
			}
		}

		private void renderOutOfBreathBurst(GuiGraphics guiGraphics) {
			if (outOfBreathSpriteTicks <= 0) {
				return;
			}
			try (Placement placement = HudLayout.place(guiGraphics, CoreHudLayout.OUT_OF_BREATH)) {
				if (placement.shown()) {
					drawOutOfBreathBurst(guiGraphics, outOfBreathSpriteTicks < 11, outOfBreathMaskSprite);
				}
			}
		}

		/** The bubble at the screen's centre: whole, or popped. */
		public static void drawOutOfBreathBurst(GuiGraphics guiGraphics, boolean bubblePopped, boolean mask) {
			int u = bubblePopped ? 160 : 128;
			int v = mask ? 32 : 0;
			int x = guiGraphics.guiWidth() / 2 - 16;
			int y = guiGraphics.guiHeight() / 2 - 16;

			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			BlitFloat.blit(guiGraphics.pose(), Minecraft.getInstance(), ADDITIONAL_UI,
					x, y, 32, 32, 0.0F,
					u, v, 32, 32, 256, 256, BlitFloat.NO_TINT);
			RenderSystem.disableBlend();
		}

		private void renderOutOfBreathVignette(GuiGraphics guiGraphics, float partialTick) {
			if (!outOfBreath) {
				return;
			}
			Player player = Minecraft.getInstance().player;
			if (player == null) {
				return;
			}
			float airRatio = Mth.lerp(partialTick, prevAir, (float) player.getAirSupply())
					/ (float) player.getMaxAirSupply();
			float vignette;
			if (airRatio < 0.75F) {
				vignette = 0.8F + (Mth.sin((ClientTickHandler.tickCount + partialTick) * 0.2F) + 1.0F) * 0.1F;
			}
			else {
				if (vignetteBeforeFadeAway < 0.0F) {
					vignetteBeforeFadeAway = 0.8F + (Mth.sin((ClientTickHandler.tickCount + partialTick) * 0.2F) + 1.0F) * 0.1F;
				}
				vignette = 4.0F * (1.0F - airRatio) * vignetteBeforeFadeAway;
			}
			renderVignette(guiGraphics, vignette, vignette, vignette);
		}

		private void renderVignette(GuiGraphics guiGraphics, float r, float g, float b) {
			RenderSystem.disableDepthTest();
			RenderSystem.depthMask(false);
			RenderSystem.enableBlend();
			RenderSystem.blendFuncSeparate(
					GlStateManager.SourceFactor.ZERO,
					GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR,
					GlStateManager.SourceFactor.ONE,
					GlStateManager.DestFactor.ZERO);
			RenderSystem.setShaderColor(r, g, b, 1.0F);
			BlitFloat.blit(guiGraphics.pose(), Minecraft.getInstance(), VIGNETTE_LOCATION,
					0, 0, guiGraphics.guiWidth(), guiGraphics.guiHeight(), -90.0F,
					0, 0, 256, 256, 256, 256, BlitFloat.NO_TINT);
			RenderSystem.depthMask(true);
			RenderSystem.enableDepthTest();
			RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
			RenderSystem.defaultBlendFunc();
			RenderSystem.disableBlend();
		}

		private void updateActiveActionWindupAtCrosshair(Minecraft mc, float partialTick) {
			Player player = mc.player;
			if (player == null) {
				return;
			}
			if (setActiveActionWindupAtCrosshair(player, LivingComponentAction.getCurEntityAction(player), partialTick)
					|| setActiveActionWindupAtCrosshair(player, LivingComponentAction.getCurEntityAction(player, PowerClass.STAND),
							partialTick)) {
				return;
			}
			StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
			StandEntity stand = standPower != null ? standPower.getSummonedStandEntity() : null;
			if (stand != null) {
				setActiveActionWindupAtCrosshair(player, LivingComponentAction.getCurEntityAction(stand), partialTick);
			}
		}

		private boolean setActiveActionWindupAtCrosshair(Player player, EntityActionInstance action, float partialTick) {
			if (action == null || !(action.ability instanceof Ability ability)) {
				return false;
			}
			activeActionWindup.fullUnlocksTemporaryCancel = false;
			activeActionWindup.minValue = -1;
			WindupIndicator windup = ability.cl_windupIndicator(player, activeActionWindup, partialTick);
			if (windup == null || windup.maxValue <= 0 || windup.value <= 0) {
				return false;
			}
			WindupAtCrosshair.setRender(windup);
			return true;
		}

		public void renderAbilitiesHUD(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			Minecraft mc = Minecraft.getInstance();
			if (mc.options.hideGui) return;
			boolean spectator = mc.player != null && mc.player.isSpectator();
			if (spectator && !canHaveHudOpen()) return;

			for (var element : elements.values()) {
				if (isElementShown(element)) {
					RenderSystem.enableBlend();
					RenderSystem.defaultBlendFunc();
					if (mouseX > -1 && mouseY > -1) {
						element.render(guiGraphics, deltaTracker, mouseX, mouseY);
					}
					else {
						element.render(guiGraphics, deltaTracker);
					}
				}
			}
			RenderSystem.disableBlend();
		}
		
		public boolean isAbilitySelected(String abilityName) {
			if (!canHaveHudOpen() || !controls.shouldRender()) return false;
			Player player = Minecraft.getInstance().player;
			if (player.isSpectator()) {
				StandPower power = StandPower.get(player);
				Ability ability = power != null ? power.getMoveset().getAbility(abilityName) : null;
				if (ability == null || !power.canUsePower(ability)) return false;
			}
			
			for (BindUI bind : controls.binds) {
				for (AbilityBindUI bindAbility : bind.abilities.values()) {
					if (abilityName.equals(bindAbility.ability.ability.name())) {
						return true;
					}
				}
			}
			for (HotbarUILine hotbar : controls.hotbars) {
				// the use key acts on an add-on's row: this bar's selection waits
				if (hotbar.selected != null && !hotbar.yieldsUseKey) {
					for (AbilityBindUI bindAbility : hotbar.selected.abilities.values()) {
						if (abilityName.equals(bindAbility.ability.ability.name())) {
							return true;
						}
					}
				}
			}
			return false;
		}
		
	}
	
	
	public static class PowerIcon extends HudElement {
		protected PowerClass<?> powerClass;
		protected boolean standSummoned;

		public PowerIcon(String name, int x0, int y0, int width, int height) {
			super(name, x0, y0, width, height);
		}

		public PowerIcon(String name, SnappingH snappingHorizontal, SnappingV snappingVertical, 
				int xOffset, int yOffset, int width, int height) {
			super(name, snappingHorizontal, snappingVertical, xOffset, yOffset, width, height);
		}
		
		@Override
		protected void initText() {
			super.initText();
			tooltipText.body.clear();
		}

		@Override
		protected void layoutSpec(HudSpec.Builder spec) {
			spec.relevant(CoreHudSpecs::hasAnyPower);
		}

		@Override
		public void renderPreview(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			StandPower stand = ClientPowerCache.getPower(PowerClass.STAND);
			PlayerPower playerPower = ClientPowerCache.getPower(PowerClass.PLAYER_POWER);
			if (stand != null && stand.hasPower() && getStandIcon(stand) != null) {
				renderStandIcon(stand, guiGraphics.pose(), getX(), getY());
			}
			else if (playerPower != null && playerPower.hasPower()) {
				RenderSystem.enableBlend();
				getPowerIcon(playerPower.getPowerType()).render(guiGraphics.pose(), getX(), getY());
				RenderSystem.disableBlend();
			}
			else {
				super.renderPreview(guiGraphics, deltaTracker);
			}
		}

		@Override
		public boolean shouldRender() {
			standSummoned = ClientPowerCache.getPower(PowerClass.STAND).isSummoned()
					&& !ClientGlobals.isPlayerStandFullBodyUnsummoning()
					&& !InputHandler.getInstance().isStandHudClosedWhileOut();
			powerClass = null;
			
			if (!hud.forContainerMenu.isTrue()) {
				var controlScheme = InputHandler.getInstance().getActiveControlScheme();
				if (controlScheme != null) {
					powerClass = controlScheme.powerClassCosmetic;
					if (powerClass == PowerClass.STAND && !standSummoned) {
						powerClass = null;
					}
				}
			}
			
			if (standSummoned) {
				if (powerClass == null) {
					powerClass = PowerClass.STAND;
				}
				else if (powerClass != PowerClass.STAND) {
					standSummoned = false;
				}
			}
			
			return powerClass != null;
		}

		@Override
		public void renderElement(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			if (powerClass != null) {
				if (powerClass == PowerClass.STAND) {
					renderClientStandIcon(guiGraphics.pose(), getX(), getY());
				}
				else {
					Power<?> power = ClientPowerCache.getPower(powerClass);
					if (power != null && power.hasPower()) {
						GuiIcon icon = getPowerIcon(power.getPowerType());
						icon.render(guiGraphics.pose(), getX(), getY());
					}
				}
			}
		}
		
		@Override
		protected void checkTooltip(double mouseX, double mouseY, DeltaTracker deltaTracker) {
			if (standSummoned) {
				Power<?> power = ClientPowerCache.getPower(PowerClass.STAND);
				if (power != null && power.hasPower()) {
					Component powerName = power.getName();
					tooltipText.setTitle(Component.translatable("ripples_hud.stand_summoned", powerName.copy())
							.withStyle(ChatFormatting.BLACK));
				}
			}
			else {
				Power<?> power = ClientPowerCache.getPower(powerClass);
				if (power != null && power.hasPower()) {
					Component powerName = power.getName();
					tooltipText.setTitle(powerName.copy()
							.withStyle(ChatFormatting.BLACK));
				}
			}
			super.checkTooltip(mouseX, mouseY, deltaTracker);
		}
	}
	
	public static void renderClientStandIcon(PoseStack pose, int x, int y) {
		renderStandIcon(ClientPowerCache.getPower(PowerClass.STAND), pose, x, y);
	}
	
	public static void renderStandIcon(StandPower standPower, PoseStack pose, int x, int y) {
		GuiIcon icon = getStandIcon(standPower);
		if (icon != null) {
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			icon.render(pose, x, y);
			RenderSystem.disableBlend();
		}
	}

	@Nullable
	public static GuiIcon getStandIcon(@Nullable StandPower standPower) {
		StandSkin skin = standPower != null ? StandSkinsLoader.getInstance().getSkin(standPower) : null;
		return skin != null ? skin.getStandIcon() : null;
	}

	protected static final Map<ResourceLocation, GuiIcon> POWER_ICONS = new HashMap<>();
	public static GuiIcon getPowerIcon(PowerType powerType) {
		return POWER_ICONS.computeIfAbsent(powerType.getId(), 
				id -> new GuiIcon(id.withPath(path -> "textures/power/" + path + ".png"), 16, 16));
	}
	public static GuiIcon getPowerIcon(Supplier<? extends PowerType> powerType) { return getPowerIcon(powerType.get()); }
		
		
	public static class Resolve extends HudElement {
		public static final GuiIcon RESOLVE_MODE = new GuiIcon(JojoMod.resLoc("textures/hud/stand_resolve_mode_bar.png"), 40, 40);
		public static final GuiIcon HORIZONTAL_EMPTY = new GuiIcon(JojoMod.resLoc("textures/hud/stand_resolve_horizontal_empty.png"), 32, 16);
		public static final GuiIcon HORIZONTAL_FULL = new GuiIcon(JojoMod.resLoc("textures/hud/stand_resolve_horizontal_full.png"), 32, 16);
		public static final GuiIcon VERTICAL_EMPTY = new GuiIcon(JojoMod.resLoc("textures/hud/stand_resolve_vertical_empty.png"), 16, 32);
		public static final GuiIcon VERTICAL_FULL = new GuiIcon(JojoMod.resLoc("textures/hud/stand_resolve_vertical_full.png"), 16, 32);

		// the R775 look's antique bronze art; the classic look keeps the official sprites
		public static final GuiIcon KANJI_EMPTY = new GuiIcon(JojoMod.resLoc("textures/hud/v1/resolve/kanji_empty.png"), 34, 18);
		public static final GuiIcon KANJI_FULL = new GuiIcon(JojoMod.resLoc("textures/hud/v1/resolve/kanji_full.png"), 34, 18);
		public static final GuiIcon MODE_RING = new GuiIcon(JojoMod.resLoc("textures/hud/v1/resolve/mode_ring.png"), 40, 40);
		/** The pips' cells (ResolvePips.CELL_*), side by side. */
		public static final ResourceLocation PIP_CELLS = JojoMod.resLoc("textures/hud/v1/resolve/pips.png");
		/** The kanji's ink frame round the 32 x 16 bar. */
		public static final int KANJI_FRAME = 1;

		// the official version's pips, the other layout of the level under the icon (ResolveHudLayout.PIPS)
		public static final GuiIcon PIPS_EMPTY = pipSprite("stages_h");
		public static final GuiIcon[] PIPS_FILLED = pipSprites("stage_%d_h");
		public static final GuiIcon[] PIPS_OUTLINED = pipSprites("stage_unlocked%d_h");
		public static final GuiIcon[] PIPS_MODE = pipSprites("lvl_%d_h");

		private static GuiIcon pipSprite(String name) {
			return new GuiIcon(JojoMod.resLoc("textures/hud/stand_resolve/stand_resolve_" + name + ".png"), 32, 16);
		}

		private static GuiIcon[] pipSprites(String name) {
			GuiIcon[] sprites = new GuiIcon[ResolvePips.PIPS];
			for (int i = 0; i < sprites.length; i++) {
				// the player's locale may write the number in other digits, which a resource path refuses
				sprites[i] = pipSprite(String.format(Locale.ROOT, name, i + 1));
			}
			return sprites;
		}

		public static final int MAX_ACHIEVED_TINT = 0x66FFFFFF;
		// the R775 look's Resolve level strip under the icon (see ResolveLevelStrip)
		public static final ResourceLocation LEVEL_STRIP = JojoMod.resLoc(ResolveLevelStrip.TEXTURE);

		public Resolve(String name, int x0, int y0, int width, int height) {
			super(name, x0, y0, width, height);
		}

		/** The bar's fill for a ratio: full only when full, else kept 5 pixels short of the end. */
		public static float resolveBarFillWidth(float ratio, int width) {
			if (!(ratio > 0)) {
				return 0;
			}
			return ratio >= 1 ? width : Math.min(width * ratio, width - 5);
		}

		/** The R775 kanji's columns for a bar fill: its ink frame's left column with the fill, the whole frame once full. */
		public static float kanjiFillWidth(float fill, int width) {
			if (!(fill > 0)) {
				return 0;
			}
			return fill >= width ? width + 2 * KANJI_FRAME : fill + KANJI_FRAME;
		}

		public Resolve(String name, SnappingH snappingHorizontal, SnappingV snappingVertical, 
				int xOffset, int yOffset, int width, int height) {
			super(name, snappingHorizontal, snappingVertical, xOffset, yOffset, width, height);
		}
		
		public MultiLineScreenTooltip tooltipVampire;
		
		@Override
		protected void initText() {
			// first body line: the Resolve level, set in checkTooltip
			this.tooltipText = new MultiLineScreenTooltip(
					Component.translatable("ripples_hud." + name).withStyle(ChatFormatting.BLACK),
					Component.empty(),
					Component.translatable("ripples_hud." + name + ".desc",
							Component.translatable("ripples_hud." + name + ".desc1.regular"))
					.withStyle(ChatFormatting.ITALIC, ChatFormatting.DARK_GRAY));
			this.tooltipVampire = new MultiLineScreenTooltip(
					Component.translatable("ripples_hud." + name).withStyle(ChatFormatting.BLACK),
					Component.empty(),
					Component.translatable("ripples_hud." + name + ".desc",
							Component.translatable("ripples_hud." + name + ".desc1.vamp"))
					.withStyle(ChatFormatting.ITALIC, ChatFormatting.DARK_GRAY));
			this.tooltip.set(this.tooltipText);
		}

		private static boolean pipsLayout() {
			ClientModSettings settings = ClientModSettings.getInstance();
			return settings != null
					&& ClientModSettings.getSettingsReadOnly().resolveHudLayout.drawn(UiLook.classic()) == ResolveHudLayout.PIPS;
		}

		// with the mode ring above and the strip or pips and the multiplier under: what flickers there moves nothing
		@Override
		public HudBox occupiedBox() {
			return CoreHudLayout.resolve(pipsLayout(), UiLook.classic());
		}

		@Override
		protected void layoutSpec(HudSpec.Builder spec) {
			spec.relevant(() -> {
				StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
				return standPower != null && standPower.hasPower() && standPower.usesResolve();
			});
		}

		@Override
		public void renderPreview(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			Minecraft mc = Minecraft.getInstance();
			int x = getX();
			int y = getY();
			int width = getWidth();
			int height = getHeight();
			renderKanji(guiGraphics.pose(), mc, x, y, width, height, 0, resolveBarFillWidth(0.6F, width));
			ResolvePips.Shown pips = pipsLayout() ? ResolvePips.of(2, 3, ResolvePips.PIPS, -1) : null;
			if (pips != null) {
				renderPips(guiGraphics, pips, x, y + height);
			}
			else {
				renderLevelStrip(guiGraphics.pose(), mc, x, y + height + ResolveLevelStrip.GAP, ResolveLevelStrip.fillWidth(0.5F), 4);
			}
		}

		private static void setLevelLine(MultiLineScreenTooltip tooltip, Component levelLine) {
			if (!tooltip.body.isEmpty() && !levelLine.equals(tooltip.body.get(0))) {
				tooltip.body.set(0, levelLine);
				tooltip.cachedTooltip = null;
			}
		}

		@Override
		public boolean shouldRender() {
			if (hud.forContainerMenu.isTrue()) return false;
			StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
			if (standPower != null && standPower.usesResolve()) {
				ClientControlScheme controlScheme = InputHandler.getInstance().getActiveControlScheme();
				return controlScheme != null && controlScheme.hasAbility(ability -> ability.powerClass() == PowerClass.STAND);
			}
			
			return false;
		}
		
		@Override
		public void renderElement(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
			float partialTick = ClientUtil.partialTick(deltaTracker, false);
			Minecraft mc = Minecraft.getInstance();
			
			int x = getX();
			int y = getY();
			int width = getWidth();
			int height = getHeight();
			boolean classic = UiLook.classic();

			float resolveMode = standPower.resolveCounter.getResolveModeTimerRatio(standPower, partialTick);
			if (resolveMode > 0) {
				GuiIcon ring = classic ? RESOLVE_MODE : MODE_RING;
				BlitFloat.blitRadial(guiGraphics.pose(), mc, ring.file,
						x + (width - ring.width) / 2, y + (height - ring.height) / 2, ring.width, ring.height, 0,
						0, resolveMode, BlitFloat.NO_TINT);
			}

			float resolveRatio = standPower.resolveCounter.getResolveRatio(standPower, partialTick);
			// 1.16 BarsRenderer: the highest recorded value shows as a translucent fill (40% alpha)
			float maxResolve = standPower.resolveCounter.getMaxResolveValue(standPower);
			float maxAchievedWidth = maxResolve > 0
					? resolveBarFillWidth(standPower.resolveCounter.getMaxAchievedValue() / maxResolve, width) : 0;
			renderKanji(guiGraphics.pose(), mc, x, y, width, height, maxAchievedWidth, resolveBarFillWidth(resolveRatio, width));

			// 1.16 filled the Resolve icon by level / max level; the icon here shows the meter, so the level is a strip under it
			int maxLevel = standPower.getMaxResolveLevel();
			ResolvePips.Shown pips = pipsLayout()
					? ResolvePips.of(standPower.getResolveLevel(), standPower.getHighestResolveLevel(), maxLevel,
							ResolveModeEffect.getResolveEffectLvl(mc.player))
					: null;
			if (pips == null && classic) {
				// the classic look never draws this port's strip: a Stand with other than four levels keeps the official empty row
				pips = ResolvePips.NONE;
			}
			if (pips != null) {
				renderPips(guiGraphics, pips, x, y + height);
			}
			else if (maxLevel > 0) {
				renderLevelStrip(guiGraphics.pose(), mc, x, y + height + ResolveLevelStrip.GAP,
						ResolveLevelStrip.fillWidth(StandUtil.resolveLevelFill(standPower)), maxLevel);
			}

			if (resolveMode < 0) {
				float multiplier = standPower.resolveCounter.getTotalBoostVisible(standPower.getUser());
				if (multiplier > 1) {
					Component multiplierText = Component.literal("x" + String.format("%.2f", multiplier));
					StandSkin skin = StandSkinsLoader.getCurSkin();
					// under the pips or the strip; the classic look has it over the kanji, as the official port
					int textY = classic ? y - 8
							: pips != null ? y + height + 10 : y + height + ResolveLevelStrip.GAP + ResolveLevelStrip.HEIGHT + 1;
					guiGraphics.drawCenteredString(mc.font, multiplierText, x + width / 2, textY, skin != null ? skin.getColor() : 0xFFFFFFFF);
				}
			}
		}

		/** The kanji: empty, the highest value reached as a translucent fill, then the fill; the R775 one in its ink frame. */
		private static void renderKanji(PoseStack pose, Minecraft mc, int x, int y, int width, int height,
				float maxAchievedWidth, float fillWidth) {
			if (UiLook.classic()) {
				BlitFloat.blit(pose, mc, HORIZONTAL_EMPTY.file, x, y, width, height, 0, BlitFloat.NO_TINT);
				if (maxAchievedWidth > 0) {
					RenderSystem.enableBlend();
					RenderSystem.defaultBlendFunc();
					BlitFloat.blit(pose, mc, HORIZONTAL_FULL.file,
							x, y, maxAchievedWidth, height, 0,
							0, 0, maxAchievedWidth, height, width, height,
							MAX_ACHIEVED_TINT);
					RenderSystem.disableBlend();
				}
				BlitFloat.blit(pose, mc, HORIZONTAL_FULL.file,
						x, y, fillWidth, height, 0,
						0, 0, fillWidth, height, width, height,
						BlitFloat.NO_TINT);
				return;
			}
			int left = x - KANJI_FRAME;
			int top = y - KANJI_FRAME;
			BlitFloat.blit(pose, mc, KANJI_EMPTY.file, left, top, KANJI_EMPTY.width, KANJI_EMPTY.height, 0, BlitFloat.NO_TINT);
			float reached = kanjiFillWidth(maxAchievedWidth, width);
			if (reached > 0) {
				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
				blitKanjiFill(pose, mc, left, top, reached, MAX_ACHIEVED_TINT);
				RenderSystem.disableBlend();
			}
			float filled = kanjiFillWidth(fillWidth, width);
			if (filled > 0) {
				blitKanjiFill(pose, mc, left, top, filled, BlitFloat.NO_TINT);
			}
		}

		private static void blitKanjiFill(PoseStack pose, Minecraft mc, int left, int top, float columns, int tint) {
			BlitFloat.blit(pose, mc, KANJI_FULL.file, left, top, columns, KANJI_FULL.height, 0,
					0, 0, columns, KANJI_FULL.height, KANJI_FULL.width, KANJI_FULL.height, tint);
		}

		/** The groove, the red fill up to the levels reached, and a notch before each level (the fill's own notch on it). */
		private static void renderLevelStrip(PoseStack pose, Minecraft mc, int x, int y, int fillWidth, int maxLevel) {
			// the trough lets the world through a little
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			blitLevelStrip(pose, mc, x, y, 0, ResolveLevelStrip.V_EMPTY, ResolveLevelStrip.WIDTH);
			if (fillWidth > 0) {
				blitLevelStrip(pose, mc, x, y, 0, ResolveLevelStrip.V_FILL, fillWidth);
			}
			if (ResolveLevelStrip.showsLevels(maxLevel)) {
				for (int level = 1; level < maxLevel; level++) {
					int notchX = ResolveLevelStrip.notchX(level, maxLevel);
					blitLevelStrip(pose, mc, x + notchX, y, ResolveLevelStrip.U_NOTCH,
							notchX < fillWidth ? ResolveLevelStrip.V_FILL : ResolveLevelStrip.V_EMPTY, 1);
				}
			}
			RenderSystem.disableBlend();
		}

		private static void blitLevelStrip(PoseStack pose, Minecraft mc, int x, int y, int u, int v, int width) {
			BlitFloat.blit(pose, mc, LEVEL_STRIP, x, y, width, ResolveLevelStrip.HEIGHT, 0,
					u, v, width, ResolveLevelStrip.HEIGHT, ResolveLevelStrip.TEXTURE_WIDTH, ResolveLevelStrip.TEXTURE_HEIGHT,
					BlitFloat.NO_TINT);
		}

		private static void renderPips(GuiGraphics guiGraphics, ResolvePips.Shown pips, int x, int y) {
			PoseStack pose = guiGraphics.pose();
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			if (!UiLook.classic()) {
				// the R775 look: each pip its own cell, where the official sprites have it
				int count = ResolvePips.count(pips);
				for (int i = 0; i < count; i++) {
					BlitFloat.blit(pose, Minecraft.getInstance(), PIP_CELLS, x + ResolvePips.x(i, count), y + ResolvePips.Y,
							ResolvePips.CELL, ResolvePips.CELL, 0, ResolvePips.cell(pips, i) * ResolvePips.CELL, 0,
							ResolvePips.CELL, ResolvePips.CELL, ResolvePips.CELLS * ResolvePips.CELL, ResolvePips.CELL, BlitFloat.NO_TINT);
				}
			}
			else if (pips.modeLevel() > 0) {
				PIPS_MODE[pips.modeLevel() - 1].render(pose, x, y);
			}
			else {
				PIPS_EMPTY.render(pose, x, y);
				if (pips.outlined() > 0) {
					PIPS_OUTLINED[pips.outlined() - 1].render(pose, x, y);
				}
				if (pips.filled() > 0) {
					PIPS_FILLED[pips.filled() - 1].render(pose, x, y);
				}
			}
			RenderSystem.disableBlend();
		}

		@Override
		protected void checkTooltip(double mouseX, double mouseY, DeltaTracker deltaTracker) {
			StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
			
			PlayerPower playerPower = ClientPowerCache.getPower(PowerClass.PLAYER_POWER);
			if (playerPower != null && playerPower.getPowerType() == ModPlayerPowers.VAMPIRISM.get()) {
				this.tooltip.set(this.tooltipVampire);
			}
			else {
				this.tooltip.set(this.tooltipText);
			}
			
			MultiLineScreenTooltip tooltipText = (MultiLineScreenTooltip) this.tooltip.get();
			setLevelLine(tooltipText, Component.translatable("ripples_hud.resolve_level",
					standPower.getResolveLevel(), standPower.getMaxResolveLevel()).withStyle(ChatFormatting.DARK_GRAY));
			// clamped to the effect's remaining duration, as the ring is
			int resolveModeTimer = standPower.resolveCounter.getResolveModeTicksShown(standPower);
			if (resolveModeTimer > 0) {
				tooltipText.setTitle(Component.translatable("ripples_hud.resolve_mode",
						Component.literal(StringUtil.formatTickDuration(resolveModeTimer, Minecraft.getInstance().level.tickRateManager().tickrate()))
						).withStyle(ChatFormatting.BOLD).withStyle(style -> style.withColor(0xFFC6151F)));
			}
			else {
				tooltipText.setTitle(Component.translatable("ripples_hud.resolve_bar",
						Component.literal(String.valueOf((int) (standPower.resolveCounter.getResolveRatio(standPower) * 100)))
						).withStyle(ChatFormatting.BLACK));
			}
			super.checkTooltip(mouseX, mouseY, deltaTracker);
		}
	}
	
	
	/** A power's bar in the classic look: ROTP's bar in the power's one colour, its icon over the left end. */
	private static void renderClassicBar(GuiGraphics guiGraphics, int x, int y, float ratio, int color, GuiIcon icon) {
		Bars.renderHorizontalBar(guiGraphics.pose(), x, y, ratio, Bars.BAR_HORIZONTAL_FILL, color, 1.0F);
		icon.render(guiGraphics.pose(), x - 12, y - 6, BlitFloat.NO_TINT);
	}

	public static class Stamina extends HudElement {
		public static final GuiIcon ICON = new GuiIcon(JojoMod.resLoc("textures/hud/stand_stamina.png"), 20, 20);
		public static final ResourceLocation BAR_HORIZONTAL_FILL = JojoMod.resLoc("textures/hud/bars/bar_horizontal_stamina.png");
		public static final ResourceLocation BAR_HORIZONTAL_MINI_FILL = JojoMod.resLoc("textures/hud/bars/bar_horizontal_mini_stamina.png");
		public static final ResourceLocation BAR_VERTICAL_FILL = JojoMod.resLoc("textures/hud/bars/bar_vertical_stamina.png");
		public static final ResourceLocation BAR_VERTICAL_MINI_FILL = JojoMod.resLoc("textures/hud/bars/bar_vertical_mini_stamina.png");
		private int debuffHighlightTicks;
		private final BarMotion motion = new BarMotion();

		public Stamina(String name, int x0, int y0, int width, int height) {
			super(name, x0, y0, width, height);
		}

		// 1.16 StandPower client tick: red highlight while low stamina weakens the Stand, the last pulse runs out after
		private void tickDebuffHighlight() {
			if (StandUtil.showsStaminaDebuff(ClientPowerCache.getPower(PowerClass.STAND))) {
				int cycles = 999999;
				if (debuffHighlightTicks % 10 > 0) {
					cycles--;
				}
				debuffHighlightTicks = debuffHighlightTicks % 10 + cycles * 10;
			}
			else if (debuffHighlightTicks > 10) {
				debuffHighlightTicks %= 10;
			}
			if (debuffHighlightTicks > 0) {
				debuffHighlightTicks--;
			}
		}

		public Stamina(String name, SnappingH snappingHorizontal, SnappingV snappingVertical,
				int xOffset, int yOffset, int width, int height) {
			super(name, snappingHorizontal, snappingVertical, xOffset, yOffset, width, height);
		}

		void tickMotion() {
			StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
			if (standPower == null || !standPower.usesStamina() || standPower.getMaxStamina() <= 0) {
				motion.reset();
				return;
			}
			motion.tick(standPower.getStaminaRatio(), false);
		}

		// the bar and its icon's socket, which hangs over the bar's left end, above and below (classic: the icon's ink), and
		// the number that comes and goes, as wide as the widest for this maximum: packing keeps its room, a moved bar keeps it
		// on the screen
		@Override
		public HudBox occupiedBox() {
			HudBox bar = CoreHudLayout.barWithIcon(getX(), getY(), UiLook.classic(), CoreHudLayout.INK_STAMINA);
			return hasNumber() ? bar.union(numberBox(false)) : bar;
		}

		/** The bar with its number under it, for where the number beside it would lie on the effect icons; null without a number. */
		@Nullable
		HudBox compactBox() {
			return hasNumber() ? CoreHudLayout.barWithIcon(getX(), getY()).union(numberBox(true)) : null;
		}

		// the classic column right of the bar starts 10 px after it: no room for a number
		private static boolean hasNumber() {
			return !UiLook.classic() && BarReadout.visibility() != BarReadout.Visibility.OFF;
		}

		private HudBox numberBox(boolean under) {
			StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
			float max = standPower != null && standPower.getMaxStamina() > 0 ? standPower.getMaxStamina() : PREVIEW_MAX;
			int width = BarReadout.width(Minecraft.getInstance().font, max);
			return under ? CoreHudLayout.staminaReadoutUnder(getX(), getY(), width)
					: CoreHudLayout.staminaReadout(getX(), getY(), width);
		}

		/** Where the number is drawn: beside the bar, or under it where the layout took that shape. */
		private HudBox drawnNumberBox() {
			return numberBox(HudLayout.compacted(CoreHudLayout.STAMINA));
		}

		private static final float PREVIEW_MAX = 1000;

		@Override
		public void renderPreview(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			int x = getX() + 8;
			int y = getY();
			if (UiLook.classic()) {
				Bars.renderHorizontalBar(guiGraphics.pose(), x, y, 0.7F, BAR_HORIZONTAL_FILL, BlitFloat.NO_TINT, 1);
				ICON.render(guiGraphics.pose(), x - 12, y - 6, BlitFloat.NO_TINT);
				return;
			}
			float fill = 0.7F;
			SteelBars.renderStyled(guiGraphics.pose(), x, y, new BarLook(SteelBars.STAMINA, fill).mark(BarLook.Mark.STAMINA_CLASP));
			SteelBars.renderSocket(guiGraphics.pose(), x, y, SteelBars.Socket.NORMAL, 0, ICON, BlitFloat.NO_TINT,
					SteelBars.Crossbar.NONE);
			if (BarReadout.visibility() != BarReadout.Visibility.OFF) {
				HudBox number = drawnNumberBox();
				BarReadout.render(guiGraphics, Minecraft.getInstance().font, number.x(), number.y() + BarReadout.ROW,
						BarReadout.Tone.NORMAL, fill * PREVIEW_MAX, PREVIEW_MAX, BarReadout.REGEN_STAMINA, 255);
			}
		}

		public MultiLineScreenTooltip tooltipResolve;
		
		@Override
		protected void initText() {
			this.tooltipText = new MultiLineScreenTooltip(
					Component.translatable("ripples_hud." + name).withStyle(ChatFormatting.BLACK), 
					Component.translatable("ripples_hud." + name + ".desc", 
							Component.translatable("ripples_hud." + name + ".desc1.regular"))
					.withStyle(ChatFormatting.ITALIC, ChatFormatting.DARK_GRAY));
			this.tooltipResolve = new MultiLineScreenTooltip(
					Component.translatable("ripples_hud." + name).withStyle(ChatFormatting.BLACK), 
					Component.translatable("ripples_hud." + name + ".desc", 
							Component.translatable("ripples_hud." + name + ".desc1.resolve"))
					.withStyle(ChatFormatting.ITALIC, ChatFormatting.DARK_GRAY));
			this.tooltip.set(this.tooltipText);
		}

		@Override
		public boolean shouldRender() {
			if (hud.forContainerMenu.isTrue()) return false;
			StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
			if (standPower != null && !standPower.isUserCreative() && standPower.usesStamina()) {
				ClientControlScheme controlScheme = InputHandler.getInstance().getActiveControlScheme();
				return controlScheme != null && controlScheme.hasAbility(ability -> ability.powerClass() == PowerClass.STAND);
			}
			
			return false;
		}
		
		@Override
		public void renderElement(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			if (UiLook.classic()) {
				renderClassic(guiGraphics, deltaTracker);
				return;
			}
			StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
			float partialTick = ClientUtil.partialTick(deltaTracker, false);
			float staminaRatio = standPower.getStaminaRatio(partialTick);
			int x = getX() + 8;
			int y = getY();
			// resolve mode: stamina is not spent, the bar turns gold and its number reads INF
			boolean resolve = ResolveModeEffect.getResolveEffectLvl(Minecraft.getInstance().player) >= 0;
			float alert = 0;
			if (debuffHighlightTicks > 0) {
				// 1.16 BarsRenderer red highlight, on the rims and the socket in three steps
				float tick = debuffHighlightTicks - partialTick;
				alert = BarMotion.alertStep(ClientUtil.getHighlightAlpha(tick, 10.0F, 8.0F,
						tick > 5.0F ? 0.25F : 0.0F, 0.75F));
			}
			BarLook look = new BarLook(SteelBars.STAMINA, staminaRatio).motion(motion).alert(alert)
					.mark(BarLook.Mark.STAMINA_CLASP);
			if (resolve) {
				look.resolve(hud.sheenFrame());
			}
			SteelBars.renderStyled(guiGraphics.pose(), x, y, look);
			SteelBars.renderSocket(guiGraphics.pose(), x, y, resolve ? SteelBars.Socket.RESOLVE : SteelBars.Socket.NORMAL,
					alert, ICON, SteelBars.iconTint(staminaRatio, false), SteelBars.Crossbar.NONE);
			int numberAlpha = BarReadout.alpha(BarReadout.visibility(), staminaRatio >= 1 && !resolve, motion.stillTicks());
			BarReadout.Tone tone = BarReadout.tone(resolve, false, standPower.getStamina(), staminaRatio < 0.5F,
					motion.draining(), motion.rising());
			HudBox number = drawnNumberBox();
			BarReadout.render(guiGraphics, Minecraft.getInstance().font, number.x(), number.y() + BarReadout.ROW, tone,
					standPower.getStamina(), standPower.getMaxStamina(), BarReadout.REGEN_STAMINA, numberAlpha);
		}

		// ROTP's bar: dimmed in resolve mode, the low stamina flash a red box over the fill under the scale
		private void renderClassic(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
			float staminaRatio = standPower.getStaminaRatio(ClientUtil.partialTick(deltaTracker, false));
			int x = getX() + 8;
			int y = getY();
			float alpha = ResolveModeEffect.getResolveEffectLvl(Minecraft.getInstance().player) >= 0 ? 0.5f : 1;
			Bars.renderHorizontalBar(guiGraphics.pose(), x, y, staminaRatio, BAR_HORIZONTAL_FILL, BlitFloat.NO_TINT, alpha);
			if (debuffHighlightTicks > 0) {
				// 1.16 BarsRenderer red highlight, under the scale
				float tick = debuffHighlightTicks - ClientUtil.partialTick(deltaTracker, false);
				float highlightAlpha = ClientUtil.getHighlightAlpha(tick, 10.0F, 8.0F,
						tick > 5.0F ? 0.25F : 0.0F, 0.75F);
				guiGraphics.fill(x + 1, y + 1, x + Bars.HORIZONTAL_LENGTH - 1,
						y + Bars.HORIZONTAL_WIDTH - 1, ARGB.color(highlightAlpha * alpha, 0xFF0000));
				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
				BlitFloat.blit(guiGraphics.pose(), Minecraft.getInstance(), Bars.BAR_HORIZONTAL_SCALE,
						x, y, Bars.HORIZONTAL_LENGTH, Bars.HORIZONTAL_WIDTH, 0.0F, BlitFloat.NO_TINT);
			}
			ICON.render(guiGraphics.pose(), x - 12, y - 6, ARGB.white(alpha));
		}

		@Override
		protected void checkTooltip(double mouseX, double mouseY, DeltaTracker deltaTracker) {
			StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
			
			if (ResolveModeEffect.getResolveEffectLvl(Minecraft.getInstance().player) >= 0) {
				this.tooltip.set(this.tooltipResolve);
			}
			else {
				this.tooltip.set(this.tooltipText);
			}
			
			MultiLineScreenTooltip tooltipText = (MultiLineScreenTooltip) this.tooltip.get();
			float value = standPower.getStamina();
			float maxValue = standPower.getMaxStamina();
			float ratio = standPower.getStaminaRatio();
			tooltipText.setTitle(Component.translatable("ripples_hud.stamina_bar",
					Component.literal(String.valueOf((int) value)).withStyle(style -> style.withColor(color(ratio))),
					Component.literal(String.valueOf((int) maxValue))
					).withStyle(ChatFormatting.BLACK));
			super.checkTooltip(mouseX, mouseY, deltaTracker);
		}
		
		public static int color(float ratio) {
			return FastColor.ARGB32.colorFromFloat(1, (1 - ratio) * 0.6f, ratio * 0.6f, 0f);
		}
	}
	
	
	public static class HamonEnergy extends HudElement {
		private static final int HAMON_COLOR = 0xFFFF00;
		public static final GuiIcon ICON = new GuiIcon(JojoMod.resLoc("textures/hud/energy_hamon.png"), 20, 20);
		private int noEnergyHighlightTicks;
		private final BarMotion motion = new BarMotion();

		public HamonEnergy(String name, int x0, int y0, int width, int height) {
			super(name, x0, y0, width, height);
		}

		void tickMotion() {
			HamonData hamon = getHamonData();
			if (hamon == null || hamon.getMaxBreathStability() <= 0.0F) {
				motion.reset();
				return;
			}
			InputHandler input = InputHandler.getInstance();
			motion.tick(Mth.clamp(hamon.getEnergy() / hamon.getMaxBreathStability(), 0.0F, 1.0F),
					input != null && input.isHamonBreathInputHeld());
		}

		@Override
		public HudBox occupiedBox() {
			return CoreHudLayout.barWithIcon(getX(), getY(), UiLook.classic(), CoreHudLayout.INK_HAMON);
		}

		@Override
		public void renderPreview(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			int x = getX() + 8;
			int y = getY();
			if (UiLook.classic()) {
				Bars.renderShrinkingHorizontalBar(guiGraphics.pose(), x, y, 0.7F, 0.85F, Bars.BAR_HORIZONTAL_FILL, HAMON_COLOR, 1.0F);
				ICON.render(guiGraphics.pose(), x - 12, y - 6, BlitFloat.NO_TINT);
				return;
			}
			SteelBars.renderStyled(guiGraphics.pose(), x, y, new BarLook(SteelBars.HAMON, 0.6F).reserve(0.85F));
			SteelBars.renderSocket(guiGraphics.pose(), x, y, SteelBars.Socket.NORMAL, 0, ICON, BlitFloat.NO_TINT,
					SteelBars.Crossbar.NONE);
		}

		public void triggerNoEnergyFeedback(int cycles) {
			if (noEnergyHighlightTicks % 10 > 0) {
				cycles--;
			}
			noEnergyHighlightTicks = noEnergyHighlightTicks % 10 + cycles * 10;
		}

		public void clearNoEnergyFeedback() {
			if (noEnergyHighlightTicks > 10) {
				noEnergyHighlightTicks %= 10;
			}
		}

		private void tickFeedback() {
			if (noEnergyHighlightTicks > 0) {
				noEnergyHighlightTicks--;
			}
		}

		@Override
		public boolean shouldRender() {
			if (hud.forContainerMenu.isTrue()) return false;
			HamonData hamon = getHamonData();
			if (hamon == null) {
				return false;
			}
			float maxStability = hamon.getMaxBreathStability();
			return maxStability > 0.0F
					&& (noEnergyHighlightTicks > 0 || hamon.getEnergy() > 0.0F || hamon.getBreathStability() + 0.001F < maxStability
							|| shouldRenderForHamonBreathMode());
		}

		private boolean shouldRenderForHamonBreathMode() {
			InputHandler input = InputHandler.getInstance();
			if (input == null) {
				return false;
			}
			if (input.isHamonBreathInputHeld()) {
				return true;
			}
			ClientControlScheme controlScheme = input.getActiveControlScheme();
			if (controlScheme == null || controlScheme.powerClassCosmetic != PowerClass.PLAYER_POWER) {
				return false;
			}
			for (ClientControlScheme.Hotbar hotbar : controlScheme.getCurGroup().hotbars) {
				ClientControlScheme.HotbarSlot slot = hotbar.getSelected();
				if (slot != null && isHamonBreathSlot(slot)) {
					return true;
				}
			}
			return false;
		}

		private static boolean isHamonBreathSlot(ClientControlScheme.HotbarSlot slot) {
			for (InputMethod inputMethod : InputMethod.values()) {
				ClientControlScheme.AbilityControlsEntry ability = slot.getBaseBind(inputMethod);
				if (ability != null && ability.powerClass() == PowerClass.PLAYER_POWER
						&& "hamon_breath".equals(ability.abilityName())) {
					return true;
				}
			}
			return false;
		}

		@Override
		public void renderElement(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			HamonData hamon = getHamonData();
			if (hamon == null) {
				return;
			}
			float maxStability = hamon.getMaxBreathStability();
			if (maxStability <= 0.0F) {
				return;
			}
			float energyRatio = Mth.clamp(hamon.getEnergy() / maxStability, 0.0F, 1.0F);
			float stabilityRatio = Mth.clamp(hamon.getBreathStability() / maxStability, 0.0F, 1.0F);
			int x = getX() + 8;
			int y = getY();
			if (UiLook.classic()) {
				renderClassic(guiGraphics, deltaTracker, x, y, hamon.getEnergy(), hamon.getBreathStability(), stabilityRatio);
				return;
			}
			float alert = 0;
			if (noEnergyHighlightTicks > 0) {
				// 1.16 BarsRenderer red highlight, on the rims and the socket in three steps
				float tick = noEnergyHighlightTicks - ClientUtil.partialTick(deltaTracker, false);
				alert = BarMotion.alertStep(ClientUtil.getHighlightAlpha(tick, 10.0F, 8.0F,
						tick > 5.0F ? 0.25F : 0.0F, 0.75F));
			}
			// out of breath: no Hamon until the air comes back
			boolean locked = hud.isPlayerOutOfBreath();
			SteelBars.renderStyled(guiGraphics.pose(), x, y, new BarLook(SteelBars.HAMON, energyRatio).motion(motion)
					.reserve(stabilityRatio).alert(alert).locked(locked));
			SteelBars.renderSocket(guiGraphics.pose(), x, y, locked ? SteelBars.Socket.LOCKED : SteelBars.Socket.NORMAL, alert,
					ICON, SteelBars.iconTint(energyRatio, locked), locked ? SteelBars.Crossbar.RED : SteelBars.Crossbar.NONE);
		}

		/**
		 * The official HamonEnergyBar: the bar as long as the energy the breath holds now (its stability) against the most
		 * it can hold, filled by the energy in it; none while the breath holds none. The no-energy flash, a red box under
		 * the scale, as 1.16's.
		 */
		private void renderClassic(GuiGraphics guiGraphics, DeltaTracker deltaTracker, int x, int y, float energy,
				float stability, float stabilityRatio) {
			if (stability <= 0.0F) {
				return;
			}
			float ratio = Mth.clamp(energy / stability, 0.0F, 1.0F);
			Bars.renderShrinkingHorizontalBar(guiGraphics.pose(), x, y, ratio, stabilityRatio, Bars.BAR_HORIZONTAL_FILL, HAMON_COLOR, 1.0F);
			if (noEnergyHighlightTicks > 0) {
				float length = Bars.shrunkLength(stabilityRatio);
				float tick = noEnergyHighlightTicks - ClientUtil.partialTick(deltaTracker, false);
				float alpha = ClientUtil.getHighlightAlpha(tick, 10.0F, 8.0F,
						tick > 5.0F ? 0.25F : 0.0F, 0.75F);
				guiGraphics.fill(x + 1, y + 1, x + Math.round(length) - 1,
						y + Bars.HORIZONTAL_WIDTH - 1, ARGB.color(alpha, 0xFF0000));
				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
				BlitFloat.blit(guiGraphics.pose(), Minecraft.getInstance(), Bars.BAR_HORIZONTAL_SCALE,
						x, y, length, Bars.HORIZONTAL_WIDTH, 0.0F,
						0, 0, length, Bars.HORIZONTAL_WIDTH, Bars.HORIZONTAL_LENGTH, Bars.HORIZONTAL_WIDTH, BlitFloat.NO_TINT);
			}
			ICON.render(guiGraphics.pose(), x - 12, y - 6, BlitFloat.NO_TINT);
		}

		@Override
		protected void checkTooltip(double mouseX, double mouseY, DeltaTracker deltaTracker) {
			HamonData hamon = getHamonData();
			if (hamon != null) {
				float maxStability = hamon.getMaxBreathStability();
				float energyRatio = maxStability > 0.0F ? Mth.clamp(hamon.getEnergy() / maxStability, 0.0F, 1.0F) : 0.0F;
				MultiLineScreenTooltip tooltipText = (MultiLineScreenTooltip) this.tooltip.get();
				tooltipText.setTitle(Component.translatable("ripples_hud.energy_hamon")
						.append(Component.literal(": "))
						.append(Component.literal(String.valueOf((int) hamon.getEnergy())).withStyle(style -> style.withColor(Stamina.color(energyRatio))))
						.append(Component.literal("/" + (int) maxStability))
						.withStyle(ChatFormatting.BLACK));
			}
			super.checkTooltip(mouseX, mouseY, deltaTracker);
		}

		private HamonData getHamonData() {
			PlayerPower playerPower = ClientPowerCache.getPower(PowerClass.PLAYER_POWER);
			if (playerPower == null || playerPower.getPowerType() != ModPlayerPowers.HAMON.get()) {
				return null;
			}
			return playerPower.getCurTypeData(ModPlayerPowers.HAMON).orElse(null);
		}
	}
	
	public static class VampireEnergy extends HudElement {
		public static final GuiIcon ICON = new GuiIcon(JojoMod.resLoc("textures/hud/energy_vampire.png"), 20, 20);
		private final BarMotion motion = new BarMotion();

		public VampireEnergy(String name, int x0, int y0, int width, int height) {
			super(name, x0, y0, width, height);
		}

		void tickMotion() {
			VampirismData vampirism = getVampirismData();
			Player player = Minecraft.getInstance().player;
			float maxBlood = vampirism != null && player != null ? vampirism.getMaxBlood(player) : 0.0F;
			if (maxBlood <= 0.0F) {
				motion.reset();
				return;
			}
			motion.tick(Mth.clamp(vampirism.getBloodLevel() / maxBlood, 0.0F, 1.0F), false);
		}

		@Override
		public HudBox occupiedBox() {
			return CoreHudLayout.barWithIcon(getX(), getY(), UiLook.classic(), CoreHudLayout.INK_VAMPIRE);
		}

		@Override
		public void renderPreview(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			int x = getX() + 8;
			int y = getY();
			if (UiLook.classic()) {
				renderClassicBar(guiGraphics, x, y, 0.6F, VampirismPowerType.COLOR, ICON);
				return;
			}
			SteelBars.renderStyled(guiGraphics.pose(), x, y, new BarLook(SteelBars.VAMPIRE, 0.6F).mark(BarLook.Mark.VAMPIRE_PIN));
			SteelBars.renderSocket(guiGraphics.pose(), x, y, SteelBars.Socket.NORMAL, 0, ICON, BlitFloat.NO_TINT,
					SteelBars.Crossbar.NONE);
		}

		@Override
		public boolean shouldRender() {
			if (hud.forContainerMenu.isTrue()) return false;
			VampirismData vampirism = getVampirismData();
			Player player = Minecraft.getInstance().player;
			return vampirism != null && player != null && vampirism.getMaxBlood(player) > 0.0F;
		}

		@Override
		public void renderElement(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			VampirismData vampirism = getVampirismData();
			Player player = Minecraft.getInstance().player;
			if (vampirism == null || player == null) {
				return;
			}
			float maxBlood = vampirism.getMaxBlood(player);
			if (maxBlood <= 0.0F) {
				return;
			}
			float ratio = Mth.clamp(vampirism.getBloodLevel() / maxBlood, 0.0F, 1.0F);
			int x = getX() + 8;
			int y = getY();
			if (UiLook.classic()) {
				renderClassicBar(guiGraphics, x, y, ratio, VampirismPowerType.COLOR, ICON);
				return;
			}
			// high on blood from 80 %: the pin and the jewel light up
			SteelBars.renderStyled(guiGraphics.pose(), x, y, new BarLook(SteelBars.VAMPIRE, ratio).motion(motion)
					.mark(BarLook.Mark.VAMPIRE_PIN).jewel(vampirism.isHighOnBlood(player)));
			SteelBars.renderSocket(guiGraphics.pose(), x, y, SteelBars.Socket.NORMAL, 0, ICON, SteelBars.iconTint(ratio, false),
					SteelBars.Crossbar.NONE);
		}

		@Override
		protected void checkTooltip(double mouseX, double mouseY, DeltaTracker deltaTracker) {
			VampirismData vampirism = getVampirismData();
			Player player = Minecraft.getInstance().player;
			if (vampirism != null && player != null) {
				float maxBlood = vampirism.getMaxBlood(player);
				float ratio = maxBlood > 0.0F ? Mth.clamp(vampirism.getBloodLevel() / maxBlood, 0.0F, 1.0F) : 0.0F;
				MultiLineScreenTooltip tooltipText = (MultiLineScreenTooltip) this.tooltip.get();
				tooltipText.setTitle(Component.translatable("ripples_hud.energy_vampire")
						.append(Component.literal(": "))
						.append(Component.literal(String.valueOf((int) vampirism.getBloodLevel())).withStyle(style -> style.withColor(Stamina.color(ratio))))
						.append(Component.literal("/" + (int) maxBlood))
						.withStyle(ChatFormatting.BLACK));
			}
			super.checkTooltip(mouseX, mouseY, deltaTracker);
		}

		private VampirismData getVampirismData() {
			PlayerPower playerPower = ClientPowerCache.getPower(PowerClass.PLAYER_POWER);
			if (playerPower == null || playerPower.getPowerType() != ModPlayerPowers.VAMPIRISM.get()) {
				return null;
			}
			return playerPower.getCurTypeData(ModPlayerPowers.VAMPIRISM).orElse(null);
		}
	}

	public static class ZombieEnergy extends HudElement {
		public static final GuiIcon ICON = new GuiIcon(JojoMod.resLoc("textures/hud/energy_vampire.png"), 20, 20);
		private final BarMotion motion = new BarMotion();

		public ZombieEnergy(String name, int x0, int y0, int width, int height) {
			super(name, x0, y0, width, height);
		}

		void tickMotion() {
			ZombieData zombie = getZombieData();
			Player player = Minecraft.getInstance().player;
			float maxEnergy = zombie != null && player != null ? zombie.getMaxEnergy(player) : 0.0F;
			if (maxEnergy <= 0.0F) {
				motion.reset();
				return;
			}
			motion.tick(Mth.clamp(zombie.getEnergy() / maxEnergy, 0.0F, 1.0F), false);
		}

		@Override
		public HudBox occupiedBox() {
			return CoreHudLayout.barWithIcon(getX(), getY(), UiLook.classic(), CoreHudLayout.INK_VAMPIRE);
		}

		@Override
		public void renderPreview(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			int x = getX() + 8;
			int y = getY();
			if (UiLook.classic()) {
				renderClassicBar(guiGraphics, x, y, 0.6F, ZombiePowerType.COLOR, ICON);
				return;
			}
			SteelBars.renderStyled(guiGraphics.pose(), x, y, new BarLook(SteelBars.ZOMBIE, 0.6F));
			SteelBars.renderSocket(guiGraphics.pose(), x, y, SteelBars.Socket.NORMAL, 0, ICON, BlitFloat.NO_TINT,
					SteelBars.Crossbar.NONE);
		}

		@Override
		public boolean shouldRender() {
			if (hud.forContainerMenu.isTrue()) return false;
			ZombieData zombie = getZombieData();
			Player player = Minecraft.getInstance().player;
			return zombie != null && player != null && zombie.getMaxEnergy(player) > 0.0F;
		}

		@Override
		public void renderElement(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			ZombieData zombie = getZombieData();
			Player player = Minecraft.getInstance().player;
			if (zombie == null || player == null) {
				return;
			}
			float maxEnergy = zombie.getMaxEnergy(player);
			if (maxEnergy <= 0.0F) {
				return;
			}
			float ratio = Mth.clamp(zombie.getEnergy() / maxEnergy, 0.0F, 1.0F);
			int x = getX() + 8;
			int y = getY();
			if (UiLook.classic()) {
				renderClassicBar(guiGraphics, x, y, ratio, ZombiePowerType.COLOR, ICON);
				return;
			}
			SteelBars.renderStyled(guiGraphics.pose(), x, y, new BarLook(SteelBars.ZOMBIE, ratio).motion(motion));
			SteelBars.renderSocket(guiGraphics.pose(), x, y, SteelBars.Socket.NORMAL, 0, ICON, SteelBars.iconTint(ratio, false),
					SteelBars.Crossbar.NONE);
		}

		@Override
		protected void checkTooltip(double mouseX, double mouseY, DeltaTracker deltaTracker) {
			ZombieData zombie = getZombieData();
			Player player = Minecraft.getInstance().player;
			if (zombie != null && player != null) {
				float maxEnergy = zombie.getMaxEnergy(player);
				float ratio = maxEnergy > 0.0F ? Mth.clamp(zombie.getEnergy() / maxEnergy, 0.0F, 1.0F) : 0.0F;
				MultiLineScreenTooltip tooltipText = (MultiLineScreenTooltip) this.tooltip.get();
				tooltipText.setTitle(Component.translatable("ripples_hud.energy_zombie")
						.append(Component.literal(": "))
						.append(Component.literal(String.valueOf((int) zombie.getEnergy())).withStyle(style -> style.withColor(Stamina.color(ratio))))
						.append(Component.literal("/" + (int) maxEnergy))
						.withStyle(ChatFormatting.BLACK));
			}
			super.checkTooltip(mouseX, mouseY, deltaTracker);
		}

		private ZombieData getZombieData() {
			PlayerPower playerPower = ClientPowerCache.getPower(PowerClass.PLAYER_POWER);
			if (playerPower == null || playerPower.getPowerType() != ModPlayerPowers.ZOMBIE.get()) {
				return null;
			}
			return playerPower.getCurTypeData(ModPlayerPowers.ZOMBIE).orElse(null);
		}
	}

	public static class PillarmanEnergy extends HudElement {
		public static final GuiIcon ICON = new GuiIcon(JojoMod.resLoc("textures/hud/energy_pillarman.png"), 20, 20);
		private final BarMotion motion = new BarMotion();

		public PillarmanEnergy(String name, int x0, int y0, int width, int height) {
			super(name, x0, y0, width, height);
		}

		void tickMotion() {
			PillarmanData pillarman = getPillarmanData();
			Player player = Minecraft.getInstance().player;
			float maxEnergy = pillarman != null && player != null ? pillarman.getMaxEnergy(player) : 0.0F;
			if (maxEnergy <= 0.0F) {
				motion.reset();
				return;
			}
			motion.tick(Mth.clamp(pillarman.getEnergy() / maxEnergy, 0.0F, 1.0F), false);
		}

		@Override
		public HudBox occupiedBox() {
			return CoreHudLayout.barWithIcon(getX(), getY(), UiLook.classic(), CoreHudLayout.INK_PILLARMAN);
		}

		@Override
		public void renderPreview(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			int x = getX() + 8;
			int y = getY();
			if (UiLook.classic()) {
				renderClassicBar(guiGraphics, x, y, 0.6F, PillarmanPowerType.COLOR, ICON);
				return;
			}
			SteelBars.renderStyled(guiGraphics.pose(), x, y, new BarLook(SteelBars.PILLARMAN, 0.6F));
			SteelBars.renderSocket(guiGraphics.pose(), x, y, SteelBars.Socket.NORMAL, 0, ICON, BlitFloat.NO_TINT,
					SteelBars.Crossbar.NONE);
		}

		@Override
		public boolean shouldRender() {
			if (hud.forContainerMenu.isTrue()) return false;
			PillarmanData pillarman = getPillarmanData();
			Player player = Minecraft.getInstance().player;
			return pillarman != null && player != null && pillarman.getMaxEnergy(player) > 0.0F;
		}

		@Override
		public void renderElement(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			PillarmanData pillarman = getPillarmanData();
			if (pillarman == null) {
				return;
			}
			Player player = Minecraft.getInstance().player;
			if (player == null) {
				return;
			}
			float maxEnergy = pillarman.getMaxEnergy(player);
			if (maxEnergy <= 0.0F) {
				return;
			}
			float ratio = Mth.clamp(pillarman.getEnergy() / maxEnergy, 0.0F, 1.0F);
			int x = getX() + 8;
			int y = getY();
			if (UiLook.classic()) {
				renderClassicBar(guiGraphics, x, y, ratio, PillarmanPowerType.COLOR, ICON);
				return;
			}
			// in Stone Form the energy is held, not spent
			boolean locked = pillarman.isStoneFormEnabled();
			SteelBars.renderStyled(guiGraphics.pose(), x, y, new BarLook(SteelBars.PILLARMAN, ratio).motion(motion).locked(locked));
			SteelBars.renderSocket(guiGraphics.pose(), x, y, locked ? SteelBars.Socket.LOCKED : SteelBars.Socket.NORMAL, 0, ICON,
					SteelBars.iconTint(ratio, locked), locked ? SteelBars.Crossbar.STEEL : SteelBars.Crossbar.NONE);
		}

		@Override
		protected void checkTooltip(double mouseX, double mouseY, DeltaTracker deltaTracker) {
			PillarmanData pillarman = getPillarmanData();
			Player player = Minecraft.getInstance().player;
			if (pillarman != null && player != null) {
				float maxEnergy = pillarman.getMaxEnergy(player);
				float ratio = maxEnergy > 0.0F ? Mth.clamp(pillarman.getEnergy() / maxEnergy, 0.0F, 1.0F) : 0.0F;
				MultiLineScreenTooltip tooltipText = (MultiLineScreenTooltip) this.tooltip.get();
				tooltipText.setTitle(Component.translatable("ripples_hud.energy_pillarman")
						.append(Component.literal(": "))
						.append(Component.literal(String.valueOf((int) pillarman.getEnergy())).withStyle(style -> style.withColor(Stamina.color(ratio))))
						.append(Component.literal("/" + (int) maxEnergy))
						.withStyle(ChatFormatting.BLACK));
			}
			super.checkTooltip(mouseX, mouseY, deltaTracker);
		}

		private PillarmanData getPillarmanData() {
			PlayerPower playerPower = ClientPowerCache.getPower(PowerClass.PLAYER_POWER);
			if (playerPower == null || playerPower.getPowerType() != ModPlayerPowers.PILLAR_MAN.get()) {
				return null;
			}
			return playerPower.getCurTypeData(ModPlayerPowers.PILLAR_MAN).orElse(null);
		}
	}

	
	public static class Finisher extends HudElement {
		public static final ResourceLocation[] BARS = FinisherRing.BARS;
		public static final ResourceLocation[] BARS_FULL = FinisherRing.BARS_FULL;
		public static final int HEAVY_FINISHER_COLOR = FinisherRing.HEAVY_FINISHER_COLOR;

		public Finisher(String name, int x0, int y0, int width, int height) {
			super(name, x0, y0, width, height);
		}

		public Finisher(String name, SnappingH snappingHorizontal, SnappingV snappingVertical,
				int xOffset, int yOffset, int width, int height) {
			super(name, snappingHorizontal, snappingVertical, xOffset, yOffset, width, height);
		}

		@Override
		public HudBox occupiedBox() {
			return CoreHudLayout.finisher(HudLayout.frame());
		}

		@Override
		protected void layoutSpec(HudSpec.Builder spec) {
			spec.relevant(CoreHudSpecs::hasStand);
		}

		@Override
		public void renderPreview(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			Minecraft mc = Minecraft.getInstance();
			float width = getWidth();
			float height = getHeight();
			float x = (guiGraphics.guiWidth() - 15) / 2 - width / 4;
			float y = (guiGraphics.guiHeight() - 15) / 2 - height / 4;
			int color = FinisherRing.tint(false);
			BlitFloat.blit(guiGraphics.pose(), mc, FinisherRing.fullRing(1, false), x, y, width, height, 0, color);
			BlitFloat.blitRadial(guiGraphics.pose(), mc, FinisherRing.fillRing(1), x, y, width, height, 0, 0, 0.5F, color);
		}

		@Override
		public boolean shouldRender() {
			if (hud.forContainerMenu.isTrue()) return false;
			StandEntity stand = ClientGlobals.playerStandEntity;
			// 1.16: only while the finisher mechanic is unlocked and the meter is not empty
			return stand != null && !ClientGlobals.isPlayerStandFullBodyUnsummoning()
					&& StandEntity.isFinisherMechanicUnlocked(stand.getUserPower())
					&& stand.getFinisherMeter() > 0;
		}
		
		@Override
		public void renderElement(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			Minecraft mc = Minecraft.getInstance();
			StandEntity stand = ClientGlobals.playerStandEntity;
			float partialTick = ClientUtil.partialTick(deltaTracker, false);
			float finisher = stand.getFinisherMeter(partialTick);
			
			int crosshairX = (guiGraphics.guiWidth() - 15) / 2;
			int crosshairY = (guiGraphics.guiHeight() - 15) / 2;
			
			float width = getWidth();
			float height = getHeight();
			float x = crosshairX - width / 4;
			float y = crosshairY - height / 4;
			// 1.16: the fill turns green once the heavy punch will be the finisher variation
			boolean heavyVariation = stand.willHeavyFinisherVariationFire();
			int color = FinisherRing.tint(heavyVariation);

			int fullFinishers = Mth.floor(finisher);
			if (fullFinishers > 0) {
				// the white ring drawn whole unless the heavy finisher will fire
				BlitFloat.blit(guiGraphics.pose(), mc, FinisherRing.fullRing(fullFinishers, heavyVariation),
						x, y, width, height, 0,
						color);
			}

			float finisherFill = Mth.frac(finisher);
			BlitFloat.blitRadial(guiGraphics.pose(), mc, FinisherRing.fillRing(fullFinishers),
					x, y, width, height, 0, 
					0, finisherFill, color);
		}
	}


	/**
	 * 1.16 ActionsOverlayGui.renderLeapIcon: an icon beside the hotbar, filled as the leap cooldown runs out, dim while no
	 * leap is possible; when it shows is the client's leapIcon setting.
	 */
	public static class Leap extends HudElement {
		public static final ResourceLocation TEXTURE = JojoMod.resLoc("textures/hud/leap.png");
		public static final int SIZE = 18;
		// 1.16 renderFilledIcon: rgb halved, alpha 0.75
		private static final int TRANSLUCENT_TINT = 0xBF7F7F7F;

		private record LeapState(int cooldown, int period, boolean canLeap, LeapSource source) {}

		// the owner: by default only while the leap recharges, fading out once full (LeapIconVisibility)
		private float alpha;
		private long lastMillis = -1;
		private static long leapMadeMillis = -1;

		public Leap(String name, int width, int height) {
			super(name, 0, 0, width, height);
		}

		/** The user's client has just leapt (InputHandler): the icon shows until the leap is recharged and possible again. */
		public static void onClientLeap() {
			leapMadeMillis = Util.getMillis();
		}

		@Override
		protected void layoutSpec(HudSpec.Builder spec) {
			spec.relevant(() -> getLeapState() != null);
		}

		@Override
		public void renderPreview(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			Minecraft mc = Minecraft.getInstance();
			int x = getX();
			int y = getY();
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			BlitFloat.blit(guiGraphics.pose(), mc, TEXTURE, x, y, SIZE, SIZE, 0, 0, 0, SIZE, SIZE, SIZE * 2, SIZE, BlitFloat.NO_TINT);
			float px = SIZE * 0.6F;
			BlitFloat.blit(guiGraphics.pose(), mc, TEXTURE, x, y + SIZE - px, SIZE, px, 0,
					SIZE, SIZE - px, SIZE, px, SIZE * 2, SIZE, BlitFloat.NO_TINT);
		}

		// in the attack indicator's slot beside the hotbar, on the main arm's side; the indicator, when it is on the hotbar,
		// moves it out of its way as the hotbar side's first element (CoreHudLayout.LEAP)
		@Override
		public void updateRectangle(int width, int height) {
			Minecraft mc = Minecraft.getInstance();
			int guiWidth = mc.getWindow().getGuiScaledWidth();
			int guiHeight = mc.getWindow().getGuiScaledHeight();
			boolean rightArm = mc.player == null || mc.player.getMainArm() == HumanoidArm.RIGHT;
			int x = StandUtil.leapIconX(guiWidth, rightArm, false);
			int y = guiHeight - 20;
			this.xOffsetL = x;
			this.xOffsetR = guiWidth - x - width;
			this.yOffsetU = y;
			this.yOffsetD = guiHeight - y - height;
			this.rectangle = new ScreenRectangle(new ScreenPosition(x, y), width, height);
		}

		// the power InputHandler.handleStandLeapInput leaps with: the open bar's, once unlocked; no icon with no bar open
		private static LeapState getLeapState() {
			InputHandler input = InputHandler.getInstance();
			StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
			PlayerPower playerPower = ClientPowerCache.getPower(PowerClass.PLAYER_POWER);
			LeapChoice.Pick pick = LeapChoice.pick(input != null ? input.leapBar() : LeapChoice.Bar.NONE,
					standPower != null && standPower.isLeapUnlocked(), playerPower != null && playerPower.isLeapUnlocked());
			return switch (pick) {
				case STAND -> new LeapState(standPower.getLeapCooldown(), standPower.getLeapCooldownPeriod(),
						standPower.canLeap(), LeapSource.STAND);
				case PLAYER_POWER -> new LeapState(playerPower.getLeapCooldown(), playerPower.getLeapCooldownPeriod(),
						playerPower.canLeap(), LeapSource.PLAYER_POWER);
				case NONE -> null;
			};
		}

		// 1.16 InputHandler.canPlayerLeap: not gliding, not slowed down, on the ground, the power can leap
		private static boolean canLeapNow(Player player, LeapState state) {
			if (!state.canLeap() || player.isFallFlying() || ModStatusEffects.isStunned(player)
					|| !LeapAccessPolicies.allowsHud(player, state.source())) {
				return false;
			}
			return InputHandler.leapOnGround(player) && walkSpeedMultiplier(player) >= 1;
		}

		// the walk speed multiplier InputHandler checks before a leap
		private static float walkSpeedMultiplier(Player player) {
			float multiplier = 1;
			EntityActionInstance playerAction = LivingComponentAction.getCurEntityAction(player);
			if (playerAction != null) {
				multiplier *= playerAction.userWalkSpeed;
			}
			EntityActionInstance playerStandPowerAction = LivingComponentAction.getCurEntityAction(player, PowerClass.STAND);
			if (playerStandPowerAction != null) {
				multiplier *= playerStandPowerAction.userWalkSpeed;
			}
			StandEntity stand = ClientGlobals.playerStandEntity;
			if (stand != null) {
				float standMultiplier = 1;
				EntityActionInstance standAction = LivingComponentAction.getCurEntityAction(stand);
				if (standAction != null) {
					standMultiplier *= standAction.userWalkSpeed;
				}
				multiplier *= stand.getUserWalkSpeed(standMultiplier);
			}
			return multiplier;
		}

		@Override
		public boolean shouldRender() {
			if (hud.forContainerMenu.isTrue()) return false;
			LeapState state = getLeapState();
			long now = Util.getMillis();
			long elapsed = lastMillis < 0 ? 0 : now - lastMillis;
			lastMillis = now;
			Player player = Minecraft.getInstance().player;
			if (state == null || player == null) {
				alpha = 0;
				return false;
			}
			float fill = StandUtil.leapIconFill(state.cooldown(), state.period());
			boolean afterLeap = LeapIconVisibility.afterLeap(leapMadeMillis < 0 ? -1 : now - leapMadeMillis,
					canLeapNow(player, state), fill);
			if (!afterLeap) {
				leapMadeMillis = -1;
			}
			alpha = LeapIconVisibility.alpha(ClientModSettings.getSettingsReadOnly().leapIcon, fill, afterLeap, alpha, elapsed);
			return alpha > 0;
		}

		@Override
		public void renderElement(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			Minecraft mc = Minecraft.getInstance();
			LeapState state = getLeapState();
			if (state == null || mc.player == null) {
				return;
			}
			int x = getX();
			int y = getY();
			float fill = StandUtil.leapIconFill(state.cooldown(), state.period());
			boolean translucent = !canLeapNow(mc.player, state);
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			BlitFloat.blit(guiGraphics.pose(), mc, TEXTURE,
					x, y, SIZE, SIZE, 0,
					0, 0, SIZE, SIZE, SIZE * 2, SIZE,
					RGBUtil.scaleAlpha(BlitFloat.NO_TINT, alpha));
			// filled from the bottom up
			float px = SIZE * fill;
			if (px > 0) {
				BlitFloat.blit(guiGraphics.pose(), mc, TEXTURE,
						x, y + SIZE - px, SIZE, px, 0,
						SIZE, SIZE - px, SIZE, px, SIZE * 2, SIZE,
						RGBUtil.scaleAlpha(translucent ? TRANSLUCENT_TINT : BlitFloat.NO_TINT, alpha));
			}
		}
	}


	public static class StandRange extends HudElement {
		private int distanceWidth = -1;
		private int strengthWidth = -1;
		private int percentageWidth;
		private int lineHeight;

		public StandRange(String name, int x0, int y0, int width, int height) {
			super(name, x0, y0, width, height);
		}

		public StandRange(String name, SnappingH snappingHorizontal, SnappingV snappingVertical,
				int xOffset, int yOffset, int width, int height) {
			super(name, snappingHorizontal, snappingVertical, xOffset, yOffset, width, height);
		}

		// before it ever drew, the box of its widest common text
		@Override
		public HudBox occupiedBox() {
			if (distanceWidth < 0) {
				Font font = Minecraft.getInstance().font;
				return CoreHudLayout.standRange(font.width(PREVIEW_DISTANCE), false, UiLook.classic());
			}
			return super.occupiedBox();
		}

		private static final Component PREVIEW_DISTANCE = Component.literal("12.34 m");

		@Override
		protected void layoutSpec(HudSpec.Builder spec) {
			spec.relevant(CoreHudSpecs::hasStand);
		}

		@Override
		public void renderPreview(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			HudBox box = occupiedBox();
			guiGraphics.drawString(Minecraft.getInstance().font, PREVIEW_DISTANCE, box.x(), box.y(), 0xFFFFFFFF);
		}

		@Override
		public boolean shouldRender() {
			if (hud.forContainerMenu.isTrue()) return false;
			StandEntity stand = ClientGlobals.playerStandEntity;
			return stand != null && !ClientGlobals.isPlayerStandFullBodyUnsummoning() && stand.isManuallyControlled();
		}

		private StandRangeLayout fittedLayout(int viewportWidth) {
			// Raw bounds retain the preferred position when the viewport becomes wide again.
			return StandRangeLayout.place(rectangle.left(), rectangle.top(), viewportWidth, lineHeight,
					distanceWidth, strengthWidth, percentageWidth);
		}

		@Override
		public ScreenRectangle getRectangle() {
			if (distanceWidth < 0) return rectangle;
			StandRangeLayout layout = fittedLayout(Minecraft.getInstance().getWindow().getGuiScaledWidth());
			return new ScreenRectangle(layout.x(), layout.y(), layout.width(), layout.height());
		}

		@Override public int getX() { return getRectangle().left(); }
		@Override public int getY() { return getRectangle().top(); }
		@Override public int getWidth() { return getRectangle().width(); }
		@Override public int getHeight() { return getRectangle().height(); }
		
		@Override
		public void renderElement(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
			StandEntity stand = ClientGlobals.playerStandEntity;
			// 1.16 ActionsOverlayGui: stand.distanceTo(player), the measure the strength decay takes
			double distance = stand.distanceTo(stand.getUser());
			double damageFactor = stand.rangeEfficiency;
			Font font = Minecraft.getInstance().font;

			Component distanceString = Component.literal(String.format("%.2f m", distance));
			Component percentage = damageFactor < 1 ? Component.literal(String.format("%.2f%%", damageFactor * 100F)) : null;
			Component strength = percentage != null
					? Component.translatable("jojo_ripples.overlay.stand_strength", percentage.getString()) : null;
			distanceWidth = font.width(distanceString);
			strengthWidth = strength != null ? font.width(strength) : -1;
			percentageWidth = percentage != null ? font.width(percentage) : 0;
			lineHeight = font.lineHeight;
			updateRectangle(Math.max(distanceWidth, strengthWidth),
					lineHeight + (strength != null ? StandRangeLayout.LINE_STEP : 0));
			StandRangeLayout layout = fittedLayout(guiGraphics.guiWidth());
			guiGraphics.drawString(font, distanceString, layout.x(), layout.y(), 0xFFFFFFFF);
			if (strength != null) {
				guiGraphics.drawString(font, layout.percentageOnly() ? percentage : strength,
						layout.strengthX(distanceWidth), layout.strengthY(), 0xFF4040);
			}
		}
	}
	
}
