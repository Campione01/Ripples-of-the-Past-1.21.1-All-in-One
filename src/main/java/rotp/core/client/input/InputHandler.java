package rotp.core.client.input;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Queue;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.apache.commons.lang3.mutable.MutableInt;
import org.jetbrains.annotations.ApiStatus;
import org.lwjgl.glfw.GLFW;

import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.stand.UsableWithStandOutItems;
import rotp.core.api.stand.ZeroingSpectatorAccess;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.client.ClientGlobals;
import rotp.core.impl.stands.crazydiamond.client.MisshapenControls;
import rotp.core.impl.stands.hierophant.HierophantPuppetAbility;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.ClientTickHandler;
import rotp.core.client.input.clickhold.AmbiguousKeyPress;
import rotp.core.client.input.controlscheme.AllControlSchemes;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.input.controlscheme.ClientControlScheme.AbilityControlsEntry;
import rotp.core.client.input.controlscheme.ClientControlScheme.Hotbar;
import rotp.core.client.input.controlscheme.ClientControlScheme.HotbarSlot;
import rotp.core.client.input.controlscheme.ClientControlScheme.PressBindings;
import rotp.core.client.input.controlscheme.ClientInputBind;
import rotp.core.client.input.controlscheme.HotbarSelectionRules;
import rotp.core.client.input.controlscheme.ScreenHeldAbilities;
import rotp.core.client.input.controlscheme.VariationKey;
import rotp.core.client.input.controlscheme.VariationKey.HeldModifiers;
import rotp.core.client.input.controlscheme.VariationKey.InputModifier;
import rotp.core.client.input.controlscheme.WheelPressRules;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.ui.AbilitySelectionWheel;
import rotp.core.client.ui.BarSelectionWheel;
import rotp.core.client.ui.ScreenLetsUseWASD;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.client.ui.screen_jojomenu.ControlSchemeEditorInput;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.config.client.ClientModSettings;
import rotp.core.event.client.PreKeyInputEvent;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.item.KnifeItem;
import rotp.core.item.StoneMaskItem;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.network.NetworkPayloadValidation;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.network.c2s.ClNoParamsPacket;
import rotp.core.network.c2s.ClNoParamsPacket.PacketType;
import rotp.core.powersystem.Moveset;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.powersystem.standpower.type.StandAwayMouseButtons;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.UsableInHand;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.enums.Direction2D;
import rotp.core.util.mod.IPlayerLeap;
import rotp.core.impl.powers.hamon.ClHamonDoubleShiftPressPacket;
import rotp.core.impl.powers.hamon.ClHamonMeditationPacket;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.entity.LeavesGliderEntity;
import rotp.core.customobjects.RoadRollerEntity;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.InputConstants.Key;

import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.Input;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

public class InputHandler {
	private static InputHandler instance;
	private final Minecraft mc = Minecraft.getInstance();
	
	public static final ClientKey LMB = ClientKey.make(InputConstants.Type.MOUSE, InputConstants.MOUSE_BUTTON_LEFT);
	public static final ClientKey RMB = ClientKey.make(InputConstants.Type.MOUSE, InputConstants.MOUSE_BUTTON_RIGHT);
	public static final ClientKey MMB = ClientKey.make(InputConstants.Type.MOUSE, InputConstants.MOUSE_BUTTON_MIDDLE);
	private static final ClientKey F3 = ClientKey.make(InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F3);
	
	public static void init(RegisterKeyMappingsEvent event) {
		if (instance == null) {
			instance = new InputHandler();
			instance.registerBindings(event);
			NeoForge.EVENT_BUS.register(instance);
		}
	}
	
	public static InputHandler getInstance() {
		return instance;
	}
	
	public VanillaKeybinds vanillaKeybinds;
	@Nullable public static ClientKey lastActionKey;
	private final DoubleShiftDetector hamonDoubleShift = new DoubleShiftDetector();
	private final LeapChoice.JumpLatch leapJumpLatch = new LeapChoice.JumpLatch();

	private void registerBindings(RegisterKeyMappingsEvent event) {
		this.vanillaKeybinds = VanillaKeybinds.register(event);
	}
	
	public static boolean inputsDisabled;

	/** An open screen leaves no ability active, except the selection wheel: which keys reach one there, {@link #keyReachesAbilities} says. */
	public static boolean screenHoldsAbilities() {
		Screen screen = Minecraft.getInstance().screen;
		return screen != null && !(screen instanceof AbilitySelectionWheel);
	}

	private boolean screenHeldAbilities;

	/** As soon as a screen that held the abilities is gone, their states are computed again (ScreenHeldAbilities). */
	private void refreshAbilityStatesIfScreenLetGo() {
		boolean held = screenHoldsAbilities();
		if (ScreenHeldAbilities.mustRecompute(screenHeldAbilities, held)) {
			ClientPowerCache.recomputeAvailableAbilities();
		}
		screenHeldAbilities = held;
	}

	private boolean keyReachesAbilities(ClientKey key, HeldModifiers heldModifiers) {
		ClientInputBind wheelUseKey = mc.screen instanceof AbilitySelectionWheel wheel ? wheel.abilities.useAbilityKey : null;
		return HotbarSelectionRules.keyReachesAbilities(mc.screen instanceof AbilitySelectionWheel,
				wheelUseKey != null && wheelUseKey.keyMatches(key, heldModifiers));
	}


	@SubscribeEvent
	public void handleKeyBindingsPost(ClientTickEvent.Post event) {
		forgetModifiersOnFocusLoss();
		AllControlSchemes.followVariationKey();
		syncVariationKey(false);
		ExtraRowControls.row();
		// a page has opened since the press, which the game forgets then: it must not act when the page closes
		if (mc.screen != null) {
			summonPressedWithVariation = false;
		}
		keepHotbarSelectionsOnUsableSlots();
		vanillaKeybinds.handleTick();
		tickOwnStandRecall();
		tickStandLeavingForArms();
		tickWholeStandInArmsMode();
		tickArmsModeChange();
		discardBlockedPresses();
		tickReleaseEventQueue();
		tickPendingReleaseUse();
		tickKeyPressIndication();
		for (ClientKey replayed : rawMouseClicks.endTick()) {
			input(replayed, InputConstants.RELEASE, 0);
		}
	}

	/** The mouse buttons' raw presses of this client tick and the vanilla clicks replayed as presses (StandVanillaClickInput). */
	final RawMouseClicks<ClientKey> rawMouseClicks = new RawMouseClicks<>();
	
	private void tickPendingReleaseUse() {
		if (pendingReleaseUse.isEmpty()) {
			return;
		}
		var iter = pendingReleaseUse.iterator();
		while (iter.hasNext()) {
			PendingHotbarUse pending = iter.next();
			if (blockedSelection(pending.hotbar)) {
				iter.remove();
				continue;
			}
			// The ability selection wheel closes on its own render, and on the tick it does the selected ability can
			// still be flagged inactive client-side - resolving it then finds nothing, which is why this waits for it
			// to become usable instead of firing once and hoping.
			if (mc.screen == null && isSelectedAbilityUsable(pending.hotbar)) {
				useSelectedHotbarAbility(pending.hotbar);
				iter.remove();
			}
			else if (++pending.waitedTicks >= PENDING_RELEASE_USE_TICKS) {
				iter.remove();
			}
		}
	}
	
	/**
	 * Abilities come and go with their unlocks and their context (a nugget in the Stand's hand), so a selected slot can run
	 * out of anything to use. A container menu shows its own slots: its selection stays for when it closes.
	 */
	private void keepHotbarSelectionsOnUsableSlots() {
		if (mc.player == null || mc.screen != null && !(mc.screen instanceof AbilitySelectionWheel)) {
			return;
		}
		ClientControlScheme controlScheme = getActiveControlScheme();
		if (controlScheme != null) {
			for (Hotbar hotbar : controlScheme.getCurGroup().hotbars) {
				hotbar.keepSelectionOnUsableSlot();
			}
		}
	}

	private boolean blockedSelection(Hotbar hotbar) {
		if (!TimeStopRestrictions.isHeldByAbsoluteStop(mc.player)) return false;
		HotbarSlot slot = hotbar.getSelected();
		AbilityConditionCheck selected = slot != null ? slot.selectableAbility() : null;
		return selected == null || TimeStopRestrictions.blocksAbility(mc.player, selected.ability);
	}

	/** Whether the hotbar's selected ability would resolve to something usable right now. */
	private boolean isSelectedAbilityUsable(Hotbar hotbar) {
		HotbarSlot slot = hotbar.getSelected();
		if (slot == null || slot.selectableAbility() == null) {
			return false;
		}
		var binds = slot.getBinds();
		List<AbilityControlsEntry> clickBound = binds.getAll(binds.resolveModifier(getHeldModifiers()), InputMethod.CLICK);
		if (clickBound.isEmpty()) {
			return false;
		}
		CurInput probe = CurInput.instance;
		probe.reset();
		ClientControlScheme.setPrioritizedAbility(probe.clickAbility, clickBound,
				inputState -> AbilityInputState.isInputActive(inputState, PowerHud.isInContainerScreen()));
		boolean usable = probe.clickAbility.curActiveAbility != null;
		probe.reset();
		return usable;
	}
	
	private static final class PendingHotbarUse {
		private final Hotbar hotbar;
		private int waitedTicks;
		
		private PendingHotbarUse(Hotbar hotbar) {
			this.hotbar = hotbar;
		}
	}

