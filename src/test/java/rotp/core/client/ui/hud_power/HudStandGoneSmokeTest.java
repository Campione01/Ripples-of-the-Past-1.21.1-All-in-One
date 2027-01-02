package rotp.core.client.ui.hud_power;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.SharedConstants;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.neoforged.fml.loading.LoadingModList;
import rotp.core.client.ClientGlobals;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.ui.hud_layout.HudFrameState;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_power.PowerHud.AbilityHud;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.UiStyle;
import rotp.core.mechanics.resolve.ResolveCounter;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

/**
 * gnetum draws the HUD spread over several frames, so client ticks pass between the question whether an element shows
 * (AbilityHud.isElementShown keeps the answer until the HUD's next frame) and its drawing. The Stand that went in between,
 * its user or its power is not drawn, and the game does not crash on it. No window and no OpenGL: the canvas stops at the
 * first thing drawn on it.
 */
public final class HudStandGoneSmokeTest {
	private static final List<String> FAILURES = new ArrayList<>();
	private static ClientModSettings.Settings settings;
	private static Canvas canvas;
	private static FixturePlayer player;
	private static FixtureStand stand;
	private static FixturePower power;
	private static FixtureInput input;
	private static AbilityHud hud;

	private HudStandGoneSmokeTest() {}

	public static void main(String[] args) throws Exception {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		client();
		for (UiStyle style : UiStyle.values()) {
			settings.uiStyle = style;
			String look = " (" + style + ")";
			standOut();
			Runnable standGone = () -> ClientGlobals.playerStandEntity = null;
			check("the finisher ring, the Stand gone" + look, hud.finisherBar, standGone);
			check("the Stand's distance, the Stand gone" + look, hud.standRange, standGone);
			check("the Stand's distance, the Stand's user gone" + look, hud.standRange, () -> stand.user = null);
			Runnable standLost = () -> power.holdsStand = false;
			Runnable powerGone = () -> setCachedPower(null);
			check("the Resolve bar, the Stand lost" + look, hud.resolveBar, standLost);
			check("the Resolve bar, no power" + look, hud.resolveBar, powerGone);
			check("the stamina bar, the Stand lost" + look, hud.staminaBar, standLost);
			check("the stamina bar, no power" + look, hud.staminaBar, powerGone);
			// the mini bar shows while the Stand's own bar is out of sight
			input.standBarOpen = false;
			check("the stamina mini bar, the Stand lost" + look, hud.staminaMiniBar, standLost);
			check("the stamina mini bar, no power" + look, hud.staminaMiniBar, powerGone);
		}
		if (!FAILURES.isEmpty()) {
			throw new AssertionError(FAILURES.size() + " failed:\n" + String.join("\n", FAILURES));
		}
		System.out.println("HudStandGoneSmokeTest passed");
	}

	/** The element shows and draws while all is there; then {@code goes} happens, as in a tick, and the HUD's round goes on. */
	private static void check(String what, HudElement element, Runnable goes) {
		boolean standBarOpen = input.standBarOpen;
		PowerHud.prepareFrame();
		HudLayout.beginFrame(HudFrameState.plain(Canvas.WIDTH, Canvas.HEIGHT, 2, text -> TextWidths.WIDTH));
		require(hud.isElementShown(element), "Fixture: does not show with the Stand there: " + what);
		require(draws(() -> element.render(canvas, DeltaTracker.ZERO)), "Fixture: draws nothing with the Stand there: " + what);

		goes.run();
		require(hud.isElementShown(element), "Fixture: the answer was not kept: " + what);
		try {
			if (draws(() -> element.render(canvas, DeltaTracker.ZERO))) {
				FAILURES.add(what + ": drawn all the same");
			}
			// with the chat open the mouse is there too, and the element's tooltip is made
			else if (draws(() -> element.render(canvas, DeltaTracker.ZERO, 0, 0))) {
				FAILURES.add(what + ": drawn all the same with the mouse over the HUD");
			}
		}
		catch (NullPointerException crash) {
			FAILURES.add(what + ": crashed the game, " + crash.getMessage() + " at " + crash.getStackTrace()[0]);
		}
		standOut();
		input.standBarOpen = standBarOpen;
	}

	private static boolean draws(Runnable render) {
		try {
			render.run();
			return false;
		}
		catch (DrawRequested drawn) {
			return true;
		}
	}

	private static void standOut() {
		stand.user = player;
		ClientGlobals.playerStandEntity = stand;
		power.holdsStand = true;
		setCachedPower(power);
		input.standBarOpen = true;
	}

	private static void setCachedPower(StandPower standPower) {
		try {
			set(ClientPowerCache.class, null, "powersCache", new Power<?>[] { standPower, null });
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void client() throws ReflectiveOperationException {
		Window window = allocate(Window.class);
		set(Window.class, window, "guiScaledWidth", Canvas.WIDTH);
		set(Window.class, window, "guiScaledHeight", Canvas.HEIGHT);
		Options options = allocate(Options.class);
		set(Options.class, options, "screenEffectScale", new OptionInstance<>("test.screen_effects", OptionInstance.noTooltip(),
				(caption, value) -> caption, OptionInstance.UnitDouble.INSTANCE, 1.0, value -> {}));
		Minecraft mc = allocate(Minecraft.class);
		set(Minecraft.class, null, "instance", mc);
		set(Minecraft.class, mc, "window", window);
		set(Minecraft.class, mc, "options", options);
		set(Minecraft.class, mc, "font", allocate(TextWidths.class));
		player = allocate(FixturePlayer.class);
		player.level = allocate(ClientLevel.class);
		mc.player = player;

		settings = new ClientModSettings.Settings();
		ClientModSettings holder = allocate(ClientModSettings.class);
		set(ClientModSettings.class, holder, "settings", settings);
		set(ClientModSettings.class, null, "instance", holder);

		input = new FixtureInput();
		set(InputHandler.class, null, "instance", input);
		power = allocate(FixturePower.class);
		power.type = allocate(FixtureType.class);
		power.resolveCounter = new ResolveCounter() {
			@Override
			public float getResolveModeTimerRatio(StandPower stand, float partialTick) {
				return 1;
			}
		};
		stand = allocate(FixtureStand.class);
		stand.rangeEfficiency = 1;
		canvas = allocate(Canvas.class);
		hud = PowerHud.abilityHUDInstance = new AbilityHud();
		// what the client's ticks have brought by the time the bar draws
		Field flow = PowerHud.Stamina.class.getDeclaredField("flow");
		flow.setAccessible(true);
		((StaminaFlow) flow.get(hud.staminaBar)).tick(0.5F, StaminaFlow.NO_RESOLVE, false);
	}

	private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field instance = unsafe.getDeclaredField("theUnsafe");
		instance.setAccessible(true);
		return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(instance.get(null), type));
	}