	@SubscribeEvent
	public void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		clearDisconnectedInputState();
	}

	private void clearDisconnectedInputState() {
		TemporalSuspensionClientState.clear();
		ExtraRowControls.clear();
		clearSpectatorZeroingControls();
		clearDisconnectCollections(
				_heldKeys,
				keyReleaseEventQueue,
				_recentlyPressed,
				modifiersQueue,
				hotbarsSelection,
				toggledHotbarsSelection);
		pendingReleaseUse.clear();
		rawMouseClicks.clear();
		keysPressedWithAbility.clear();
		hamonDoubleShift.reset();
		leapJumpLatch.reset();
		variationKeySent = false;
		StandManualInput.setClientVariationKey(false);
		lastActionKey = null;
		inputsDisabled = false;
		curPowerClassToggle = null;
		standHudClosedWhileOut = false;
		standToggledWithStandOut = false;
		standArmsMode = false;
		standLeavesForArmsTicks = 0;
		summonPressedWithVariation = false;
		ownStandRecalling = false;
		ownStand = null;
		hotbarsSelectionTimestamp = 0.0F;
	}

	@ApiStatus.Internal
	public static void clearDisconnectCollections(
			Map<?, ?> heldKeys,
			Queue<?> releaseQueue,
			Map<?, ?> recentlyPressed,
			List<?> modifiers,
			Map<?, ?> hotbarSelections,
			Set<?> toggledHotbarSelections) {
		heldKeys.clear();
		releaseQueue.clear();
		recentlyPressed.clear();
		modifiers.clear();
		hotbarSelections.clear();
		toggledHotbarSelections.clear();
	}
	
	@SubscribeEvent(priority = EventPriority.HIGH)
	public void onFrameUpdate(RenderFrameEvent.Pre event) {
		forgetModifiersOnFocusLoss();
		refreshAbilityStatesIfScreenLetGo();
		if (!ClientModSettings.getSettingsReadOnly().toggleDisableHotbars) {
			// a variation key set on this key must not turn off what it is held for
			inputsDisabled = !vanillaKeybinds.disableHUDControls.getKey().equals(vanillaKeybinds.variationKey.getKey())
					&& _heldKeys.containsKey(ClientKey.fromVanillaKeybind(vanillaKeybinds.disableHUDControls));
		}
		
		float tickDelta = mc.getTimer()/*getDeltaTracker()*/.getRealtimeDeltaTicks();
		frameUpdateHeldKeys(tickDelta);
	}


	// a key pressed over a container screen, until everybody who may be typing there has had it (handleContainerKey)
	@Nullable private ClientKey containerPress;
	// the same, once only its character can still be somebody's text
	@Nullable private ClientKey typedPress;

	@SubscribeEvent(priority = EventPriority.LOW)
	public void handleKeyInput(PreKeyInputEvent event) {
		containerPress = null;
		typedPress = null;
		if (mc.getConnection() == null) return;

		InputConstants.Type keyType;
		int keyCode;
		if (event.getKey() == -1) {
			keyType = InputConstants.Type.SCANCODE;
			keyCode = event.getScanCode();
		}
		else {
			keyType = InputConstants.Type.KEYSYM;
			keyCode = event.getKey();
		}
		ClientKey key = ClientKey.make(keyType, keyCode);
		if (BarWheelKey.onInput(this, key, event.getAction())) {
			event.setCanceled(true);
			return;
		}
		if (event.getAction() == InputConstants.PRESS && PowerHud.isInContainerScreen()) {
			containerPress = key;
			return;
		}
		handleInputEvent(key, event.getAction(), event.getModifiers(), event);
	}

	/**
	 * A key pressed over a container screen is an ability key only when nobody takes it as text. A field that another mod
	 * draws over the screen has taken the press by now, and a taken press never comes here. A field in the screen's own
	 * code answers to that screen alone ({@link ScreenLetsUseWASD#mayHideTextField}): there the press, and then its
	 * character, must first come back from the screen.
	 */
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public void handleContainerKey(ScreenEvent.KeyPressed.Pre event) {
		if (!ScreenLetsUseWASD.mayHideTextField(event.getScreen())) {
			pressOverContainer(event.getModifiers(), event);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public void handleContainerKey(ScreenEvent.KeyPressed.Post event) {
		if (typesCharacter(event.getKeyCode(), event.getModifiers())) {
			typedPress = containerPress;
			containerPress = null;
		}
		else {
			pressOverContainer(event.getModifiers(), event);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public void handleContainerKey(ScreenEvent.CharacterTyped.Post event) {
		ClientKey press = typedPress;
		typedPress = null;
		if (press != null) {
			takeInput(press, InputConstants.PRESS, event.getModifiers());
		}
	}

	private void pressOverContainer(int modifiers, ICancellableEvent event) {
		ClientKey press = containerPress;
		containerPress = null;
		if (press != null) {
			handleInputEvent(press, InputConstants.PRESS, modifiers, event);
		}
	}

	// Ctrl alone turns a letter into a command; Ctrl with Alt is AltGr, which types. The keypad types while NumLock is on, and
	// no event tells whether it is: with it off a key of the keypad waits for its character in vain.
	private static boolean typesCharacter(int keyCode, int modifiers) {
		boolean letter = keyCode >= GLFW.GLFW_KEY_SPACE && keyCode <= GLFW.GLFW_KEY_WORLD_2;
		boolean keypad = keyCode >= GLFW.GLFW_KEY_KP_0 && keyCode <= GLFW.GLFW_KEY_KP_EQUAL && keyCode != GLFW.GLFW_KEY_KP_ENTER;
		return (letter || keypad) && ((modifiers & GLFW.GLFW_MOD_CONTROL) == 0 || (modifiers & GLFW.GLFW_MOD_ALT) != 0);
	}
	
	@SubscribeEvent(priority = EventPriority.LOW)
	public void handleMouseInput(InputEvent.MouseButton.Pre event) {
		if (mc.getConnection() == null) return;

		// lane MISHEAL (R772.1): misshapen arms swap the Stand's LMB and RMB rows, as 1.16's rebound keys did
		ClientKey button = ClientKey.make(InputConstants.Type.MOUSE,
				MisshapenControls.routeRawMouseButton(event.getButton(), event.getAction()));
		if (BarWheelKey.onInput(this, button, event.getAction())) {
			event.setCanceled(true);
			return;
		}
		switch (event.getAction()) {
			case InputConstants.PRESS -> rawMouseClicks.rawPress(button);
			case InputConstants.RELEASE -> rawMouseClicks.rawRelease(button);
		}
		boolean wheelBefore = mc.screen instanceof AbilitySelectionWheel;
		handleInputEvent(button, event.getAction(), event.getModifiers(), event);
		// vanilla hands the press on to the screen open now: the wheel this press opened would take it as a pick and close
		if (WheelPressRules.endsOpeningPress(event.getAction(), wheelBefore, mc.screen instanceof AbilitySelectionWheel)) {
			event.setCanceled(true);
		}
	}
	
	public void handleInputEvent(ClientKey key, int action, int modifiers, ICancellableEvent event) {
		if (takeInput(key, action, modifiers)) {
			event.setCanceled(true);
		}
	}

	// F3 with a key is a combination of the game's debug screen (G: the chunk borders), heard while no screen is open. Taken from
	// the game, or answered with a screen (C: the ability wheel), it is lost, and F3 opens the debug screen as it is let go.
	boolean isDebugCombination(ClientKey key) {
		return mc.screen == null && key.type == InputConstants.Type.KEYSYM && !key.equals(F3)
				&& InputConstants.isKeyDown(mc.getWindow().getWindow(), GLFW.GLFW_KEY_F3);
	}

	private boolean takeInput(ClientKey key, int action, int modifiers) {
		// typed into a container screen's text field, or pressed with F3, a key is no ability key; a release still ends what it held
		boolean notOurs = action == InputConstants.PRESS && (isDebugCombination(key)
				|| key.type != InputConstants.Type.MOUSE && ScreenLetsUseWASD.isTyping(mc.screen));
		boolean taken = !notOurs && input(key, action, modifiers);

		Key vanillaKey = key.getVanillaKey();
		if (action == InputConstants.PRESS && !notOurs && !taken && vanillaKey != null && mc.screen == null
				&& vanillaKeybinds.summonStand.isActiveAndMatches(vanillaKey)) {
			summonPressedWithVariation = getHeldModifiers().variationHeld();
		}
		if (vanillaKey != null) {
			switch (action) {
				case InputConstants.PRESS -> addKeyModifier(vanillaKey);
				case InputConstants.RELEASE -> removeKeyModifier(vanillaKey);
			}
		}
		return taken;
	}
	
	
	protected boolean shouldQueueInput() {
		return !(mc.screen == null || PowerHud.isInContainerScreen() || mc.screen instanceof AbilitySelectionWheel);
	}
	
	protected void tickReleaseEventQueue() {
		if (!keyReleaseEventQueue.isEmpty() && mc.getConnection() != null
				&& (!shouldQueueInput() || TimeStopRestrictions.isHeldByAbsoluteStop(mc.player))) {
			for (DelayedInput keyRelease : keyReleaseEventQueue) {
				input(keyRelease.key, keyRelease.action, keyRelease.modifiers);
			}
			keyReleaseEventQueue.clear();
		}
	}
	
	public static record DelayedInput(ClientKey key, int action, int modifiers) {}
	
	private Queue<DelayedInput> keyReleaseEventQueue = new ArrayDeque<>();

	
	@SubscribeEvent(priority = EventPriority.HIGH)
	public void handleMouseScroll1(InputEvent.MouseScrollingEvent event) {
		if (mc.getConnection() == null) return;
		if (mc.screen != null) return;
		if (hotbarScroll(event.getScrollDeltaY())) {
			event.setCanceled(true);
		}
	}
	
	@SubscribeEvent(priority = EventPriority.HIGH)
	public void handleMouseScrollWithWheelOpened(ScreenEvent.MouseScrolled.Pre event) {
		if (mc.getConnection() == null) return;
		if (hotbarScroll(event.getScrollDeltaY())) {
			event.setCanceled(true);
		}
	}
	
	
	public PowerClass<?> curPowerClassToggle = null;
	private boolean standHudClosedWhileOut;
	private boolean standToggledWithStandOut;
	private boolean standArmsMode;
	private boolean ownStandRecalling;
	// the Stand the server last told of: a respawn, a rewind's too, makes a new player who holds none yet
	@Nullable
	private StandType ownStand;

	public NoSummonStandType.StandHud getStandHud() {
		return new NoSummonStandType.StandHud(curPowerClassToggle, standHudClosedWhileOut, standToggledWithStandOut,
				standArmsMode && curPowerClassToggle == PowerClass.STAND);
	}

	public void setStandHud(NoSummonStandType.StandHud hud) {
		curPowerClassToggle = hud.toggle();
		standHudClosedWhileOut = hud.closedWhileOut();
		standToggledWithStandOut = hud.toggledWithStandOut();
		standArmsMode = hud.armsMode();
		if (!standArmsMode) {
			// a Stand called back within the wait is out again, and the next press for the mode has to recall it
			standLeavesForArmsTicks = 0;
		}
	}

	public boolean isStandHudClosedWhileOut() {
		return standHudClosedWhileOut;
	}

	public boolean isOwnStandOut() {
		StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
		return standPower != null && isStandSummonedForDefaultControls(standPower);
	}

	/** Whether the own Stand is out with its body, not its arms alone, and is not leaving for the arms' mode. */
	private boolean isWholeOwnStandOut() {
		StandPower power = ClientPowerCache.getPower(PowerClass.STAND);
		StandEntity stand = power != null ? power.getSummonedStandEntity() : null;
		return isOwnStandOut() && standLeavesForArmsTicks == 0 && !(stand != null && stand.isArmsOnlyMode());
	}

	// a skill of the bar that needs the body has called it in the arms' mode (R778 #819), or a recall for the mode was refused
	private void tickWholeStandInArmsMode() {
		if (standArmsMode && isWholeOwnStandOut()) {
			setStandHud(NoSummonStandType.standHudAfterBodyCame(getStandHud()));
		}
	}

	private boolean armsModeWasOn;

	// whatever ended it; the server keeps no mode, only what the arms leave behind for the next blow, and sounds its beginning
	private void tickArmsModeChange() {
		boolean on = getStandHud().armsMode();
		StandPower power = ClientPowerCache.getPower(PowerClass.STAND);
		// asked here too: by the time the server hears of it, a whole Stand recalled for the mode may be gone
		if (!armsModeWasOn && on && mc.getConnection() != null && !(power != null && power.isWholeStandOut())) {
			PacketDistributor.sendToServer(ClNoParamsPacket.of(ClNoParamsPacket.PacketType.ARMS_MODE_ENTERED));
		}
		if (armsModeWasOn && !on) {
			if (power != null) {
				power.onArmsModeEnded();
			}
			if (mc.getConnection() != null) {
				PacketDistributor.sendToServer(ClNoParamsPacket.of(ClNoParamsPacket.PacketType.ARMS_MODE_ENDED));
			}
		}
		armsModeWasOn = on;
	}

	/** How long the client waits for the server to begin the recall of a Stand that leaves for the arms' mode. */
	private static final int STAND_LEAVES_WAIT_TICKS = 20;
	private int standLeavesForArmsTicks;

	/**
	 * The summon key pressed with the variation key ({@link NoSummonStandType#standHudAfterArmsKey}).
	 *
	 * @return whether the whole Stand is out and has to be taken back for it
	 */
	boolean switchArmsMode() {
		boolean wholeStandOut = isWholeOwnStandOut();
		setStandHud(NoSummonStandType.standHudAfterArmsKey(getStandHud(), isOwnStandOut(), wholeStandOut));
		if (wholeStandOut) {
			standLeavesForArmsTicks = STAND_LEAVES_WAIT_TICKS;
		}
		return wholeStandOut;
	}

	// until the body is gone; a recall the server refuses leaves the Stand out, and the clicks its own again
	private void tickStandLeavingForArms() {
		if (standLeavesForArmsTicks == 0) {
			return;
		}
		StandEntity stand = ClientGlobals.playerStandEntity;
		if (!hasSummonedOwnStand() || stand != null && stand.isArmsOnlyMode()) {
			standLeavesForArmsTicks = 0;
		}
		else if (stand == null || !stand.isBeingRetracted() && !ClientGlobals.isPlayerStandFullBodyUnsummoning()) {
			standLeavesForArmsTicks--;
		}
	}

	private boolean summonPressedWithVariation;

	/** Whether the summon key was pressed with the variation key held since this was asked last. */
	boolean takeSummonPressWithVariation() {
		boolean pressed = summonPressedWithVariation;
		summonPressedWithVariation = false;
		return pressed;
	}

	private boolean hasSummonedOwnStand() {
		StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
		return standPower != null && standPower.hasPower() && standPower.isSummoned();
	}

	// the own Stand's full recall begins: 1.16 ended the Stand mode there (StandEntityUnsummon.onTaskSet)
	private void tickOwnStandRecall() {
		boolean recalling = mc.player != null && ClientGlobals.isPlayerStandFullBodyUnsummoning();
		if (recalling && !ownStandRecalling && standLeavesForArmsTicks == 0) {
			setStandHud(NoSummonStandType.standHudAfterOwnRecall(getStandHud()));
		}
		// the other power's bar was opened over it (cyclePlayerPowerHud writes the toggle alone)
		if (curPowerClassToggle != PowerClass.STAND) {
			standArmsMode = false;
		}
		ownStandRecalling = recalling;
		if (standHudClosedWhileOut && !recalling && !hasSummonedOwnStand()) {
			standHudClosedWhileOut = false;
		}
	}

	public ClientControlScheme getActiveControlScheme() {
		if (ZeroingSpectatorAccess.isRestricted(mc.player)) {
			return getSpectatorZeroingControls(StandPower.get(mc.player));
		}
		clearSpectatorZeroingControls();
		Power<?> curPower = null;
		
		if (mc.player != null) {
			if (curPowerClassToggle != null) {
				Power<?> power = ClientPowerCache.getPower(curPowerClassToggle);
				if (power != null && power.hasPower()) {
					curPower = power;
				}
			}
			else {
				StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
				if (standPower != null && !standHudClosedWhileOut && isStandSummonedForDefaultControls(standPower)) {
					curPower = standPower;
				}
			}
		}
		if (curPower != null) {
			return AllControlSchemes.getForPowerType(curPower.getPowerType());
		}
		return null;
	}

	/** The bar a leap goes by, 1.16's HUD mode: only the open bar's power leaps, none with no bar open. */
	public LeapChoice.Bar leapBar() {
		ClientControlScheme controlScheme = getActiveControlScheme();
		if (controlScheme == null) {
			return LeapChoice.Bar.NONE;
		}
		if (controlScheme.powerClassCosmetic == PowerClass.STAND) {
			return LeapChoice.Bar.STAND;
		}
		return controlScheme.powerClassCosmetic == PowerClass.PLAYER_POWER ? LeapChoice.Bar.PLAYER_POWER : LeapChoice.Bar.NONE;
	}

	/** On the ground for a leap: the player or his vehicle, as {@link LeapChoice#onGround} rules for the vehicle. */
	public static boolean leapOnGround(Player player) {
		Entity vehicle = player.getVehicle();
		boolean glider = vehicle instanceof LeavesGliderEntity;
		return LeapChoice.onGround(player.onGround(), vehicle != null && vehicle.onGround(),
				vehicle instanceof RoadRollerEntity, glider, glider && withinOneBlockOfGround(vehicle));
	}

	// as LeavesGliderEntity measures its gap to the ground
	private static boolean withinOneBlockOfGround(Entity entity) {
		Vec3 downward = new Vec3(0.0D, -1.0D, 0.0D);
		double groundGap = -Entity.collideBoundingBox(entity, downward, entity.getBoundingBox(), entity.level(),
				entity.level().getEntityCollisions(entity, entity.getBoundingBox().expandTowards(downward))).y;
		return groundGap < 1.0D;
	}

	private record SpectatorZeroingControls(List<Ability> abilities, ClientControlScheme scheme, Hotbar hotbar) {}
	@Nullable private SpectatorZeroingControls spectatorZeroingControls;

	@Nullable
	private ClientControlScheme getSpectatorZeroingControls(@Nullable StandPower power) {
		if (power == null || !ZeroingSpectatorAccess.canShow(power) || vanillaKeybinds == null) {
			clearSpectatorZeroingControls();
			return null;
		}

		Moveset moveset = power.getMoveset();
		List<Ability> zeroingAbilities = moveset.abilities.values().stream()
				.filter(ability -> ZeroingSpectatorAccess.allows(power, ability))
				.toList();
		if (spectatorZeroingControls != null && zeroingAbilities.equals(spectatorZeroingControls.abilities())) {
			return spectatorZeroingControls.scheme();
		}
		clearSpectatorZeroingControls();
		if (zeroingAbilities.isEmpty()) return null;

		// A separate set of native slots keeps the player's usual control groups and layouts intact.
		ClientControlScheme controls = new ClientControlScheme();
		controls.powerClassCosmetic = PowerClass.STAND;
		controls.powerType = power.getPowerType();
		ClientControlScheme.MoveGroup group = new ClientControlScheme.MoveGroup("", Component.empty(), null) {
			@Override
			protected void addOffHudKeys() {}
		};
		controls.moveGroups.put(group.internalName, group);
		boolean multipleSlots = zeroingAbilities.size() > 1;
		Hotbar hotbar = new Hotbar(new ClientInputBind(vanillaKeybinds.useAbility),
				multipleSlots ? new ClientInputBind(vanillaKeybinds.switchSpecial) : null) {
			@Override
			public boolean alwaysSwitchAbility() {
				return multipleSlots && super.alwaysSwitchAbility();
			}
		};
		for (Ability ability : zeroingAbilities) {
			HotbarSlot slot = new HotbarSlot(hotbar.layout.size());
			for (InputMethod method : declaredZeroingInputMethods(moveset, ability.name())) {
				slot.binds.declare(null, method, new AbilityControlsEntry(PowerClass.STAND, ability.name()));
			}
			slot.binds.applyDeclaredMoves();
			hotbar.layout.add(slot);
		}
		hotbar.applyLayout(true);
		group.hotbars.add(hotbar);
		spectatorZeroingControls = new SpectatorZeroingControls(zeroingAbilities, controls, hotbar);
		return controls;
	}

	private static Set<InputMethod> declaredZeroingInputMethods(Moveset moveset, String abilityName) {
		Set<InputMethod> methods = EnumSet.noneOf(InputMethod.class);
		for (var group : moveset.controlScheme.groups.values()) {
			var bind = group.separateBinds.get(abilityName);
			if (bind != null) methods.add(bind.getFirst());
			group.additionalSeparateBinds.stream().filter(extra -> extra.ability().equals(abilityName))
					.forEach(extra -> methods.add(extra.inputMethod()));
			group.hotbars.stream().flatMap(hotbar -> hotbar.slots.stream()).flatMap(slot -> slot.values().stream())
					.forEach(bindings -> bindings.forEach((method, name) -> {
						if (abilityName.equals(name)) methods.add(method);
					}));
		}
		return methods.isEmpty() ? Set.of(InputMethod.CLICK) : methods;
	}

	private void clearSpectatorZeroingControls() {
		if (spectatorZeroingControls != null) {
			Hotbar hotbar = spectatorZeroingControls.hotbar();
			hotbarsSelection.remove(hotbar);
			toggledHotbarsSelection.remove(hotbar);
			pendingReleaseUse.removeIf(pending -> pending.hotbar == hotbar);
			spectatorZeroingControls = null;
		}
	}
	
	private boolean isStandSummonedForDefaultControls(StandPower standPower) {
		return standPower.hasPower() && standPower.canUsePower() && standPower.isSummoned()
				&& !ClientGlobals.isPlayerStandFullBodyUnsummoning();
	}

	/**
	 * The server unsummons the Stand otherwise than by its user (a skill, a rule; StandType#keepUsersStandHud): 1.16 kept
	 * the HUD in the Stand mode, so the bar the summoned Stand showed by itself stays as the Stand toggle, which the next
	 * summon key press clears again.
	 */
	public void keepStandHudAfterForcedUnsummon() {
		if (mc.player != null) {
			// A game-mode update can disable the power before the Stand is taken away.
			setStandHud(NoSummonStandType.standHudAfterForcedUnsummon(getStandHud(), hasSummonedOwnStand()));
		}
	}

	/** The server told which Stand is the player's now, null for none. */
	public void onOwnStandChanged(@Nullable StandType stand) {
		setStandHud(NoSummonStandType.standHudAfterStandChange(ownStand, stand, getStandHud()));
		ownStand = stand;
	}

	/** The server took a power of the player's that is not a Stand (Hamon, vampirism). */
	public void onOwnPlayerPowerLost() {
		setStandHud(NoSummonStandType.standHudAfterPowerLost(PowerClass.PLAYER_POWER, getStandHud()));
	}

	/**
	 * A respawn or another dimension leaves the Stand behind without its recall: a bar opened with it out ends all the same.
	 * The new player has not pressed the keys that are still down (1.16's updatePowersCache cleared them there).
	 */
	@SubscribeEvent
	public void onPlayerClone(ClientPlayerNetworkEvent.Clone event) {
		setStandHud(NoSummonStandType.standHudAfterClone(getStandHud()));
		standLeavesForArmsTicks = 0;
		_heldKeys.clear();
		keysPressedWithAbility.clear();
		hotbarsSelection.clear();
		pendingReleaseUse.clear();
	}

	private ClientControlScheme getActiveControlSchemeForInput(ClientKey key, HeldModifiers heldModifiers) {
		if (ZeroingSpectatorAccess.isRestricted(mc.player)) {
			ClientControlScheme controls = getActiveControlScheme();
			if (controls == null || inputsDisabled) return null;
			Hotbar hotbar = controls.getCurGroup().hotbars.getFirst();
			if (hotbar.useAbilityKey.keyMatches(key, heldModifiers)) {
				// The variation gesture must not fall back from an excluded move to zeroing.
				return heldModifiers.primary() != InputModifier.VARIATION || hotbar.useAbilityKey.getKeyModifier() != KeyModifier.NONE
						? controls : null;
			}
			return hotbar.switchAbilityKey != null && hotbar.switchAbilityKey.keyMatches(key, heldModifiers)
					|| isSelectingAbility(hotbar) && hotbarNumberKey(key) >= 0 ? controls : null;
		}
		ClientControlScheme controlScheme = findControlSchemeForInput(key, heldModifiers);
		if (controlScheme != null && isMouseButton(key) && controlScheme.powerClassCosmetic == PowerClass.STAND
				&& standArmsTakeMouseButtons()) {
			return controlScheme;
		}
		return controlScheme != null && StandAwayMouseButtons.staysVanilla(isMouseButton(key),
				controlScheme.powerClassCosmetic == PowerClass.STAND, isOwnStandOutForMouseButtons()) ? null : controlScheme;
	}

	public static boolean isMouseButton(@Nullable ClientKey key) {
		return StandAwayMouseButtons.isMouseButton(LMB.equals(key), RMB.equals(key));
	}

	/** Whether a click now goes to the Stand's moves: its HUD shows no mouse-button rows otherwise. */
	public boolean standTakesMouseButtons() {
		return standArmsTakeMouseButtons() || !StandAwayMouseButtons.staysVanilla(true, true, isOwnStandOutForMouseButtons());
	}

	/** The arms' mode with the Stand's body away: a click goes to the Stand only where its arms can do it ({@link #keepWhatArmsDo}). */
	public boolean standArmsTakeMouseButtons() {
		return getStandHud().armsMode() && StandAwayMouseButtons.armsTake(true, isWholeOwnStandOut(), armsHaveAMoveOnTheMouse());
	}

	private boolean armsHaveAMoveOnTheMouse() {
		StandPower power = ClientPowerCache.getPower(PowerClass.STAND);
		if (power == null || !power.hasPower() || !(power.getPowerType() instanceof EntityStandType)) {
			return false;
		}
		ClientControlScheme controls = AllControlSchemes.getForPowerType(power.getPowerType());
		if (controls == null) {
			return false;
		}
		// not MoveGroup#getBinds, whose map the HUD goes through as it asks this
		for (ClientControlScheme.Bind bind : controls.getCurGroup().binds) {
			if (bind.input != null && bind.ability != null && bind.listedIn(true, false, controls.hotbarsEnabled)
					&& isMouseButton(bind.input.getKey())
					&& bind.ability.powerClass() == PowerClass.STAND
					&& armsDo(power, power.getMoveset().getAbility(bind.ability.abilityName()))) {
				return true;
			}
		}
		return false;
	}

	private static boolean armsDo(StandPower power, @Nullable Ability ability) {
		return ability instanceof StandEntityAbility standAbility && standAbility.armsForm(power, power.getUser()) != null;
	}

	/**
	 * While the arms have the mouse buttons, leaves of a click's choice only what they can do: where the move of this moment
	 * is none for them (a kick that ends a filled ring) the key's own one, and nothing where that is none either.
	 */
	public void keepWhatArmsDo(@Nullable ClientKey key, BaseAndActiveAbility choice) {
		if (choice.baseAbility == null || choice.baseAbility.abilityId.powerClass() != PowerClass.STAND
				|| !isMouseButton(key) || !standArmsTakeMouseButtons()) {
			return;
		}
		StandPower power = ClientPowerCache.getPower(PowerClass.STAND);
		if (choice.curActiveAbility != null && armsDo(power, choice.curActiveAbility.ability)) {
			return;
		}
		if (armsDo(power, choice.baseAbility)) {
			choice.set(choice.baseAbility, ClientPowerCache.getAvailableAbilities(PowerClass.STAND)
					.getCheckedContainerFor(power, choice.baseAbility));
		}
		else {
			choice.reset();
		}
	}

	private boolean isOwnStandOutForMouseButtons() {
		StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
		boolean hasStand = standPower != null && standPower.hasPower();
		return StandAwayMouseButtons.standOut(hasStand, hasStand && standPower.getPowerType() instanceof NoSummonStandType,
				hasStand && standPower.isSummoned(),
				ClientGlobals.isPlayerStandFullBodyUnsummoning());
	}

	private ClientControlScheme findControlSchemeForInput(ClientKey key, HeldModifiers heldModifiers) {
		ClientControlScheme activeControlScheme = getActiveControlScheme();
		KeyModifier keyModifier = heldModifiers.physical();
		boolean vanillaUseTrigger =
				key.equals(ClientKey.fromVanillaKeybind(mc.options.keyUse));
		if (shouldPreserveStandDiscUse(vanillaUseTrigger)) {
			return null;
		}
		if (shouldPreserveStoneMaskKnifeUse(vanillaUseTrigger)) {
			return null;
		}
		if (shouldPreserveUnsummonedStandVanillaUsePress(
				activeControlScheme,
				vanillaUseTrigger,
				keyModifier)) {
			return null;
		}
		if (shouldPreserveStandOutItemUse(activeControlScheme, vanillaUseTrigger, keyModifier)) {
			return null;
		}
		ClientControlScheme directPlayerPowerControlScheme = getDirectPlayerPowerControlScheme(key, keyModifier);
		if (directPlayerPowerControlScheme != null) {
			return directPlayerPowerControlScheme;
		}
		// player keys from the controls editor (1.16 ActionKeybindEntry KeyActiveType)
		ClientControlScheme customKeyScheme = AllControlSchemes.getCustomKeyScheme(key, keyModifier, activeControlScheme);
		if (customKeyScheme != null) {
			return customKeyScheme;
		}
		// 1.16 ActionsOverlayGui#isActive: with no bar open the bars' keys belong to the game and to other mods
		return activeControlScheme;
	}

	boolean shouldPreserveSemanticVanillaUsePress() {
		KeyModifier physical = getHeldModifiers().physical();
		return shouldPreserveStandDiscUse(true)
				|| shouldPreserveStoneMaskKnifeUse(true)
				|| shouldPreserveUnsummonedStandVanillaUsePress(
				getActiveControlScheme(), true, physical)
				|| shouldPreserveStandOutItemUse(getActiveControlScheme(), true, physical);
	}

	// G6-D4: an item tagged jojo_ripples:usable_with_stand_out keeps a bare right click while the Stand's controls are up
	private boolean shouldPreserveStandOutItemUse(@Nullable ClientControlScheme controlScheme, boolean vanillaUseTrigger,
			KeyModifier keyModifier) {
		return standOutItemTakesPress(controlScheme, vanillaUseTrigger, keyModifier, isVariationKeyHeld());
	}

	/**
	 * G6-D4, the one rule the press routing and the HUD both ask: a press of the use key with no modifier and no Variation
	 * key, with the Stand's controls up, goes to an item tagged jojo_ripples:usable_with_stand_out in the hand vanilla tries
	 * first (the main hand, the off hand while the main hand is empty), and in the arms' mode to any item with a use of its
	 * own and to a door, chest or the like ({@link UsableInHand}). The HUD dims the Stand's row that press would skip.
	 */
	public boolean standOutItemTakesPress(@Nullable ClientControlScheme controlScheme, boolean useKey, KeyModifier keyModifier,
			boolean variationHeld) {
		Player player = mc.player;
		return player != null && UsableWithStandOutItems.keepsRightClick(
				controlScheme != null && controlScheme.powerClassCosmetic == PowerClass.STAND,
				useKey,
				keyModifier == KeyModifier.NONE && !variationHeld,
				UsableWithStandOutItems.inUseHand(player.getMainHandItem(), player.getOffhandItem())
						|| standArmsTakeMouseButtons() && UsableInHand.takesRightClick(player, mc.hitResult));
	}

	/** The key vanilla uses items with (the use mapping, however it is bound), as the raw press finds it. */
	public boolean isVanillaUseKey(ClientKey key) {
		return key.equals(ClientKey.fromVanillaKeybind(mc.options.keyUse));
	}

	boolean usesModifiedGrabBinding(ClientKey key, KeyModifier modifier) {
		// A legacy caller can still pass the projected modifier. Grab is a physical key mapping.
		if (VariationKey.isBorrowing() && (modifier == KeyModifier.ALT || modifier == KeyModifier.NONE)) {
			modifier = getHeldModifiers().physical();
		}
		return vanillaKeybinds != null && modifier != KeyModifier.NONE
				&& modifier == vanillaKeybinds.grabChargedHeavy.getKeyModifier()
				&& new ClientInputBind(vanillaKeybinds.grabChargedHeavy).keyMatches(key, modifier);
	}

	boolean hasActiveGrabChargedHeavyBinding() {
		return vanillaKeybinds != null && hasActiveBinding(vanillaKeybinds.grabChargedHeavy);
	}

	boolean hasActiveBinding(@Nullable KeyMapping keyMapping) {
		if (inputsDisabled || keyMapping == null) {
			return false;
		}
		ClientControlScheme controls = getActiveControlScheme();
		// a mouse-button mapping of a Stand that is away would take the vanilla click (Shift+right click) from the player
		if (controls != null && StandAwayMouseButtons.staysVanilla(isMouseButton(ClientKey.fromVanillaKeybind(keyMapping)),
				controls.powerClassCosmetic == PowerClass.STAND, isOwnStandOutForMouseButtons() && !standArmsTakeMouseButtons())) {
			return false;
		}
		return hasActiveGrabChargedHeavyBinding(
				controls != null ? controls.getCurGroup() : null, keyMapping, inputsDisabled);
	}

	@ApiStatus.Internal
	public static boolean hasActiveGrabChargedHeavyBinding(
			@Nullable ClientControlScheme.MoveGroup controls, @Nullable KeyMapping keyMapping, boolean controlsDisabled) {
		if (controlsDisabled || controls == null || keyMapping == null || keyMapping.isUnbound()) {
			return false;
		}
		// Mapping identity avoids re-entering its conflict context during ownership checks.
		for (ClientControlScheme.Bind bind : controls.binds) {
			if (bind.input != null && bind.ability != null && bind.inputMethod != null
					&& bind.input.usesVanillaMapping(keyMapping)) {
				return true;
			}
		}
		for (Hotbar hotbar : controls.hotbars) {
			HotbarSlot selected = hotbar.getSelected();
			if (hotbar.useAbilityKey != null && selected != null
					&& selected.binds.hasMoves()
					&& hotbar.useAbilityKey.usesVanillaMapping(keyMapping)) {
				return true;
			}
			if (hotbar.switchAbilityKey != null && hotbar.switchAbilityKey.usesVanillaMapping(keyMapping)
					&& hotbar.slots.stream().anyMatch(slot -> slot.binds.hasMoves())) {
				return true;
			}
		}
		return false;
	}

	private boolean shouldPreserveStandDiscUse(boolean vanillaUseTrigger) {
		Player player = mc.player;
		return player != null && shouldPreserveStandDiscUse(
				vanillaUseTrigger,
				player.getMainHandItem().getItem() instanceof StandDiscItem,
				player.getOffhandItem().getItem() instanceof StandDiscItem);
	}

	@ApiStatus.Internal
	public static boolean shouldPreserveStandDiscUse(
			boolean vanillaUseTrigger,
			boolean mainHandStandDisc,
			boolean offHandStandDisc) {
		return vanillaUseTrigger && (mainHandStandDisc || offHandStandDisc);
	}

	private boolean shouldPreserveStoneMaskKnifeUse(
			boolean vanillaUseTrigger) {
		Player player = mc.player;
		return player != null && shouldPreserveStoneMaskKnifeUse(
				vanillaUseTrigger,
				player.getItemBySlot(EquipmentSlot.HEAD).getItem()
						instanceof StoneMaskItem,
				stoneMaskKnifeCount(player.getMainHandItem()),
				stoneMaskKnifeCount(player.getOffhandItem()));
	}

	private static int stoneMaskKnifeCount(ItemStack stack) {
		return stack.getItem() instanceof KnifeItem
				? stack.getCount()
				: 0;
	}

	@ApiStatus.Internal
	public static boolean shouldPreserveStoneMaskKnifeUse(
			boolean vanillaUseTrigger,
			boolean stoneMaskWorn,
			int mainHandKnifeCount,
			int offHandKnifeCount) {
		// Main-hand knives consume Use before vanilla can try the off hand.
		return vanillaUseTrigger && stoneMaskWorn
				&& (mainHandKnifeCount == 1
						|| mainHandKnifeCount == 0 && offHandKnifeCount == 1);
	}

	private boolean shouldPreserveUnsummonedStandVanillaUsePress(
			@Nullable ClientControlScheme controlScheme,
			boolean vanillaUseTrigger,
			KeyModifier keyModifier) {
		StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
		StandEntity playerStand = ClientGlobals.playerStandEntity;
		// the arms do not grab: that chord stays a sneaking player's click, whether they are out or not
		boolean armsTakeClicks = standArmsTakeMouseButtons();
		boolean standPowerSummonedAndUsable = standPower != null
				&& standPower.hasPower() && standPower.canUsePower()
				&& standPower.isSummoned() && !armsTakeClicks;
		boolean liveSynchronizedStandEntity = playerStand != null
				&& standPower != null
				&& standPower.getSummonedStandEntity() == playerStand
				&& playerStand.isAlive() && !playerStand.isRemoved();
		return shouldPreserveUnsummonedStandVanillaUsePress(
				controlScheme != null
						&& controlScheme.powerClassCosmetic == PowerClass.STAND,
				vanillaUseTrigger,
				isVariationKeyHeld() && !armsTakeClicks
						|| usesModifiedGrabBinding(ClientKey.fromVanillaKeybind(mc.options.keyUse), keyModifier),
				standPowerSummonedAndUsable,
				liveSynchronizedStandEntity,
				ClientGlobals.isPlayerStandFullBodyUnsummoning());
	}

	@ApiStatus.Internal
	public static boolean shouldPreserveUnsummonedStandVanillaUsePress(
			boolean standSchemeSelected,
			boolean vanillaUseTrigger,
			boolean modifiedUse,
			boolean standPowerSummonedAndUsable,
			boolean liveSynchronizedStandEntity,
			boolean fullBodyUnsummoning) {
		boolean liveReadyStand = standPowerSummonedAndUsable
				&& liveSynchronizedStandEntity
				&& !fullBodyUnsummoning;
		return standSchemeSelected && vanillaUseTrigger && modifiedUse
				&& !liveReadyStand;
	}

	@Nullable
	private ClientControlScheme getDirectPlayerPowerControlScheme(ClientKey key, KeyModifier keyModifier) {
		if (isHamonBreathInput(key, keyModifier) && canUseDirectHamonBreathInput()) {
			return AllControlSchemes.getForPowerType(ModPlayerPowers.HAMON.get());
		}
		return null;
	}

	private boolean canUseDirectHamonBreathInput() {
		PlayerPower playerPower = ClientPowerCache.getPower(PowerClass.PLAYER_POWER);
		return playerPower != null && playerPower.holds(ModPlayerPowers.HAMON) && playerPower.canUsePower();
	}

	private boolean isHamonBreathInput(ClientKey key, KeyModifier keyModifier) {
		return vanillaKeybinds != null && vanillaKeybinds.hamonBreath != null
				&& new ClientInputBind(vanillaKeybinds.hamonBreath).keyMatches(key, keyModifier);
	}

	public boolean isHamonBreathInputHeld() {
		return vanillaKeybinds != null && vanillaKeybinds.hamonBreath != null
				&& _heldKeys.containsKey(ClientKey.fromVanillaKeybind(vanillaKeybinds.hamonBreath));
	}

	/**
	 * Handles the direct events of keyboard/mouse inputs to trigger abilities from the player's moveset.
	 * @return true if the vanilla input should be cancelled.
	 */
	public boolean input(ClientKey key, int inputType, int modifiers) {
		return input(key, inputType, modifiers, true);
	}

	private boolean input(ClientKey key, int inputType, int modifiers, boolean freshDown) {
		boolean cancelVanilla = false;
		short keyId = key.keyId();
		
		// under the wheel of the bars a skill still held ends as its key is let go, as under the skill wheel; no press reaches one
		if (shouldQueueInput() && (inputType != InputConstants.RELEASE
				|| !TimeStopRestrictions.isHeldByAbsoluteStop(mc.player) && !(mc.screen instanceof BarSelectionWheel))) {
			if (inputType == InputConstants.RELEASE) {
				keyReleaseEventQueue.add(new DelayedInput(key, inputType, modifiers));
			}
			return false;
		}
		// a press can come before the next frame after the screen closed; the closing key's own press stays out (above)
		refreshAbilityStatesIfScreenLetGo();

		switch (inputType) {
			case InputConstants.PRESS -> {
				HeldModifiers heldModifiers = getHeldModifiers();
				KeyModifier keyModifier = heldModifiers.physical();
				if (WheelRingControls.onPress(this, key, keyModifier)) {
					keysPressedWithAbility.add(key);
					return true;
				}
				// an add-on's row on the bar's keys takes its own presses first (SkillBarExtraRows)
				ExtraRowControls.Press extraRowPress = ExtraRowControls.onPress(this, key, keyModifier);
				if (extraRowPress != ExtraRowControls.Press.PASS) {
					keysPressedWithAbility.add(key);
					return extraRowPress == ExtraRowControls.Press.CANCEL;
				}
				ClientControlScheme controlScheme = getActiveControlSchemeForInput(key, heldModifiers);
				if (controlScheme == null) {
					keysPressedWithAbility.remove(key);
					return false;
				}
				
				boolean secondKeyInDualPress = checkDualPress(key);
				if (secondKeyInDualPress) {
					cancelVanilla = true;
					return true;
				}
				
				cancelVanilla |= hotbarPickSlot(key);
				
				CurInput input = getInputAbilitiesOnClick(controlScheme, key, heldModifiers);
				if (input.bound) {
					keysPressedWithAbility.add(key);
				}
				else {
					keysPressedWithAbility.remove(key);
				}
				if (input.temporal != null) {
					HeldKeyTimer held = getHeldKeyTimer(key);
					if (held != null) {
						return cancelVanilla || held.cancelVanilla;
					}
					if (freshDown && input.temporal.canPress() && mc.player != null
							&& !TimeStopRestrictions.blocksAbility(mc.player, input.temporal.baseAbility())) {
						long generation = AbilityInput.nextInputGeneration(mc.player, keyId);
						var snapshot = input.temporal.snapshot();
						PacketDistributor.sendToServer(ClAbilityInputPacket.temporalPress(keyId, generation,
								input.temporal.baseAbility().abilityId, input.temporal.action(), snapshot.sessionId(), snapshot.revision()));
						lastActionKey = key;
						onResolvedKeyAsClick(key);
						cancelVanilla = true;
					}
					putHeldKeyTimer(key, new HeldKeyTimer(key, cancelVanilla, keyModifier));
					return cancelVanilla;
				}
				@Nullable BaseAndActiveAbility heldAbility = input.heldAbility.curActiveAbility != null ? input.heldAbility : null;
				@Nullable BaseAndActiveAbility clickAbility = input.clickAbility.curActiveAbility != null ? input.clickAbility : null;
				
				cancelVanilla |= shouldCancelVanillaForAbilityPress(
						heldAbility != null ? heldAbility.curActiveAbility.conditionCheck : null,
						clickAbility != null ? clickAbility.curActiveAbility.conditionCheck : null);
				HeldKeyTimer heldKeyTimer = new HeldKeyTimer(key, cancelVanilla, keyModifier);
				
				int ambiguity = 0;
				if (heldAbility != null) ambiguity++;
				if (clickAbility != null) ambiguity++;
				
				AmbiguousKeyPress ambiguousKeyPress = null;
				if (ambiguity >= 2) {
					ambiguousKeyPress = isGuardClickAmbiguity(heldAbility, clickAbility)
							? new AmbiguousKeyPress(AmbiguousKeyPress.guardClickTimeAssumeHold, AmbiguousKeyPress.guardClickTimeIsHold)
							: new AmbiguousKeyPress();
					if (heldAbility != null && !TimeStopRestrictions.blocksAbility(mc.player, heldAbility.curActiveAbility.ability)) {
						ambiguousKeyPress.onHold = AmbiguousKeyPress.atPress(
								ClientPowerCache.getPower(heldAbility.baseAbility.abilityId), heldAbility.curActiveAbility,
								new DeferredPress(InputEventType.PRESS_HOLD, key, heldAbility));
					}
					if (clickAbility != null && !TimeStopRestrictions.blocksAbility(mc.player, clickAbility.curActiveAbility.ability)) {
						ambiguousKeyPress.onClick = AmbiguousKeyPress.atPress(
								ClientPowerCache.getPower(clickAbility.baseAbility.abilityId), clickAbility.curActiveAbility,
								new DeferredPress(InputEventType.PRESS_CLICK, key, clickAbility));
					}
				}
				
				if (ambiguousKeyPress != null) {
					heldKeyTimer.setAmbiguousInputMethod(ambiguousKeyPress);
				}
				else {
					InputMethod inputMethod = 
							heldAbility != null ? InputMethod.HOLD : 
							clickAbility != null ? InputMethod.CLICK : 
							null;
					if (inputMethod != null) {
						switch (inputMethod) {
							case HOLD -> doClickInput(InputEventType.PRESS_HOLD, key, heldAbility.baseAbility, heldAbility.curActiveAbility, 0);
							case CLICK -> doClickInput(InputEventType.PRESS_CLICK, key, clickAbility.baseAbility, input.clickAbility.curActiveAbility, 0);
						}
					}
				}
				
				putHeldKeyTimer(key, heldKeyTimer);
				
				if (heldAbility == null && clickAbility == null && mc.screen == null) {
					checkStartHotbarSelection(key, controlScheme);
				}
			}
			case InputConstants.RELEASE -> {
				ExtraRowControls.onRelease(key);
				HeldKeyTimer heldTicks = getHeldKeyTimer(key);
				if (heldTicks != null) {
					clickHeldOnRelease(heldTicks, keyId);
					doReleaseInput(keyId);
					removeHeldKeyTimer(key);
				}

				checkStopHotbarSelection(key);
			}
			case InputConstants.REPEAT -> {
				HeldKeyTimer heldKey = getHeldKeyTimer(key);
				cancelVanilla |= heldKey != null && heldKey.cancelVanilla;
			}
		}
		return cancelVanilla;
	}

	// 1.16 handleMouseClickPowerHud and handleCustomKeybind cancelled the vanilla input only when the action went off,
	// on every key and for every power; a refused press left the player's own click alone.
	@ApiStatus.Internal
	public static boolean shouldCancelVanillaForAbilityPress(
			@Nullable ConditionCheck holdAbility,
			@Nullable ConditionCheck clickAbility) {
		return abilityPressGoesOff(holdAbility, InputMethod.HOLD)
				|| abilityPressGoesOff(clickAbility, InputMethod.CLICK);
	}

	@ApiStatus.Internal
	public static boolean abilityPressGoesOff(@Nullable ConditionCheck conditionCheck, InputMethod inputMethod) {
		return conditionCheck != null
				&& (conditionCheck.isPositive() || inputMethod == InputMethod.HOLD && conditionCheck.shouldContinueHold());
	}

	private static boolean isGuardClickAmbiguity(@Nullable BaseAndActiveAbility heldAbility, @Nullable BaseAndActiveAbility clickAbility) {
		// A guard in any slot counts: 1.16 keyed the guard on StandPose.BLOCK, not on a slot name.
		return heldAbility != null && clickAbility != null
				&& heldAbility.baseAbility != null
				&& heldAbility.baseAbility.isGuard();
	}
	
	private final class DeferredPress implements AmbiguousKeyPress.InputResolved {
		private final InputEventType type;
		private final ClientKey key;
		private final Ability base;
		private final Ability active;
		private final boolean onlyInContainer;

		private DeferredPress(InputEventType type, ClientKey key, BaseAndActiveAbility choice) {
			this.type = type;
			this.key = key;
			base = choice.baseAbility;
			active = choice.curActiveAbility.ability;
			onlyInContainer = AbilityInputState.withValue(choice.curActiveAbility.clientInputState)
					.getFlag(AbilityInputState.ONLY_IN_CONTAINER);
		}

		@Override
		public void handleInput(float timeTook) {
			AvailableAbilities abilities = ClientPowerCache.getAvailableAbilities(base.abilityId);
			AbilityConditionCheck choice = abilities.getContextVariationContainer(base);
			// meant for the item under the mouse, which has left it since
			if (onlyInContainer && choice != null && choice.ability != active) return;
			BaseAndActiveAbility resolved = new BaseAndActiveAbility();
			resolved.set(base, choice);
			keepWhatArmsDo(key, resolved);
			doClickInput(type, key, base, resolved.curActiveAbility, timeTook);
		}
	}

	// Drop only the blocked branch of an unresolved click/hold. The physical key still needs its release.
	private void discardBlockedPresses() {
		if (_heldKeys.isEmpty() || !TimeStopRestrictions.isHeldByAbsoluteStop(mc.player)) return;
		for (HeldKeyTimer timer : _heldKeys.values()) {
			AmbiguousKeyPress press = timer.getAmbiguousInputMethod();
			if (press == null) continue;
			if (press.onClick instanceof DeferredPress click && TimeStopRestrictions.blocksAbility(mc.player, click.active)) {
				press.onClick = null;
			}
			if (press.onHold instanceof DeferredPress hold && TimeStopRestrictions.blocksAbility(mc.player, hold.active)) {
				press.onHold = null;
			}
		}
	}

	private final FriendlyByteBuf extraInputBuf = new FriendlyByteBuf(
			Unpooled.buffer(
					256,
					NetworkPayloadValidation.MAX_ABILITY_EXTRA_BYTES));
	private void doClickInput(InputEventType type, ClientKey key, 
			Ability baseAbility, AbilityConditionCheck abilityResolved, 
			float clickHoldResolveTime) {
		Player player = mc.player;
		if (abilityResolved == null || player == null || TimeStopRestrictions.blocksAbility(player, abilityResolved.ability)) return;
		if (ZeroingSpectatorAccess.isRestricted(player)) {
			StandPower power = StandPower.get(player);
			if (power == null || !power.canUsePower(baseAbility) || !power.canUsePower(abilityResolved.ability)) return;
		}
		if (TemporalSuspensionClientState.hasSession(baseAbility.abilityId)
				|| abilityResolved.ability != baseAbility && TemporalSuspensionClientState.hasSession(abilityResolved.ability.abilityId)) {
			return;
		}
		ConditionCheck conditionCheck = abilityResolved.conditionCheck;
		InputMethod inputMethod = type.inputMethod;
		if (!abilityPressGoesOff(conditionCheck, inputMethod) && isLeftToItemInHand(key)) {
			return;
		}
		// the server would only tell the user why the skill is refused, and the click was never meant for it
		if (baseAbility.abilityId.powerClass() == PowerClass.STAND && !abilityPressGoesOff(conditionCheck, inputMethod)
				&& goesToSteeredPuppet(key)) {
			return;
		}
		short keyId = key.keyId();
		long inputGeneration = AbilityInput.nextInputGeneration(player, keyId);

		if (abilityPressGoesOff(conditionCheck, inputMethod)) {
			BufferingState bufferingState = BufferingState.clickCanBuffer();
			Ability ability = abilityResolved.ability;
			lastActionKey = key;
			try {
				ability.writeExtraInput(extraInputBuf, player, true);
				AbilityInput.keyPress(
						keyId, inputGeneration, ability, player, extraInputBuf,
						inputMethod, clickHoldResolveTime, bufferingState,
						baseAbility.abilityId);
			}
			finally {
				extraInputBuf.clear();
			}
		}
		PacketDistributor.sendToServer(ClAbilityInputPacket.keyPress(keyId, inputGeneration, player, baseAbility, abilityResolved.ability, type, clickHoldResolveTime,
				ClientsideAim.playerAim.getTarget(), ClientsideAim.standAim.getTarget(),
				isPressByArms(key, abilityResolved.ability)));
	}

	/**
	 * Whether vanilla has this press of the use key, for an item in a hand: a bow is drawn and a cow is fed, whatever the
	 * bar's move on the same button would refuse it for. (1.16 drew it too, and told the refusal over it.)
	 */
	private boolean isLeftToItemInHand(ClientKey key) {
		HeldKeyTimer timer = getHeldKeyTimer(key);
		return isVanillaUseKey(key) && !(timer != null && timer.cancelVanilla) && mc.player != null
				&& UsableInHand.itemTakesRightClick(mc.player, mc.hitResult);
	}

	/**
	 * Whether a press in the arms' mode is one of the Stand's arms: a click always, and a key of the bar for what its arms
	 * can do. A Stand's move that is no action of the Stand itself is told of the mode and sees to its arms alone.
	 */
	public boolean isPressByArms(ClientKey key, Ability move) {
		return move.abilityId.powerClass() == PowerClass.STAND && standArmsTakeMouseButtons()
				&& (isMouseButton(key) || !(move instanceof StandEntityAbility) || armsDo(ClientPowerCache.getPower(PowerClass.STAND), move));
	}

	// a mapping with a held modifier (the grab's Shift) takes the press from the attack and use keys (KeyMappingLookup)
	private boolean goesToSteeredPuppet(ClientKey key) {
		if (mc.screen != null || !HierophantPuppetAbility.isSteeringItsPuppet(mc.player)) {
			return false;
		}
		Key pressed = key.getVanillaKey();
		return (mc.options.keyAttack.isActiveAndMatches(pressed) || mc.options.keyUse.isActiveAndMatches(pressed))
				&& Arrays.stream(mc.options.keyMappings).noneMatch(mapping ->
						mapping.getKeyModifier() != KeyModifier.NONE && mapping.isActiveAndMatches(pressed));
	}

	private void doReleaseInput(short keyId) {
		Player player = mc.player;
		long inputGeneration = AbilityInput.keyReleaseAndGetGeneration(
				keyId, player);
		if (inputGeneration > 0L) {
			PacketDistributor.sendToServer(
					ClAbilityInputPacket.releaseHold(
							keyId, inputGeneration));
		}
	}
	
	
	// Held keys stuff
	
	public Map<ClientKey, HeldKeyTimer> _heldKeys = new HashMap<>();
	public Map<ClientKey, MutableInt> _recentlyPressed = new HashMap<>();
	// the keys whose last press found abilities bound to them; kept after the release, since the vanilla click of a
	// short press comes in the next tick
	private final Set<ClientKey> keysPressedWithAbility = new HashSet<>();
	
	public HeldKeyTimer getHeldKeyTimer(ClientKey key) {
		return _heldKeys.get(key);
	}
	
	public void putHeldKeyTimer(ClientKey key, HeldKeyTimer timer) {
		_heldKeys.put(key, timer);
	}
	
	public HeldKeyTimer removeHeldKeyTimer(ClientKey key) {
		HeldKeyTimer timer = _heldKeys.remove(key);
		return timer;
	}
	
	
	public void onResolvedKeyAsClick(ClientKey key) {
		_recentlyPressed.computeIfAbsent(key, __ -> new MutableInt(0)).setValue(3);
	}
	
	public boolean wasKeyClickedRecently(ClientKey key) {
		MutableInt timer = _recentlyPressed.get(key);
		return timer != null && timer.intValue() >= 0;
	}
	
	protected void tickKeyPressIndication() {
		for (MutableInt timer : _recentlyPressed.values()) {
			if (timer.intValue() >= 0) {
				timer.decrement();
			}
		}
	}
	
	
	public boolean isHeld(ClientKey key, @Nullable KeyModifier modifier) {
		HeldKeyTimer timer = getHeldKeyTimer(key);
		if (timer != null) {
			return modifier == null || timer.modifier == modifier;
		}
		return false;
	}
	
	public boolean isKeyHeld(int keyCode) {
		return isHeld(ClientKey.make(InputConstants.Type.KEYSYM, keyCode), null);
	}
	
	private void clickHeldOnRelease(HeldKeyTimer heldKeyTimer, short keyId) {
		AmbiguousKeyPress inputResolution = heldKeyTimer.getAmbiguousInputMethod();
		if (inputResolution != null) {
			AmbiguousKeyPress.Result wasItClick = inputResolution.keyReleased();
			if (wasItClick != null && wasItClick.input() == AmbiguousKeyPress.InputState.CLICK) {
				if (inputResolution.onClick != null) {
					inputResolution.onClick.handleInput(wasItClick.timeTook());
				}
				heldKeyTimer.setAmbiguousInputMethod(null);
				onResolvedKeyAsClick(heldKeyTimer.key);
			}
		}
	}
	
	private void frameUpdateHeldKeys(float tickDelta) {
		for (HeldKeyTimer timer : _heldKeys.values()) {
			AmbiguousKeyPress.Result changedState = timer.frameUpdate(tickDelta);
			if (changedState != null) {
				AmbiguousKeyPress inputResolution = timer.getAmbiguousInputMethod();
				switch (changedState.input()) {
					case ASSUME_HOLD -> {}
					case HOLD -> {
						if (inputResolution.onHold != null) {
							inputResolution.onHold.handleInput(changedState.timeTook());
						}
						timer.setAmbiguousInputMethod(null);
					}
					default -> {}
				}
			}
		}
	}
	
	private boolean checkDualPress(ClientKey pressedKey) {
		boolean result = false;
		var iter = _heldKeys.entrySet().iterator();
		while (iter.hasNext()) {
			var heldKeyEntry = iter.next();
			HeldKeyTimer timer = heldKeyEntry.getValue();
			if (!timer.isDefinitelyHold() && timer.ambiguousInputMethod.onDualKeyClick != null
					&& timer.ambiguousInputMethod.onDualKeyClick.checkHandleInput(pressedKey, timer.timeHeld)) {
				result = true;
				iter.remove();
			}
		}
		return result;
	}
	
	
	// Physical key modifiers and the configurable Variation key.
	
	private List<Key> modifiersQueue = new ArrayList<>();
	private boolean variationKeySent;

	private void addKeyModifier(Key key) {
		if ((VariationKey.matches(key) || KeyModifier.isKeyCodeModifier(key)) && !modifiersQueue.contains(key)) {
			modifiersQueue.add(key);
		}
		syncVariationKey(false);
	}

	private void removeKeyModifier(Key key) {
		modifiersQueue.remove(key);
		syncVariationKey(false);
	}

	@Nonnull
	public KeyModifier getCurModifier() {
		for (int i = modifiersQueue.size() - 1; i >= 0; i--) {
			KeyModifier modifier = VariationKey.heldAs(modifiersQueue.get(i));
			if (modifier != KeyModifier.NONE) {
				return modifier;
			}
		}
		return KeyModifier.NONE;
	}

	@ApiStatus.Internal
	public HeldModifiers getHeldModifiers() {
		return getHeldModifiers(modifiersQueue);
	}

	/** The modifiers the skill bar shows its slots for: none while the keys go to a text or a screen (Ctrl+C in the chat). */
	@ApiStatus.Internal
	public HeldModifiers getShownModifiers() {
		return keysReachGame() ? getHeldModifiers() : HeldModifiers.NONE;
	}

	// A modifier whose release never came stays held and every key bound without it misses (the wheel after an Alt-Tab
	// with Ctrl held). All of them go with the window's focus; as a screen opens or closes, those no longer down go, as
	// vanilla's KeyMapping.releaseAll and setAll follow a screen.
	private final FocusLoss focusLoss = new FocusLoss();

	private void forgetModifiersOnFocusLoss() {
		if (focusLoss.lost(mc.isWindowActive()) && !modifiersQueue.isEmpty()) {
			modifiersQueue.clear();
			syncVariationKey(false);
		}
	}

	@SubscribeEvent
	public void onScreenOpening(ScreenEvent.Opening event) {
		dropReleasedModifiers();
	}

	@SubscribeEvent
	public void onScreenClosing(ScreenEvent.Closing event) {
		dropReleasedModifiers();
		addHeldModifiers();
	}

	private void dropReleasedModifiers() {
		if (dropReleasedModifiers(modifiersQueue, this::isDown)) {
			syncVariationKey(false);
		}
	}

	// Another mod's field over a container had their press for itself (handleContainerKey): held for a text there, they are the
	// game's once the screen is gone. The Variation key goes first, since as a Ctrl behind a Shift it would hide the Shift.
	private void addHeldModifiers() {
		addIfDown(vanillaKeybinds.variationKey.getKey());
		for (KeyModifier modifier : KeyModifier.MODIFIER_VALUES) {
			for (Key key : modifier.codes()) {
				addIfDown(key);
			}
		}
	}

	private void addIfDown(Key key) {
		// GLFW cannot be asked about no key, nor about one it knows by its scan code alone
		if (!key.equals(InputConstants.UNKNOWN) && key.getType() != InputConstants.Type.SCANCODE && isDown(key)) {
			addKeyModifier(key);
		}
	}

	private boolean isDown(Key key) {
		long window = mc.getWindow().getWindow();
		return isDown(key, code -> InputConstants.isKeyDown(window, code),
				button -> GLFW.glfwGetMouseButton(window, button) == GLFW.GLFW_PRESS);
	}

	@ApiStatus.Internal
	public static boolean dropReleasedModifiers(List<Key> modifiersQueue, Predicate<Key> down) {
		return modifiersQueue.removeIf(key -> !down.test(key));
	}

	/** Whether the key is down: a key asked of the keyboard, a button of the mouse; any other counts as down. */
	@ApiStatus.Internal
	public static boolean isDown(Key key, IntPredicate keyDown, IntPredicate buttonDown) {
		return switch (key.getType()) {
			case KEYSYM -> keyDown.test(key.getValue());
			case MOUSE -> buttonDown.test(key.getValue());
			default -> true;
		};
	}

	/** The moment the window loses its focus, from its state read every frame and tick. */
	@ApiStatus.Internal
	public static final class FocusLoss {
		private boolean active = true;

		public boolean lost(boolean activeNow) {
			boolean lost = active && !activeNow;
			active = activeNow;
			return lost;
		}
	}

	static HeldModifiers getHeldModifiers(List<Key> modifiersQueue) {
		KeyModifier physical = KeyModifier.NONE;
		boolean variationHeld = false;
		boolean variationLast = false;
		for (int i = modifiersQueue.size() - 1; i >= 0; i--) {
			Key key = modifiersQueue.get(i);
			if (!variationHeld && VariationKey.matches(key)) {
				variationHeld = true;
				variationLast = physical == KeyModifier.NONE;
			}
			if (physical == KeyModifier.NONE) {
				physical = KeyModifier.getKeyModifier(key);
			}
			if (variationHeld && physical != KeyModifier.NONE) {
				break;
			}
		}
		return new HeldModifiers(physical, variationHeld, variationLast);
	}

	/** Whether the Variation key is held for the game, and not for a text or a screen that has all keys for itself. */
	public boolean isVariationKeyHeld() {
		return isVariationKeyHeld(modifiersQueue) && keysReachGame();
	}

	// the game lets go of its own keys under a screen; a sign, a book or a mod's page types with no field to ask
	private boolean keysReachGame() {
		return mc.screen == null || (mc.screen instanceof ScreenLetsUseWASD || PowerHud.isInContainerScreen())
				&& !ScreenLetsUseWASD.isTyping(mc.screen);
	}

	static boolean isVariationKeyHeld(List<Key> modifiersQueue) {
		for (Key key : modifiersQueue) {
			if (VariationKey.matches(key)) {
				return true;
			}
		}
		return false;
	}

	// goes out at the key event, before the press of the skill key it comes with
	private void syncVariationKey(boolean always) {
		boolean held = isVariationKeyHeld();
		StandManualInput.setClientVariationKey(held);
		ClientPacketListener connection = mc.getConnection();
		if ((always || held != variationKeySent) && connection != null && connection.hasChannel(StandManualInput.VariationKeyPacket.TYPE)) {
			PacketDistributor.sendToServer(new StandManualInput.VariationKeyPacket(held));
			variationKeySent = held;
		}
	}

	@SubscribeEvent
	public void onLogin(ClientPlayerNetworkEvent.LoggingIn event) {
		syncVariationKey(true);
	}

	
	// The function that figures out what ability has the player inputed.
	
	private CurInput getInputAbilitiesOnClick(ClientControlScheme controlScheme, ClientKey key, HeldModifiers heldModifiers) {
		CurInput input = CurInput.instance;
		input.reset();
		
		if (controlScheme != null) {
			PressBindings bindings = controlScheme.getPressBindings(key, heldModifiers);
			var binds = bindings.binds();
			InputModifier modifier = binds == null ? InputModifier.NONE : binds.resolveModifier(heldModifiers);
			List<AbilityControlsEntry> heldBound = getDirectHamonBreathHoldInput(key, heldModifiers.physical());
			if (heldBound.isEmpty()) {
				heldBound = bindings.forMethod(modifier, InputMethod.HOLD);
			}
			List<AbilityControlsEntry> clickBound = bindings.forMethod(modifier, InputMethod.CLICK);
			boolean reachesAbilities = keyReachesAbilities(key, heldModifiers);
			boolean inContainer = PowerHud.isInContainerScreen();
			if (binds != null && !bindings.selectsSlot() && reachesAbilities && !ZeroingSpectatorAccess.isRestricted(mc.player)) {
				var temporal = binds.resolveTemporal(modifier);
				if (temporal != null && temporal.ability() != null && AbilityInputState.isInputActive(
						AbilityInputState.withValue(temporal.ability().clientInputState), inContainer)) {
					input.temporal = temporal;
					input.bound = true;
					return input;
				}
			}

			if (!(heldBound.isEmpty() && clickBound.isEmpty())) {
				input.bound = true;
				Predicate<AbilityInputState> filter = inputState -> reachesAbilities && AbilityInputState.isInputActive(inputState, inContainer);
				ClientControlScheme.setPrioritizedAbility(input.heldAbility, heldBound, filter);
				ClientControlScheme.setPrioritizedAbility(input.clickAbility, clickBound, filter);
				if (isMouseButton(key) && standArmsTakeMouseButtons()) {
					keepWhatArmsDo(key, input.heldAbility);
					keepWhatArmsDo(key, input.clickAbility);
					input.bound = input.heldAbility.baseAbility != null || input.clickAbility.baseAbility != null;
				}
			}
		}
		
		return input;
	}

	private List<AbilityControlsEntry> getDirectHamonBreathHoldInput(ClientKey key, KeyModifier keyModifier) {
		if (isHamonBreathInput(key, keyModifier) && canUseDirectHamonBreathInput()) {
			return Collections.singletonList(new AbilityControlsEntry(PowerClass.PLAYER_POWER, ModPlayerPowers.HAMON.get().getId(), "hamon_breath"));
		}
		return Collections.emptyList();
	}
	
	@Nullable
	protected ClientControlScheme getCurControlScheme(Power<?> power) {
		if (power != null && power.hasPower()) {
			return AllControlSchemes.getForPowerType(power.getPowerType());
		}
		return null;
	}
	
	static class CurInput {
		private static CurInput instance = new CurInput();
		
		public final BaseAndActiveAbility heldAbility = new BaseAndActiveAbility();
		public final BaseAndActiveAbility clickAbility = new BaseAndActiveAbility();
		@Nullable public TemporalSuspensionClientState.Slot temporal;
		// the key has abilities bound, active or not (1.16: an action selected in the key's hotbar)
		public boolean bound;

		public void reset() {
			heldAbility.reset();
			clickAbility.reset();
			temporal = null;
			bound = false;
		}
	}
	
	public static class BaseAndActiveAbility {
		public Ability baseAbility;
		public AbilityConditionCheck curActiveAbility;
		
		public void set(Ability baseAbility, AbilityConditionCheck curActiveAbility) {
			this.baseAbility = baseAbility;
			this.curActiveAbility = curActiveAbility;
		}
		
		public void reset() {
			this.baseAbility = null;
			this.curActiveAbility = null;
		}
	}
	
	
	// Hotbar stuff
	
	public Map<Hotbar, ClientKey> hotbarsSelection = new IdentityHashMap<>();
	private final List<PendingHotbarUse> pendingReleaseUse = new ArrayList<>();
	/** How long to keep waiting for the selected ability to become usable before giving up (client ticks). */
	private static final int PENDING_RELEASE_USE_TICKS = 10;
	private final Set<Hotbar> toggledHotbarsSelection = Collections.newSetFromMap(new IdentityHashMap<>());
	protected float hotbarsSelectionTimestamp;
	
	public void checkStartHotbarSelection(ClientKey pressedKey, @Nullable ClientControlScheme controlScheme) {
		if (inputsDisabled) return;
		
		if (controlScheme != null) {
			Hotbar wheelHotbar = null;
			ClientControlScheme.MoveGroup curControls = controlScheme.getCurGroup();
			for (Hotbar abilityHotbar : curControls.hotbars) {
				if (abilityHotbar.switchAbilityKey != null && abilityHotbar.switchAbilityKey.keyMatches(pressedKey, getHeldModifiers())
						&& abilityHotbar.hasSelectableSlot()) {
					boolean selected = isHotbarToggleEnabled(abilityHotbar)
							? switchToggledHotbarControls(abilityHotbar)
							: setSelectingAbility(abilityHotbar, pressedKey, true);
					if (selected && wheelHotbar == null) wheelHotbar = abilityHotbar;
				}
			}
			if (ClientModSettings.getSettingsReadOnly().abilitySelectionWheel && wheelHotbar != null) {
				mc.setScreen(new AbilitySelectionWheel(wheelHotbar));
			}
		}
	}
	
	public void checkStopHotbarSelection(ClientKey releasedKey) {
		if (!hotbarsSelection.isEmpty()) {
			boolean releaseToUse = ClientModSettings.getSettingsReadOnly().releaseToUseAbility;
			List<Hotbar> useOnRelease = null;
			// an add-on's ring takes the release over it: no ability of the bars is used by it as well
			if (mc.screen instanceof AbilitySelectionWheel wheel && releasedKey.equals(hotbarsSelection.get(wheel.abilities))
					&& wheel.letGoOnRing()) {
				releaseToUse = false;
			}
			var iter = hotbarsSelection.entrySet().iterator();
			while (iter.hasNext()) {
				var entry = iter.next();
				ClientKey hotbarKey = entry.getValue();
				if (hotbarKey.equals(releasedKey)) {
					if (mc.screen instanceof AbilitySelectionWheel wheel && wheel.abilities == entry.getKey()) {
						wheel.commitHoveredSelection();
					}
					if (releaseToUse && !blockedSelection(entry.getKey())) {
						if (useOnRelease == null) useOnRelease = new ArrayList<>(1);
						useOnRelease.add(entry.getKey());
					}
					iter.remove();
				}
			}
			if (useOnRelease != null) {
				// Deferred to the next client tick on purpose. When the ability selection wheel is open the release
				// arrives while that screen is still up, and the wheel only takes itself down on its next render, so
				// firing here would be swallowed. By the next tick the selection is gone, the wheel has closed and
				// the ability sees the hotbar as no longer being browsed.
				for (Hotbar hotbar : useOnRelease) {
					pendingReleaseUse.add(new PendingHotbarUse(hotbar));
				}
			}
		}
	}
	
	/**
	 * The classic "hold the hotbar key, pick, release to use it" flow, off by default
	 * ({@link ClientModSettings.Settings#releaseToUseAbility}). Releasing the key still commits the choice as it
	 * always did, and the hotbar's own use key keeps working, so both ways are available at once.
	 *
	 * <p>This replays a real press and release of that hotbar's use key rather than resolving the ability itself, so
	 * the release goes down exactly the path a manual press takes - hold/click disambiguation, cooldowns, the
	 * client-side ability state, and whatever key the player has rebound the use key to. Resolving it by hand looked
	 * equivalent but was not: on the tick the wheel closes the selected ability is not yet flagged active, so the
	 * hand-rolled version silently resolved nothing.
	 */
	private void useSelectedHotbarAbility(Hotbar hotbar) {
		if (inputsDisabled || mc.player == null || hotbar.useAbilityKey == null) {
			return;
		}
		if (ZeroingSpectatorAccess.isRestricted(mc.player)
				&& (spectatorZeroingControls == null || spectatorZeroingControls.hotbar() != hotbar)) {
			return;
		}
		if (mc.screen instanceof AbilitySelectionWheel wheel && wheel.abilities == hotbar) {
			wheel.onClose();
		}
		if (mc.screen != null) {
			return;
		}
		HotbarSlot slot = hotbar.getSelected();
		ClientKey useKey = hotbar.useAbilityKey.getKey();
		if (slot == null || slot.selectableAbility() == null || useKey == null) {
			return;
		}
		input(useKey, InputConstants.PRESS, 0, false);
		input(useKey, InputConstants.RELEASE, 0);
	}
	
	public boolean hotbarScroll(double scrollDelta) {
		@Nullable AbilitySelectionWheel curWheel = mc.screen instanceof AbilitySelectionWheel w ? w : null;
		if (mc.screen != null && curWheel == null) return false;
		if (scrollDelta == 0) return false;
		// Picking an ability by scrolling is its own mechanism, separate from the selection wheel, and each can be
		// turned off on its own. Inside the wheel the scroll still moves the highlight, since there the wheel itself
		// is the mechanism the player asked for.
		if (curWheel == null && !ClientModSettings.getSettingsReadOnly().abilitySelectionScroll) return false;
		if (curWheel != null && curWheel.scrollThroughRing(scrollDelta > 0)) return true;
		// an add-on's row beside the bar takes its turn in the scroll, with the wheel open too (H1-D19: the wheel shows it)
		if (!inputsDisabled && ExtraRowControls.onScroll(this, scrollDelta, curWheel)) return true;
		
		boolean scrolledAHotbar = false;
		ClientControlScheme controlScheme = getActiveControlScheme();
		if (controlScheme != null) {
			ClientControlScheme.MoveGroup curControls = controlScheme.getCurGroup();
			for (Hotbar hotbar : curControls.hotbars) {
				if (isSelectingAbility(hotbar)) {
					cycleHotbarSlot(hotbar, scrollDelta > 0, curWheel);
					scrolledAHotbar = true;
				}
			}
		}
		return scrolledAHotbar;
	}
	
	private boolean cycleHotbarSlot(Hotbar hotbar, boolean backwards, @Nullable AbilitySelectionWheel curWheel) {
		int newIndex = ControlSchemeEditorInput.cycleSlot(hotbar.slotIndex, hotbar.selectableSlots(), backwards);
		if (newIndex < 0) {
			return false;
		}
		if (newIndex != hotbar.slotIndex) {
			hotbar.pickSlot(newIndex);
			if (curWheel != null && curWheel.abilities == hotbar) {
				curWheel.setIgnoreMouseUntilMove(OptionalInt.of(newIndex));
			}
		}
		return true;
	}
	
	public boolean hotbarPickSlot(ClientKey digitKey) {
		int numberKey = hotbarNumberKey(digitKey);
		if (numberKey < 0) {
			return false;
		}
		int newIndex = numberKey;

		boolean pickedAHotbarSlot = false;
		ClientControlScheme controlScheme = getActiveControlScheme();
		if (controlScheme != null) {
			ClientControlScheme.MoveGroup curControls = controlScheme.getCurGroup();
			@Nullable AbilitySelectionWheel curWheel = mc.screen instanceof AbilitySelectionWheel w ? w : null;
			for (Hotbar hotbar : curControls.hotbars) {
				if (isSelectingAbility(hotbar) && newIndex < hotbar.slots.size()) {
					int slotIndex = HotbarSelectionRules.slotOfNumberKey(newIndex, hotbar.selectableSlots());
					if (slotIndex >= 0) {
						hotbar.pickSlot(slotIndex);
						if (curWheel != null && curWheel.abilities == hotbar) {
							curWheel.setIgnoreMouseUntilMove(OptionalInt.of(slotIndex));
						}
					}

					pickedAHotbarSlot |= true;
				}
			}
		}
		return pickedAHotbarSlot;
	}

	/** The number key a key is (0 is the first): the nine vanilla hotbar keys, then the bar's tenth key; else -1. */
	int hotbarNumberKey(ClientKey key) {
		Key vanillaKey = key.getVanillaKey();
		int vanillaSlot = -1;
		for (int i = 0; vanillaKey != null && i < mc.options.keyHotbarSlots.length; i++) {
			if (vanillaKey.equals(mc.options.keyHotbarSlots[i].getKey())) {
				vanillaSlot = i;
				break;
			}
		}
		boolean tenthKey = vanillaKeybinds != null
				&& new ClientInputBind(vanillaKeybinds.hotbarSlot10).keyMatches(key, getHeldModifiers());
		return HotbarSelectionRules.numberKeyOfInput(vanillaSlot, tenthKey);
	}

	/** What is drawn under a slot for its number key (0 is the first key), or null. */
	@Nullable
	public String hotbarNumberKeyLabel(int numberKey) {
		KeyMapping tenthKey = vanillaKeybinds != null ? vanillaKeybinds.hotbarSlot10 : null;
		return HotbarSelectionRules.numberKeyLabel(numberKey,
				tenthKey != null && !tenthKey.isUnbound() ? tenthKey.getTranslatedKeyMessage().getString() : null);
	}

	/** Whether some bar of the HUD in use takes the number keys now. */
	public boolean isSelectingAnyHotbar() {
		if (inputsDisabled || mc.player == null) {
			return false;
		}
		ClientControlScheme controlScheme = getActiveControlScheme();
		if (controlScheme != null) {
			for (Hotbar hotbar : controlScheme.getCurGroup().hotbars) {
				if (isSelectingAbility(hotbar)) {
					return true;
				}
			}
		}
		return ExtraRowControls.isSelectingAlone(this);
	}

	public boolean isSelectingAbility(Hotbar hotbar) {
		if (inputsDisabled) {
			return false;
		}
		if (hotbar.alwaysSwitchAbility() || hotbarsSelection.containsKey(hotbar)) {
			return true;
		}
		return isHotbarToggleEnabled(hotbar) && toggledHotbarsSelection.contains(hotbar)
				&& !hasHeldOtherHotbar(hotbar);
	}
	
	public boolean setSelectingAbility(Hotbar hotbar, ClientKey key, boolean selecting) {
		if (selecting) {
			if (hotbarsSelection.isEmpty()) {
				hotbarsSelectionTimestamp = ClientTickHandler.tickCount + ClientUtil.partialTick();
			}
			hotbarsSelection.put(hotbar, key);
			return true;
		}
		else {
			hotbarsSelection.remove(hotbar);
			return false;
		}
	}

	private boolean switchToggledHotbarControls(Hotbar hotbar) {
		if (toggledHotbarsSelection.remove(hotbar)) {
			return false;
		}
		if (toggledHotbarsSelection.isEmpty() && hotbarsSelection.isEmpty()) {
			hotbarsSelectionTimestamp = ClientTickHandler.tickCount + ClientUtil.partialTick();
		}
		toggledHotbarsSelection.clear();
		toggledHotbarsSelection.add(hotbar);
		return true;
	}

	private boolean hasHeldOtherHotbar(Hotbar hotbar) {
		for (Hotbar heldHotbar : hotbarsSelection.keySet()) {
			if (heldHotbar != hotbar) {
				return true;
			}
		}
		return false;
	}

	private boolean isHotbarToggleEnabled(Hotbar hotbar) {
		return false;
	}
	
	public float getHotbarsSelectionTime() {
		float time = ClientTickHandler.tickCount + ClientUtil.partialTick();
		return time - hotbarsSelectionTimestamp;
	}
	
	
	public void onUpdatedControls(ClientControlScheme.MoveGroup newControls) {
		hotbarsSelection.clear();
		toggledHotbarsSelection.clear();
	}
	
	
	@SubscribeEvent(priority = EventPriority.HIGH)
	public void playerMovementInput(MovementInputUpdateEvent event) {
		Player player = event.getEntity();
		Input input = event.getInput();
		// 1.16 ControllerStand.onInputUpdate: a stunned player's own movement keys do nothing
		boolean bound = PlayerVessels.isBound(player);
		boolean movementSuppressed = (mc.getCameraEntity() == player || mc.getCameraEntity() == null)
				&& (bound || ModStatusEffects.isStunned(player));
		if (movementSuppressed) {
			input.forwardImpulse = 0;
			input.leftImpulse = 0;
			input.jumping = false;
			if (bound || player.getVehicle() != null) {
				input.shiftKeyDown = false;
			}
			if (bound) player.setDeltaMovement(Vec3.ZERO);
		}
		float movementMultiplier = 1;

		EntityActionInstance playerAction = LivingComponentAction.getCurEntityAction(player);
		if (playerAction != null) {
			movementMultiplier *= playerAction.userWalkSpeed;
		}
		// 1.16 applied both powers' held slowdowns
		EntityActionInstance playerStandPowerAction = LivingComponentAction.getCurEntityAction(player, PowerClass.STAND);
		if (playerStandPowerAction != null) {
			movementMultiplier *= playerStandPowerAction.userWalkSpeed;
		}
		
		StandEntity stand = ClientGlobals.playerStandEntity;
		if (stand != null) {
			float standMovementMultiplier = 1;
			EntityActionInstance standAction = LivingComponentAction.getCurEntityAction(stand);
			if (standAction != null) {
				standMovementMultiplier *= standAction.userWalkSpeed;
			}
			movementMultiplier *= stand.getUserWalkSpeed(standMovementMultiplier);
		}
		if (handleHamonMeditationInput(player, input)) {
			return;
		}
		if (player.getVehicle() instanceof LeavesGliderEntity glider) {
			glider.setInput(input.left && !movementSuppressed, input.right && !movementSuppressed);
		}
		
		if (movementMultiplier != 1) {
			input.forwardImpulse *= movementMultiplier;
			input.leftImpulse *= movementMultiplier;
			if (movementMultiplier < 1) {
				// 1.16 InputHandler.slowDown: a slowed user also lets go of the sprint key and cannot jump at speed 0
				player.setSprinting(false);
				KeyMapping.set(mc.options.keySprint.getKey(), false);
				if (movementMultiplier == 0) {
					input.jumping = false;
				}
			}
		}
		handleHamonDoubleShiftInput(player, input);
		handleStandLeapInput(player, input, movementMultiplier);
	}

	private boolean handleHamonMeditationInput(Player player, Input input) {
		HamonData hamon = PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).orElse(null);
		if (hamon == null || !hamon.isMeditating()) {
			return false;
		}
		boolean hasInput = input.up || input.down || input.left || input.right || input.jumping;
		if (hamon.getMeditationTicks() >= 40 && hasInput) {
			PacketDistributor.sendToServer(new ClHamonMeditationPacket(false));
		}
		input.up = false;
		input.down = false;
		input.left = false;
		input.right = false;
		input.jumping = false;
		input.forwardImpulse = 0;
		input.leftImpulse = 0;
		return true;
	}

	private void handleHamonDoubleShiftInput(Player player, Input input) {
		int shiftPress = hamonDoubleShift.inputUpdate(input, isVariationKeyHeld());
		if (shiftPress == 2 && canSendHamonDoubleShift(player)) {
			PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).ifPresent(hamon -> {
				hamon.setDoubleShiftPress(player);
			});
			PacketDistributor.sendToServer(new ClHamonDoubleShiftPressPacket());
		}
	}

	private boolean canSendHamonDoubleShift(Player player) {
		return player != null && player.isAlive() && player.onGround()
				&& PlayerPower.getPowerData(player, ModPlayerPowers.HAMON)
				.map(hamon -> hamon.isSkillLearned(ModHamonSkills.LIQUID_WALKING.get()))
				.orElse(false);
	}

	// 1.16: the open bar's power leaps, with jump and sneak on foot, with jump alone while riding (the mount leaps)
	private void handleStandLeapInput(Player player, Input input, float movementMultiplier) {
		Entity playerVehicle = player.getVehicle();
		// on foot a held jump still hops on landing, as in vanilla and 1.16
		boolean jumpHeldFromLeap = leapJumpLatch.swallow(input.jumping);
		if (playerVehicle != null && jumpHeldFromLeap) {
			input.jumping = false;
			return;
		}
		if (player.isFallFlying() || movementMultiplier < 1 || !leapOnGround(player)) {
			return;
		}
		if (!LeapChoice.triggers(player.isPassenger(), input.shiftKeyDown, input.jumping)) {
			return;
		}
		StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
		PlayerPower playerPower = ClientPowerCache.getPower(PowerClass.PLAYER_POWER);
		PlayerPower leapingPower = playerPower != null ? playerPower.leapingPower() : null;
		LeapChoice.Pick pick = LeapChoice.pick(leapBar(),
				standPower != null && standPower.canLeap(), leapingPower != null && leapingPower.canLeap());
		float leapStrength = switch (pick) {
			case STAND -> standPower.leapStrength();
			case PLAYER_POWER -> leapingPower.leapStrength();
			case NONE -> 0.0F;
		};
		if (leapStrength <= 0) {
			return;
		}
		if (!player.isPassenger()) {
			input.shiftKeyDown = false;
		}
		input.jumping = false;
		if (pick == LeapChoice.Pick.PLAYER_POWER) {
			leapingPower.setLeapCooldown(leapingPower.getLeapCooldownPeriod());
		}
		PacketDistributor.sendToServer(ClNoParamsPacket.of(
				pick == LeapChoice.Pick.STAND ? PacketType.STAND_LEAP : PacketType.PLAYER_POWER_LEAP));
		PowerHud.Leap.onClientLeap();
		IPlayerLeap.onLeapFixWrongMovement(player);
		StandUtil.leap(playerVehicle != null ? playerVehicle : player, leapStrength);
		leapJumpLatch.onLeap();
	}
	
	private static class DoubleShiftDetector {
		private boolean hasPrevInput;
		private boolean prevUp;
		private boolean prevDown;
		private boolean prevLeft;
		private boolean prevRight;
		private int shiftPresses;
		private int triggerTime;
		private boolean triggerGap;

		private int inputUpdate(Input playerInput, boolean variationHeld) {
			boolean trigger = false;

			if (shiftPresses > 0 && (playerInput.jumping || !checkInputUpdate(playerInput))) {
				reset();
			}
			if (triggerTime > 0 && --triggerTime == 0) {
				reset();
			}
			if (variationHeld) {
				trigger = triggerGap && (shiftPresses == 0 || triggerTime > 0);
				if (trigger) {
					triggerTime = 7;
					if (shiftPresses++ == 0) {
						saveInputState(playerInput);
					}
				}
			}
			triggerGap = !variationHeld;
			return trigger ? shiftPresses : 0;
		}

		private boolean checkInputUpdate(Input thisTick) {
			if (!hasPrevInput) {
				saveInputState(thisTick);
				return true;
			}
			return prevUp == thisTick.up && prevDown == thisTick.down
					&& prevLeft == thisTick.left && prevRight == thisTick.right;
		}

		private void saveInputState(Input input) {
			hasPrevInput = true;
			prevUp = input.up;
			prevDown = input.down;
			prevLeft = input.left;
			prevRight = input.right;
		}

		private void reset() {
			hasPrevInput = false;
			shiftPresses = 0;
			triggerTime = 0;
		}
	}
	
	
	public static final Int2ObjectMap<Direction2D> ARROW_KEYS = Util.make(new Int2ObjectOpenHashMap<>(), map -> {
		map.put(GLFW.GLFW_KEY_LEFT,  Direction2D.LEFT);
		map.put(GLFW.GLFW_KEY_UP,	 Direction2D.UP);
		map.put(GLFW.GLFW_KEY_RIGHT, Direction2D.RIGHT);
		map.put(GLFW.GLFW_KEY_DOWN,  Direction2D.DOWN);
	});
	
	@Nullable
	public static Direction2D getArrowKey(int keyCode) {
		return ARROW_KEYS.get(keyCode);
	}


	// 1.16 shouldVanillaInputStun: vanilla attack and use clicks do nothing while stunned or stopped in someone else's time
	// (!mc.player.canUpdate(): whether the player's own client holds it still, so the LAN host too, whom the server lets
	// move in a guest's stop while his client freezes him; TimeStopState.shouldFreezeClientEntity is the port's analogue).
	// Ability clicks are handled earlier and still reach the server's own stun checks.
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public void cancelVanillaClickInStun(InteractionKeyMappingTriggered event) {
		cancelVanillaClickWhileStunned(event, mc.player != null && ModStatusEffects.isStunned(mc.player),
				mc.player != null && TimeStopState.shouldFreezeClientEntity(mc.player));
	}

	@ApiStatus.Internal
	public static boolean cancelVanillaClickWhileStunned(InteractionKeyMappingTriggered event, boolean stunned,
			boolean stoppedInTime) {
		if (!(stunned || stoppedInTime) || !(event.isAttack() || event.isUseItem())) {
			return false;
		}
		event.setCanceled(true);
		event.setSwingHand(false);
		return true;
	}

	// 1.16 handleMouseClickPowerHud: while its player ran a continuous player action, a vanilla attack or use click whose
	// key had no action selected (or no HUD power) was cancelled, the hand still swinging. A key with abilities bound
	// keeps its own rule (shouldCancelVanillaForAbilityPress), which has already cancelled the press that went off.
	@SubscribeEvent(priority = EventPriority.LOW)
	public void cancelVanillaClickInPlayerAction(InteractionKeyMappingTriggered event) {
		cancelVanillaClickDuringPlayerAction(event,
				keysPressedWithAbility.contains(ClientKey.fromVanillaKeybind(event.getKeyMapping())),
				mc.player != null && Ability.getRunningPlayerAction(mc.player) != null);
	}

	@ApiStatus.Internal
	public static boolean cancelVanillaClickDuringPlayerAction(InteractionKeyMappingTriggered event,
			boolean keyHasAbility, boolean playerAction) {
		if (!playerAction || keyHasAbility || !(event.isAttack() || event.isUseItem())
				|| event.getHand() != InteractionHand.MAIN_HAND) {
			return false;
		}
		event.setCanceled(true);
		return true;
	}

	// 1.16 cancelClickInput: no vanilla click of any kind while meditating. Runs before the other click listeners;
	// ability presses come from the raw key events and still reach the server.
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public void cancelVanillaClickInMeditation(InteractionKeyMappingTriggered event) {
		cancelVanillaClickWhileMeditating(event, mc.player != null
				&& PlayerPower.getPowerData(mc.player, ModPlayerPowers.HAMON)
				.map(HamonData::isMeditating).orElse(false));
	}

	@ApiStatus.Internal
	public static boolean cancelVanillaClickWhileMeditating(InteractionKeyMappingTriggered event, boolean meditating) {
		if (!meditating) {
			return false;
		}
		event.setCanceled(true);
		event.setSwingHand(false);
		return true;
	}

	// 1.16 ZERO_SENSITIVITY: the camera does not turn while stunned (0.6 * s + 0.2 == 0).
	private static final double STUNNED_MOUSE_SENSITIVITY = -1.0 / 3.0;

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public void freezeCameraInStun(CalculatePlayerTurnEvent event) {
		if (mc.player != null && ModStatusEffects.isStunned(mc.player)) {
			event.setMouseSensitivity(STUNNED_MOUSE_SENSITIVITY);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public void fixArrowPunchKick(InteractionKeyMappingTriggered event) {
		if (event.isAttack() && !isValidPlayerAttackTarget(mc.hitResult)) {
			event.setCanceled(true); // prevents kick for "Attempting to attack an invalid entity"
			event.setSwingHand(false);
		}
	}

	public static boolean isValidPlayerAttackTarget(HitResult hitResult) {
		if (hitResult.getType() == HitResult.Type.ENTITY) {
			Entity entity = ((EntityHitResult) hitResult).getEntity();
			if (entity == Minecraft.getInstance().player || entity instanceof AbstractArrow
					/* || entity instanceof ItemEntity || entity instanceof ExperienceOrb */) {
				return false;
			}
		}
		return true;
	}
}