	private static void set(Class<?> type, Object target, String name, Object value) throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}

	private static final class DrawRequested extends RuntimeException {}

	/** Never constructed, only allocated, as all that follow but the input. */
	private static final class Canvas extends GuiGraphics {
		private static final int WIDTH = 640;
		private static final int HEIGHT = 400;
		private static final StackWalker CALLER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

		private Canvas() {
			super(null, null);
		}

		@Override
		public int guiWidth() {
			return WIDTH;
		}

		@Override
		public int guiHeight() {
			return HEIGHT;
		}

		@Override
		public boolean containsPointInScissor(int x, int y) {
			return true;
		}

		// the layout moves the pose of an element that makes room for another, which draws nothing yet
		@Override
		public PoseStack pose() {
			if (CALLER.getCallerClass() == HudLayout.class) {
				return new PoseStack();
			}
			throw new DrawRequested();
		}

		@Override
		public int drawString(Font font, Component text, int x, int y, int color) {
			throw new DrawRequested();
		}
	}

	private static final class TextWidths extends Font {
		private static final int WIDTH = 36;

		private TextWidths() {
			super(null, false);
		}

		@Override
		public int width(String text) {
			return WIDTH;
		}

		@Override
		public int width(FormattedText text) {
			return WIDTH;
		}

		@Override
		public int width(FormattedCharSequence text) {
			return WIDTH;
		}
	}

	private static final class FixturePlayer extends LocalPlayer {
		private ClientLevel level;

		private FixturePlayer() {
			super(null, null, null, null, null, false, false);
		}

		@Override
		public Level level() {
			return level;
		}

		@Override
		public boolean isSpectator() {
			return false;
		}

		@Override
		public HumanoidArm getMainArm() {
			return HumanoidArm.RIGHT;
		}

		@Override
		public Map<Holder<MobEffect>, MobEffectInstance> getActiveEffectsMap() {
			return Map.of();
		}
	}

	/** The Stand's own bar, open or not. */
	private static final class FixtureInput extends InputHandler {
		private boolean standBarOpen;
		private final ClientControlScheme standBar = new ClientControlScheme() {
			@Override
			public boolean hasAbility(Predicate<AbilityControlsEntry> condition) {
				return true;
			}
		};

		private FixtureInput() {
			standBar.powerClassCosmetic = PowerClass.STAND;
		}

		@Override
		public ClientControlScheme getActiveControlScheme() {
			return standBarOpen ? standBar : null;
		}
	}

	private static final class FixturePower extends StandPower {
		private FixtureType type;
		private boolean holdsStand;

		private FixturePower() {
			super(null);
		}

		@Override
		public LivingEntity getUser() {
			return null;
		}

		@Override
		public StandType getPowerType() {
			return holdsStand ? type : null;
		}

		@Override
		public boolean hasPower() {
			return holdsStand;
		}

		@Override
		public boolean isSummoned() {
			return holdsStand;
		}

		// made without its constructor, so it has no meter to keep
		@Override
		public float getKeptFinisherMeter() {
			return 0;
		}

		@Override
		public boolean usesResolve() {
			return holdsStand;
		}

		@Override
		public int getResolveLevel() {
			return holdsStand ? 1 : 0;
		}

		@Override
		public boolean usesStamina() {
			return holdsStand;
		}

		@Override
		public float getStamina() {
			return holdsStand ? 500 : 0;
		}

		@Override
		public float getMaxStamina() {
			return holdsStand ? 1000 : 0;
		}

		@Override
		public float getStaminaRatio() {
			return holdsStand ? 0.5F : 0;
		}

		@Override
		public float getStaminaRatio(float partialTick) {
			return getStaminaRatio();
		}

		@Override
		public boolean isLeapUnlocked() {
			return false;
		}
	}

	private static final class FixtureType extends StandType {
		private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("test", "stand");

		private FixtureType() {
			super(null, null, ID);
		}

		@Override
		public ResourceLocation getId() {
			return ID;
		}
	}

	/** Steered by its user, with a finisher building up. */
	private static final class FixtureStand extends StandEntity {
		private LivingEntity user;

		private FixtureStand() {
			super(null, null);
		}

		@Override
		public LivingEntity getUser() {
			return user;
		}

		@Override
		public StandPower getUserPower() {
			return power;
		}

		@Override
		public boolean isManuallyControlled() {
			return true;
		}

		// no closing move of a whole Stand to ask about
		@Override
		public boolean isArmsOnlyMode() {
			return true;
		}

		@Override
		public float getFinisherMeter() {
			return 0.5F;
		}

		@Override
		public float getFinisherMeter(float partialTick) {
			return getFinisherMeter();
		}

		@Override
		public boolean willHeavyFinisherVariationFire() {
			return false;
		}

		@Override
		public float distanceTo(Entity entity) {
			return entity.isSpectator() ? 0 : 3;
		}
	}
}
