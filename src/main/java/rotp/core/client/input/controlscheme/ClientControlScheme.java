package rotp.core.client.input.controlscheme;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.client.render.AbilityHotbarVisibility;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.input.AbilityInputState;
import rotp.core.client.input.ExtraRowControls;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.InputHandler.BaseAndActiveAbility;
import rotp.core.client.input.TemporalSuspensionClientState;
import rotp.core.client.input.controlscheme.VariationKey.HeldModifiers;
import rotp.core.client.input.controlscheme.VariationKey.InputModifier;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.config.client.ClientModSettings;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.PowerType;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.ControlSchemeSettings.KeyActiveType;
import rotp.core.powersystem.ability.controls.ControlSchemeSettings.OnKeyPress;
import rotp.core.powersystem.ability.controls.ControlSchemeTemplate;
import rotp.core.powersystem.ability.controls.InputBindTemplate;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.controls.InputUseVanillaMapping;
import rotp.core.powersystem.ability.controls.ControlSchemeTemplate.AbilitiesHotbar;
import rotp.core.powersystem.ability.controls.ControlSchemeTemplate.SeparateBindTemplate;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import com.mojang.datafixers.util.Pair;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.common.util.TriState;

public class ClientControlScheme {
	public PowerClass<?> powerClassCosmetic;
	@Nullable public PowerType powerType;
	/**
	 * 1.16 ControlScheme#hotbarsEnabled: off leaves the HUD hotbars empty and drops the template LMB/RMB
	 * binds (1.16 attack/ability hotbars), so those clicks stay vanilla. Custom keys still work.
	 */
	public boolean hotbarsEnabled = true;
	@ApiStatus.Internal public final Map<String, MoveGroup> moveGroups = new LinkedHashMap<>();
	@ApiStatus.Internal protected MoveGroup curGroup;
	protected static final MoveGroup EMPTY = new MoveGroup("", Component.empty(), null);
	
	public static class MoveGroup {
		public String internalName;
		@ApiStatus.Internal public Component name;
		@ApiStatus.Internal public ClientInputBind toggleHudKey;
		
		@ApiStatus.Internal public List<Bind> binds = new ArrayList<>();
		@ApiStatus.Internal public List<Hotbar> hotbars = new ArrayList<>();
		/** The scheme's Hotbars setting, copied by AllControlSchemes#applyLayouts. */
		public boolean hotbarsEnabled = true;

		protected Map<ClientKey, InputsByKeyModifier> bindsMap = new TreeMap<>(Comparator.comparingInt(ClientKey::keyOrder));
		
		public MoveGroup(String internalName, Component name, ClientInputBind toggleHudKey) {
			this.internalName = internalName;
			this.name = name;
			this.toggleHudKey = toggleHudKey;
		}
		
		/** Whether the player has learned any of its moves, usable now or not: a Pillar Man has none of the other flows'. */
		public boolean hasLearnedMove() {
			return Stream.concat(binds.stream().map(bind -> bind.ability),
					hotbars.stream().flatMap(hotbar -> hotbar.layout.stream()).flatMap(slot -> slot.binds.boundAbilities()))
					.anyMatch(entry -> entry != null && entry.isLearned());
		}

		/* TODO cache the binds map
		 *   only clear the cache when any key changes
		 *   (*including* the vanilla keybinds, on KepMapping#setKey(InputConstants.Key))
		 */
		/**
		 * Keys shown in the open HUD (1.16 ActionsOverlayGui#updateHotkeyUi): its own keys, custom ones
		 * by hudIcon and KeyActiveType whatever their OnKeyPress, plus the other owned powers' visible
		 * OUTSIDE_HUD / ALWAYS custom keys.
		 */
		public Map<ClientKey, InputsByKeyModifier> getBinds() {
			getBinds(true, true);
			addOffHudKeys();
			return bindsMap;
		}

		/** Other owned powers' custom keys that work with their HUD closed (AllControlSchemes#getCustomKeyScheme). */
		protected void addOffHudKeys() {
			List<MoveGroup> earlier = new ArrayList<>();
			for (ClientControlScheme scheme : AllControlSchemes.ofHeldPowers()) {
				MoveGroup group = !scheme.moveGroups.containsValue(this) ? scheme.peekCurGroup() : null;
				if (group == null) continue;
				List<Bind> shown = new ArrayList<>();
				for (Bind bind : group.binds) {
					ClientKey key = bind.input != null && bind.shownInHud(false) && !bind.isForMissingMove() ? bind.input.getKey() : null;
					if (key == null) continue;
					KeyModifier modifier = bind.input.getKeyModifier();
					// the open HUD's own custom key, or an earlier power's, takes the press
					if (hasCustomKey(this, key, modifier, true) || earlier.stream().anyMatch(g -> hasCustomKey(g, key, modifier, false))) continue;
					shown.add(bind);
				}
				for (Bind bind : shown) {
					// this power's key replaces the open HUD's template binds on it
					InputsByKeyModifier onKey = bindsMap.get(bind.input.getKey());
					if (onKey != null) onKey.movesByModifier.remove(bind.input.getKeyModifier());
				}
				shown.forEach(this::addToMap);
				earlier.add(group);
			}
		}

		private static boolean hasCustomKey(MoveGroup group, ClientKey key, KeyModifier modifier, boolean hudActive) {
			for (Bind bind : group.binds) {
				if (bind.customKeyMatches(key, modifier, hudActive)) return true;
			}
			return false;
		}

		/** @param hudActive the power's HUD is the open one (decides custom keys' 1.16 KeyActiveType) */
		public Map<ClientKey, InputsByKeyModifier> getBinds(boolean hudActive) {
			return getBinds(hudActive, false);
		}

		protected Map<ClientKey, InputsByKeyModifier> getBinds(boolean hudActive, boolean forHudDisplay) {
			bindsMap.clear();
			for (Bind bind : binds) {
				if (bind.input != null && bind.listedIn(hudActive, forHudDisplay, hotbarsEnabled) && !bind.isForMissingMove()) {
					addToMap(bind);
				}
			}

			return bindsMap;
		}

		private void addToMap(Bind bind) {
			ClientKey key = bind.input.getKey();
			if (key != null) {
				InputModifier modifier = bind.input.getInputModifier();
				InputMethod inputMethod = bind.inputMethod;

				InputsByKeyModifier keyAllBinds = bindsMap.computeIfAbsent(key,
						__ -> new InputsByKeyModifier());
				Map<InputMethod, List<AbilityControlsEntry>> modifierKeyBinds = keyAllBinds.editMoves(modifier);
				List<AbilityControlsEntry> byInputMethod = modifierKeyBinds.computeIfAbsent(inputMethod,
						__ -> new ArrayList<>());
				byInputMethod.add(bind.ability);
				if (bind.standShiftVariation) {
					keyAllBinds.markLockedShiftUsesBase(inputMethod);
				}
			}
		}
	}
	
	/** The entry of a move of the power these controls are for. */
	AbilityControlsEntry entry(String abilityName) {
		return new AbilityControlsEntry(powerClassCosmetic,
				powerType instanceof PlayerPowerType<?> ? powerType.getId() : null, abilityName);
	}

	/** @param powerTypeId of several powers beside the Stand the one that has the move; null for the chosen one, and for a Stand */
	public static record AbilityControlsEntry(PowerClass<?> powerClass, @Nullable ResourceLocation powerTypeId, String abilityName) {

		public AbilityControlsEntry(PowerClass<?> powerClass, String abilityName) {
			this(powerClass, null, abilityName);
		}

		/** What ClientPowerCache finds the power of the move by. */
		public AbilityId moveId() {
			return new AbilityId(this.powerClass, this.powerTypeId, this.abilityName);
		}

		public AbilityConditionCheck getAbility() {
			AvailableAbilities allAbilities = ClientPowerCache.getAvailableAbilities(moveId());
			AbilityConditionCheck ability = allAbilities.getContextVariationContainer(this.abilityName);
			if (ability == null && ClientModSettings.getSettingsReadOnly().showLockedSlots) {
				Power<?> power = ClientPowerCache.getPower(moveId());
				Ability baseAbility = power != null && power.getMoveset() != null ? power.getMoveset().getAbility(this.abilityName) : null;
				if (baseAbility != null) {
					ConditionCheck unlockCheck = baseAbility.getUnlockConditionCheck(power);
					if (!unlockCheck.isPositive()) {
						ability = allAbilities.getDisplayOnlyContainerFor(baseAbility, unlockCheck);
					}
				}
				if (ability != null) {
					ability.clientInputState = baseAbility.cl_abilityInputState(power)._value;
				}
			}
			return ability;
		}
		
		/** In the current moveset right now (unlocked and valid in the context), not just shown as locked. */
		public boolean isAvailable() {
			AvailableAbilities allAbilities = this.powerClass != null ? ClientPowerCache.getAvailableAbilities(moveId()) : null;
			return allAbilities != null && allAbilities.getContextVariationContainer(this.abilityName) != null;
		}

		/** The player has unlocked this move, whatever keeps it from being used now. */
		public boolean isLearned() {
			Power<?> power = this.powerClass != null ? ClientPowerCache.getPower(moveId()) : null;
			Ability ability = power != null && power.getMoveset() != null ? power.getMoveset().getAbility(this.abilityName) : null;
			return ability != null && ability.isAbilityUnlocked(power);
		}

		/** The player's power has this move at all, usable now or not. An entry that names no power counts as there. */
		public boolean isInMoveset() {
			if (this.powerClass == null) return true;
			Power<?> power = ClientPowerCache.getPower(moveId());
			return power != null && power.getMoveset() != null && power.getMoveset().getAbility(this.abilityName) != null;
		}
	}
	
	public static class Bind {
		public ClientInputBind input;
		public InputMethod inputMethod;
		public AbilityControlsEntry ability;
		/** Added by the player in the controls editor (saved per power type). */
		public boolean custom;
		public OnKeyPress onKeyPress = OnKeyPress.PERFORM;
		public KeyActiveType activeType = KeyActiveType.INSIDE_HUD;
		public boolean visibleInHud = true;
		/** Template bind on the mouse attack/use button (1.16 attack/ability hotbar keys). */
		public boolean attackOrUseButton;
		/** A Stand's template bind declared with Modifier.SHIFT: a variation, which leaves the variation key on the base while it is locked. */
		public boolean standShiftVariation;

		public Bind(ClientInputBind input, InputMethod inputMethod, AbilityControlsEntry ability) {
			this.input = input;
			this.inputMethod = inputMethod;
			this.ability = ability;
		}

		public boolean performsWith(boolean hudActive) {
			return !custom || onKeyPress == OnKeyPress.PERFORM && activeType.canTrigger(hudActive);
		}

		/** 1.16 HUD hotkey list: isVisibleInHud() && getHudInteraction().canTrigger(open), whatever the OnKeyPress. */
		public boolean shownInHud(boolean hudActive) {
			return custom ? visibleInHud && activeType.canTrigger(hudActive) : hudActive;
		}

		/** In a group's key map: the HUD display list, or the keys that perform on press (input). */
		public boolean listedIn(boolean hudActive, boolean forHudDisplay) {
			return forHudDisplay ? shownInHud(hudActive) : performsWith(hudActive);
		}

		/** 1.16 Hotbars OFF emptied the LMB/RMB hotbars: the template binds there neither fire nor show. */
		public boolean listedIn(boolean hudActive, boolean forHudDisplay, boolean hotbarsEnabled) {
			if (!hotbarsEnabled && !custom && attackOrUseButton) return false;
			return listedIn(hudActive, forHudDisplay);
		}

		/** LMB/RMB, or the vanilla attack/use mapping: the keys of 1.16's attack and ability hotbars. */
		public static boolean isAttackOrUseButton(@Nullable InputBindTemplate template) {
			if (template instanceof InputKey key) {
				return key.device == InputKey.InputType.MOUSE && (key.keyCode == 0 || key.keyCode == 1);
			}
			if (template instanceof InputUseVanillaMapping mapping) {
				return "key.attack".equals(mapping.keyMappingName) || "key.use".equals(mapping.keyMappingName)
						|| MovesetBuilder.GRAB_THROW_KEY_MAPPING_NAME.equals(mapping.keyMappingName);
			}
			return false;
		}

		public boolean customKeyMatches(ClientKey key, KeyModifier curModifier, boolean hudActive) {
			return custom && input != null && activeType.canTrigger(hudActive) && input.keyMatches(key, curModifier)
					&& !isForMissingMove();
		}

		/**
		 * The player's own key for a move that is gone, or of an add-on taken out: the controls editor shows no row for it,
		 * so it takes no press and stands in no key list. It stays among the binds, to be saved with the others.
		 */
		public boolean isForMissingMove() {
			return custom && ability != null && !ability.isInMoveset();
		}
	}

	public static class Hotbar {
		public ClientInputBind useAbilityKey;
		@Nullable public ClientInputBind switchAbilityKey;
		/** Slots shown in the HUD, in order (layout minus hidden ones). */
		public List<HotbarSlot> slots = new ArrayList<>();
		/** Every slot in the player's order, hidden ones included. */
		public final List<HotbarSlot> layout = new ArrayList<>();
		public int slotIndex = 0;
		/** The slot the player last picked: the selection comes back to it when it can be used again. */
		@Nullable private HotbarSlot pickedSlot;

		public Hotbar(ClientInputBind useAbilityKey, @Nullable ClientInputBind switchAbilityKey) {
			this.useAbilityKey = useAbilityKey;
			this.switchAbilityKey = switchAbilityKey;
		}

		@Nullable
		public HotbarSlot getSelected() {
			return this.slotIndex >= 0 && this.slotIndex < this.slots.size() ? this.slots.get(this.slotIndex) : null;
		}

		public boolean alwaysSwitchAbility() {
			return switchAbilityKey == null || switchAbilityKey.getKey() == null;
		}

		/** The player's own choice of a slot. */
		public void pickSlot(int index) {
			slotIndex = index;
			pickedSlot = index >= 0 && index < slots.size() ? slots.get(index) : null;
			ExtraRowControls.onPowerSlotPicked(this);
		}

		public boolean[] selectableSlots() {
			boolean[] selectable = new boolean[slots.size()];
			for (int i = 0; i < selectable.length; i++) {
				selectable[i] = slots.get(i).selectableAbility() != null;
			}
			return selectable;
		}

		public boolean hasSelectableSlot() {
			for (HotbarSlot slot : slots) {
				if (slot.selectableAbility() != null) return true;
			}
			return false;
		}

		/** Keeps the selection on a slot with something to use: C and the number keys never leave it on nothing. */
		public void keepSelectionOnUsableSlot() {
			int picked = pickedSlot != null ? slots.indexOf(pickedSlot) : -1;
			slotIndex = HotbarSelectionRules.keepOnUsableSlot(slotIndex, picked, selectableSlots());
		}

		/** Rebuilds the HUD slots from the layout (1.16 ActionsHotbar#getEnabledActions). */
		public void applyLayout(boolean hotbarsEnabled) {
			slots.clear();
			if (hotbarsEnabled) {
				for (HotbarSlot slot : layout) {
					if (!slot.hidden) {
						slot.index = slots.size();
						slots.add(slot);
					}
				}
			}
			if (slotIndex >= slots.size()) {
				slotIndex = 0;
			}
		}
	}
	
	public static class HotbarSlot {
		public int index;
		public final InputsByKeyModifier binds = new InputsByKeyModifier(true);
		/** Disabled in the controls editor: kept out of the HUD hotbar. */
		public boolean hidden;

		public HotbarSlot(int index) {
			this.index = index;
		}

		/** Name the saved layout uses for this slot: its first base ability. */
		@Nullable
		public String layoutKey() {
			AbilityControlsEntry first = null;
			for (KeyModifier modifier : KeyModifier.values()) {
				var moves = binds.layoutMoves(modifier);
				if (moves == null) continue;
				for (InputMethod inputMethod : InputMethod.values()) {
					List<AbilityControlsEntry> entries = moves.get(inputMethod);
					if (entries != null && !entries.isEmpty()) {
						if (modifier == KeyModifier.NONE) return entries.get(0).abilityName();
						if (first == null) first = entries.get(0);
					}
				}
			}
			return first != null ? first.abilityName() : null;
		}

		public boolean hasAbility(String abilityName) {
			return binds.boundAbilities().anyMatch(entry -> entry.abilityName().equals(abilityName));
		}

		public InputsByKeyModifier getBinds() {
			return binds;
		}
		
		@Nullable
		public AbilityControlsEntry getBaseBind(InputMethod inputMethod) {
			return binds.getFirst(KeyModifier.NONE, inputMethod);
		}

		/** What the slot draws in the HUD the player has now; a locked one only with the "Show locked abilities" setting. */
		@Nullable
		public AbilityConditionCheck showAbility() {
			TriState forContainerMenu = PowerHud.isInContainerScreen() ? TriState.TRUE : TriState.FALSE;
			return showAbility(forContainerMenu, AbilityControlsEntry::getAbility, AbilityControlsEntry::isAvailable);
		}

		@Nullable
		AbilityConditionCheck showAbility(TriState forContainerMenu, Function<AbilityControlsEntry, AbilityConditionCheck> lookup,
				Predicate<AbilityControlsEntry> available) {
			for (InputMethod inputMethod : InputMethod.values()) {
				AbilityControlsEntry abilityEntry = getBaseBind(inputMethod);
				if (abilityEntry != null) {
					AbilityConditionCheck ability = lookup.apply(abilityEntry);
					if (ability != null && AbilityInputState.showAbilityInHUD(ability, forContainerMenu) && visibleOnBar(ability)) {
						return ability;
					}
				}
			}
			return independentVariation(forContainerMenu, lookup, available);
		}

		/** What the player can select the slot for: drawn, and not just the look of a locked slot. */
		@Nullable
		public AbilityConditionCheck selectableAbility() {
			TriState forContainerMenu = PowerHud.isInContainerScreen() ? TriState.TRUE : TriState.FALSE;
			return selectableAbility(forContainerMenu, AbilityControlsEntry::getAbility, AbilityControlsEntry::isAvailable);
		}

		@Nullable
		AbilityConditionCheck selectableAbility(TriState forContainerMenu, Function<AbilityControlsEntry, AbilityConditionCheck> lookup,
				Predicate<AbilityControlsEntry> available) {
			for (InputMethod inputMethod : InputMethod.values()) {
				AbilityControlsEntry abilityEntry = getBaseBind(inputMethod);
				if (abilityEntry != null && available.test(abilityEntry)) {
					AbilityConditionCheck ability = lookup.apply(abilityEntry);
					if (ability != null && AbilityInputState.showAbilityInHUD(ability, forContainerMenu) && visibleOnBar(ability)) {
						return ability;
					}
				}
			}
			return independentVariation(forContainerMenu, lookup, available);
		}

		@Nullable
		private AbilityConditionCheck independentVariation(TriState forContainerMenu,
				Function<AbilityControlsEntry, AbilityConditionCheck> lookup, Predicate<AbilityControlsEntry> available) {
			for (var entries : binds.variationMoves.values()) {
				for (AbilityControlsEntry entry : entries) {
					AbilityConditionCheck checked = available.test(entry) ? lookup.apply(entry) : null;
					if (checked != null && checked.ability.canSelectHotbarSlotAsVariation()
							&& AbilityInputState.showAbilityInHUD(checked, forContainerMenu) && visibleOnBar(checked)) {
						return checked;
					}
				}
			}
			return null;
		}

		/**
		 * Whether an add-on's display setting leaves the ability on the skill bar and in the wheel
		 * ({@link AbilityHotbarVisibility}). Display only: the slot's binds, its key and the saved layout stay as they are.
		 */
		public static boolean visibleOnBar(@Nullable AbilityConditionCheck ability) {
			return ability == null || ability.ability == null || AbilityHotbarVisibility.isVisible(ability.ability.abilityId);
		}
	}
	
	public static class InputsByKeyModifier {
		public final Map<KeyModifier, Map<InputMethod, List<AbilityControlsEntry>>> movesByModifier = new EnumMap<>(KeyModifier.class);
		private final Map<InputMethod, List<AbilityControlsEntry>> variationMoves = new EnumMap<>(InputMethod.class);
		@Nullable private InputsByKeyModifier temporalVariationView;
		private final boolean lockedShiftUsesBase;
		private final Set<InputMethod> lockedShiftUsesBaseFor = EnumSet.noneOf(InputMethod.class);
		private final List<DeclaredMove> declaredMoves = new ArrayList<>();

		private record DeclaredMove(@Nullable InputKey.Modifier modifier, InputMethod inputMethod, AbilityControlsEntry entry) {}

		public InputsByKeyModifier() {
			this(false);
		}
		
		/**
		 * @param lockedShiftUsesBase hotbar slots: a variation that isn't available leaves the
		 * variation key on the slot's base ability. 1.16 (ActionsOverlayGui#resolveVisibleActionInSlot)
		 * only switched to the shift variation once it was unlocked, and then for the whole slot,
		 * so a modifier with its own variation never falls back to the base per input method.
		 */
		public InputsByKeyModifier(boolean lockedShiftUsesBase) {
			this.lockedShiftUsesBase = lockedShiftUsesBase;
		}

		/**
		 * The same 1.16 rule for one input method of a separate key, as a Stand's variation on LMB (Concentrated
		 * Emerald Splash under the splash). Grab and charged heavy do not ask it: they are no variations, and
		 * while a target is grabbed that key must not turn into a heavy punch.
		 */
		public void markLockedShiftUsesBase(InputMethod inputMethod) {
			lockedShiftUsesBaseFor.add(inputMethod);
		}

		/** A move of the moveset's template, kept as declared so that the slot can follow the variation key. */
		public void declare(@Nullable InputKey.Modifier modifier, InputMethod inputMethod, AbilityControlsEntry entry) {
			declaredMoves.add(new DeclaredMove(modifier, inputMethod, entry));
		}

		/** Reapply the declared moves when the physical key for declared CONTROL changes. */
		public void applyDeclaredMoves() {
			movesByModifier.clear();
			variationMoves.clear();
			for (DeclaredMove move : declaredMoves) {
				editMoves(ClientInputBind.toInputModifier(move.modifier()))
						.put(move.inputMethod(), Collections.singletonList(move.entry()));
			}
		}

		private Map<InputMethod, List<AbilityControlsEntry>> editMoves(InputModifier modifier) {
			return modifier == InputModifier.VARIATION ? variationMoves
					: movesByModifier.computeIfAbsent(modifier.physical(), __ -> new EnumMap<>(InputMethod.class));
		}

		@Nullable
		private Map<InputMethod, List<AbilityControlsEntry>> moves(InputModifier modifier, boolean legacyProjection) {
			if (modifier == InputModifier.VARIATION) {
				return legacyProjection && variationMoves.isEmpty() ? movesByModifier.get(VariationKey.modifier()) : variationMoves;
			}
			return movesByModifier.get(modifier.physical());
		}

		/** Keep the modifier order used by layouts saved before Variation had its own routing identity. */
		@Nullable
		Map<InputMethod, List<AbilityControlsEntry>> layoutMoves(KeyModifier modifier) {
			return modifier == VariationKey.modifier() && !variationMoves.isEmpty() ? variationMoves : movesByModifier.get(modifier);
		}

		@ApiStatus.Internal
		public boolean hasMoves() {
			return !variationMoves.isEmpty() || !movesByModifier.isEmpty();
		}

		private Stream<AbilityControlsEntry> boundAbilities() {
			return Stream.concat(movesByModifier.values().stream(), Stream.of(variationMoves))
					.flatMap(moves -> moves.values().stream().flatMap(List::stream));
		}

		@ApiStatus.Internal
		public InputModifier resolveModifier(HeldModifiers held) {
			InputModifier primary = held.primary();
			if (!held.variationHeld() || hasMoves(primary)) {
				return primary;
			}
			InputModifier secondary = held.secondary();
			return hasMoves(secondary) ? secondary : InputModifier.VARIATION;
		}

		private boolean hasMoves(InputModifier modifier) {
			Map<InputMethod, List<AbilityControlsEntry>> moves = moves(modifier, false);
			return modifier != InputModifier.NONE && moves != null && !moves.isEmpty();
		}

		@ApiStatus.Internal
		public boolean hasMoves(InputModifier modifier, InputMethod method) {
			Map<InputMethod, List<AbilityControlsEntry>> moves = moves(modifier, false);
			return moves != null && moves.containsKey(method);
		}

		@ApiStatus.Internal
		@Nullable
		public TemporalSuspensionClientState.Slot resolveTemporal(InputModifier modifier) {
			boolean variation = modifier == InputModifier.VARIATION;
			if (!variation || variationMoves.isEmpty()) {
				return TemporalSuspensionClientState.resolveSlot(this, modifier.physical(), variation);
			}

			// The existing temporal resolver accepts a KeyModifier. Give it a view of the selected route and the base.
			if (temporalVariationView == null) {
				temporalVariationView = new InputsByKeyModifier();
			}
			var projected = temporalVariationView.movesByModifier;
			projected.clear();
			var base = movesByModifier.get(KeyModifier.NONE);
			if (base != null) {
				projected.put(KeyModifier.NONE, base);
			}
			KeyModifier projection = VariationKey.modifier();
			projected.put(projection, variationMoves);
			return TemporalSuspensionClientState.resolveSlot(temporalVariationView, projection, true);
		}

		public List<AbilityControlsEntry> getAll(@Nonnull KeyModifier curModifier, InputMethod inputMethod) {
			return getAll(curModifier, inputMethod, AbilityControlsEntry::isAvailable);
		}
		
		List<AbilityControlsEntry> getAll(@Nonnull KeyModifier curModifier, InputMethod inputMethod,
				Predicate<AbilityControlsEntry> isAvailable) {
			InputModifier projection = curModifier == VariationKey.modifier() ? InputModifier.VARIATION : InputModifier.of(curModifier);
			return getAll(projection, inputMethod, isAvailable, true);
		}

		@ApiStatus.Internal
		public List<AbilityControlsEntry> getAll(InputModifier curModifier, InputMethod inputMethod) {
			return getAll(curModifier, inputMethod, AbilityControlsEntry::isAvailable, false);
		}

		private List<AbilityControlsEntry> getAll(InputModifier curModifier, InputMethod inputMethod,
				Predicate<AbilityControlsEntry> isAvailable, boolean legacyProjection) {
			List<AbilityControlsEntry> list = null;
			Map<InputMethod, List<AbilityControlsEntry>> modifiedBinds = moves(curModifier, legacyProjection);
			if (modifiedBinds != null) {
				list = modifiedBinds.get(inputMethod);
			}
			if (curModifier == InputModifier.NONE && baseGaveWayToShift(isAvailable, legacyProjection)) {
				list = moves(InputModifier.VARIATION, legacyProjection).get(inputMethod);
			}
			else if ((list == null || list.isEmpty()) && curModifier != InputModifier.NONE) {
				// 1.16 swapped the whole hotbar slot to its shift variation: a variation bound only as a click
				// (or only as a hold) must not borrow the base ability for the other input method.
				if (!(lockedShiftUsesBase && modifierOwnsSlot(curModifier, isAvailable, legacyProjection))) {
					list = getAll(InputModifier.NONE, inputMethod, isAvailable, legacyProjection);
				}
			}
			else if ((lockedShiftUsesBase || lockedShiftUsesBaseFor.contains(inputMethod)) && curModifier == InputModifier.VARIATION
					&& list.stream().noneMatch(isAvailable)) {
				Map<InputMethod, List<AbilityControlsEntry>> baseBinds = movesByModifier.get(KeyModifier.NONE);
				List<AbilityControlsEntry> baseList = baseBinds != null ? baseBinds.get(inputMethod) : null;
				if (baseList != null && !baseList.isEmpty()) {
					list = baseList;
				}
			}
			return list != null ? list : Collections.emptyList();
		}
		
		/**
		 * A hotbar slot whose base has nothing to do now while its variation has (Sheer Heart Attack sent out, only its
		 * recall left): the slot shows the variation and the plain key uses it, as a slot of its own did, so the bar never
		 * loses what can be used.
		 */
		private boolean baseGaveWayToShift(Predicate<AbilityControlsEntry> isAvailable, boolean legacyProjection) {
			if (!lockedShiftUsesBase) {
				return false;
			}
			Map<InputMethod, List<AbilityControlsEntry>> base = movesByModifier.get(KeyModifier.NONE);
			if (base == null || base.isEmpty()) {
				return false;
			}
			for (List<AbilityControlsEntry> entries : base.values()) {
				if (entries.stream().anyMatch(isAvailable)) {
					return false;
				}
			}
			return modifierOwnsSlot(InputModifier.VARIATION, isAvailable, legacyProjection);
		}

		/** The modifier has its own variation on this slot (the variation key's: one that is available) under any input method. */
		private boolean modifierOwnsSlot(InputModifier modifier, Predicate<AbilityControlsEntry> isAvailable, boolean legacyProjection) {
			Map<InputMethod, List<AbilityControlsEntry>> binds = moves(modifier, legacyProjection);
			if (binds != null) {
				for (List<AbilityControlsEntry> entries : binds.values()) {
					if (entries != null && !entries.isEmpty()
							&& (modifier != InputModifier.VARIATION || entries.stream().anyMatch(isAvailable))) {
						return true;
					}
				}
			}
			return false;
		}
		
		@Nullable
		public AbilityControlsEntry getFirst(@Nonnull KeyModifier curModifier, InputMethod inputMethod) {
			List<AbilityControlsEntry> list = getAll(curModifier, inputMethod);
			return !list.isEmpty() ? list.get(0) : null;
		}

		@ApiStatus.Internal
		@Nullable
		public AbilityControlsEntry getFirst(InputModifier curModifier, InputMethod inputMethod) {
			List<AbilityControlsEntry> list = getAll(curModifier, inputMethod);
			return !list.isEmpty() ? list.get(0) : null;
		}
	}


	public boolean hasAbility(Predicate<AbilityControlsEntry> condition) {
		MoveGroup moves = this.getCurGroup();
		for (var bind : moves.binds) {
			if (condition.test(bind.ability)) {
				return true;
			}
		}
		
		for (var hotbar : moves.hotbars) {
			for (var hotbarSlot : hotbar.slots) {
				if (hotbarSlot.binds.boundAbilities().anyMatch(condition)) {
					return true;
				}
			}
		}
		
		return false;
	}
	
	
	@Nonnull
	public MoveGroup getCurGroup() {
		if (curGroup == null) {
			setCurGroup(moveGroups.values().stream().findFirst().orElse(EMPTY));
		}
		return curGroup;
	}

	/** getCurGroup without selecting it (selecting clears the hotbar selection). */
	@Nullable
	protected MoveGroup peekCurGroup() {
		return curGroup != null ? curGroup : moveGroups.values().stream().findFirst().orElse(null);
	}

	private static ClientControlScheme noHud;

	/** No power's HUD open: a scheme whose key list only has the owned powers' off-HUD custom keys. */
	public static ClientControlScheme noHudKeys() {
		if (noHud == null) {
			noHud = new ClientControlScheme();
			noHud.curGroup = EMPTY;
		}
		return noHud;
	}

	protected void setCurGroup(MoveGroup moveGroup) {
		if (this.curGroup != moveGroup) {
			this.curGroup = moveGroup;
			InputHandler.getInstance().onUpdatedControls(moveGroup);
		}
	}

	/** To the first group with a move the player has learned; the very first where there is none. */
	public void resetToFirstGroup() {
		setCurGroup(moveGroups.values().stream().filter(MoveGroup::hasLearnedMove).findFirst()
				.orElseGet(() -> moveGroups.values().stream().findFirst().orElse(EMPTY)));
	}

	/** To the next group with a move the player has learned; false, with nothing changed, after the last one. */
	public boolean selectNextGroup() {
		MoveGroup current = getCurGroup();
		boolean pastCurrent = false;
		for (MoveGroup group : moveGroups.values()) {
			if (pastCurrent && group.hasLearnedMove()) {
				setCurGroup(group);
				return true;
			}
			pastCurrent |= group == current;
		}
		return false;
	}
	
	/** This power's HUD is the open one, so its hotbars and template keys are in use. */
	public boolean isHudActive() {
		return InputHandler.getInstance().getActiveControlScheme() == this;
	}

	/** A custom key of the current group is bound to this input and active in this HUD state. */
	public boolean hasCustomBindFor(ClientKey key, KeyModifier currentModifier, boolean hudActive) {
		for (Bind bind : getCurGroup().binds) {
			if (bind.customKeyMatches(key, currentModifier, hudActive)) {
				return true;
			}
		}
		return false;
	}

	/** 1.16 OnKeyPress.SELECT: the key selects its ability's hotbar slot and opens this power's HUD. */
	protected boolean selectByCustomKey(ClientKey key, KeyModifier currentModifier, boolean hudActive) {
		if (!hotbarsEnabled) return false;
		MoveGroup controls = getCurGroup();
		for (Bind bind : controls.binds) {
			if (bind.onKeyPress == OnKeyPress.SELECT && bind.customKeyMatches(key, currentModifier, hudActive)) {
				for (Hotbar hotbar : controls.hotbars) {
					for (int i = 0; i < hotbar.slots.size(); i++) {
						if (hotbar.slots.get(i).hasAbility(bind.ability.abilityName())) {
							hotbar.pickSlot(i);
							if (!hudActive) {
								InputHandler input = InputHandler.getInstance();
								if (powerClassCosmetic == PowerClass.STAND) {
									input.setStandHud(NoSummonStandType.standHudAfterModeKey(input.getStandHud(), input.isOwnStandOut()));
								}
								else {
									if (ClientPowerCache.getPower(powerClassCosmetic) instanceof PlayerPower several
											&& powerType instanceof PlayerPowerType<?> type && several.choosePower(type)) {
										ClientPowerCache.refreshPower(several);
									}
									input.curPowerClassToggle = powerClassCosmetic;
								}
							}
							return true;
						}
					}
				}
			}
		}
		return false;
	}

	public List<AbilityControlsEntry> getBindsWithModifier(InputMethod keyInputMethod, ClientKey key, KeyModifier currentModifier) {
		boolean hudActive = isHudActive();
		if (keyInputMethod == InputMethod.CLICK && selectByCustomKey(key, currentModifier, hudActive)) {
			return Collections.emptyList();
		}
		InputsByKeyModifier binds = getKeyBindings(key, legacyHeldModifiers(currentModifier), hudActive);
		return binds != null ? binds.getAll(currentModifier, keyInputMethod) : Collections.emptyList();
	}

	public record PressBindings(@Nullable InputsByKeyModifier binds, boolean selectsSlot) {
		public List<AbilityControlsEntry> forMethod(KeyModifier modifier, InputMethod inputMethod) {
			return binds == null || selectsSlot && inputMethod == InputMethod.CLICK
					? Collections.emptyList() : binds.getAll(modifier, inputMethod);
		}

		@ApiStatus.Internal
		public List<AbilityControlsEntry> forMethod(InputModifier modifier, InputMethod inputMethod) {
			return binds == null || selectsSlot && inputMethod == InputMethod.CLICK
					? Collections.emptyList() : binds.getAll(modifier, inputMethod);
		}
	}

	public PressBindings getPressBindings(ClientKey key, KeyModifier currentModifier) {
		return getPressBindings(key, legacyHeldModifiers(currentModifier));
	}

	private static HeldModifiers legacyHeldModifiers(KeyModifier modifier) {
		boolean variation = modifier == VariationKey.modifier();
		return new HeldModifiers(modifier, variation, variation);
	}

	@ApiStatus.Internal
	public PressBindings getPressBindings(ClientKey key, HeldModifiers heldModifiers) {
		boolean hudActive = isHudActive();
		InputsByKeyModifier binds = getKeyBindings(key, heldModifiers, hudActive);
		return new PressBindings(binds, selectByCustomKey(key, heldModifiers.physical(), hudActive));
	}

	@Nullable
	private InputsByKeyModifier getKeyBindings(ClientKey key, HeldModifiers heldModifiers, boolean hudActive) {
		MoveGroup controls = getCurGroup();
		if (!hudActive && hasCustomBindFor(key, heldModifiers.physical(), false)) {
			// reached through a custom key of a closed HUD: that key's binds only, not this power's hotbars
			return controls.getBinds(false).get(key);
		}

		for (Hotbar hotbar : controls.hotbars) {
			if (hotbar.useAbilityKey != null && hotbar.useAbilityKey.keyMatches(key, heldModifiers)) {
				HotbarSlot slot = hotbar.getSelected();
				return slot != null ? slot.getBinds() : null;
			}
		}
		
		return controls.getBinds(hudActive).get(key);
	}

	public static void setPrioritizedAbility(BaseAndActiveAbility dest, 
			List<AbilityControlsEntry> abilityNames, @Nullable Predicate<AbilityInputState> filter) {
		dest.reset();
		// FIXME shit code
		Stream<Pair<Ability, AbilityConditionCheck>> stream = abilityNames.stream()
				.map(abilityName -> {
					Power<?> power = ClientPowerCache.getPower(abilityName.moveId());
					if (power == null) {
						return null;
					}
					Ability baseAbility = power.getMoveset().getAbility(abilityName.abilityName);
					AbilityConditionCheck resolvedAbility = abilityName.getAbility();
					return baseAbility != null && resolvedAbility != null ? Pair.of(baseAbility, resolvedAbility) : null;
				})
				.filter(Objects::nonNull);
		if (filter != null) {
			stream = stream.filter(a -> filter.test(AbilityInputState.withValue(a.getSecond().clientInputState)));
		}
		
		Pair<Ability, AbilityConditionCheck> ability = stream
				.sorted(Comparator.comparingInt(a -> abilityPriority(a.getSecond(), ClientPowerCache.getPower(a.getFirst().abilityId))))
				.findFirst().orElse(null);
		if (ability != null) {
			dest.set(ability.getFirst(), ability.getSecond());
		}
	}

	static BaseAndActiveAbility target = new BaseAndActiveAbility();
	@Nullable
	public static AbilityConditionCheck prioritizedAbility(
			List<AbilityControlsEntry> abilityNames, @Nullable Predicate<AbilityInputState> filter) {
		setPrioritizedAbility(target, abilityNames, filter);
		return target.curActiveAbility;
	}
	
	protected static int abilityPriority(AbilityConditionCheck ability, Power<?> abilityCtx) {
		if (!ability.conditionCheck.isPositive()) {
			return 3;
		}
		if (ability.ability.getAbilityUsageCategory() == AbilityUsageGroup.GRAB) {
			return 0;
		}
		return AbilityInputState.withValue(ability.clientInputState).getFlag(AbilityInputState.HIGH_PRIORITY) ? 1 : 2;
	}
	
	
	private static boolean isStandShiftVariation(PowerClass<?> powerClass, InputBindTemplate input) {
		return powerClass == PowerClass.STAND && input instanceof InputKey key && key.modifier == InputKey.Modifier.SHIFT;
	}

	public static ClientControlScheme create(ControlSchemeTemplate template, PowerType powerType) {
		ClientControlScheme controls = new ClientControlScheme();
		PowerClass<?> powerClass = powerType.getPowerClass();
		controls.powerClassCosmetic = powerClass;
		controls.powerType = powerType;

		for (ControlSchemeTemplate.GroupTemplate groupTemplate : template.groups.values()) {
			if (groupTemplate.isEmpty()) continue;
			
			InputBindTemplate toggleHudKey = groupTemplate.toggleHudKey;
			if (toggleHudKey == null) {
				if (powerClass == PowerClass.STAND) {
					toggleHudKey = new InputUseVanillaMapping(InputHandler.getInstance().vanillaKeybinds.summonStand);
				}
				else {
					toggleHudKey = new InputUseVanillaMapping(InputHandler.getInstance().vanillaKeybinds.playerPowerHUD);
				}
			}
			ClientInputBind toggleHudKeybind = ClientInputBind.toClientInput(toggleHudKey);
			
			ClientControlScheme.MoveGroup group = new ClientControlScheme.MoveGroup(groupTemplate.name, 
					Component.translatable(groupTemplate.name), toggleHudKeybind);
			controls.moveGroups.put(groupTemplate.name, group);
			
			// separate binds
			for (Map.Entry<String, Pair<InputMethod, InputBindTemplate>> bind : groupTemplate.separateBinds.entrySet()) {
				var input = bind.getValue();
				InputBindTemplate inputBindTemplate = input.getSecond();
				ClientInputBind inputBind = ClientInputBind.toClientInput(inputBindTemplate);
				if (inputBind != null) {
					InputMethod inputMethod = input.getFirst();
					String abilityName = bind.getKey();
					AbilityControlsEntry ability = controls.entry(abilityName);
					Bind templateBind = new Bind(inputBind, inputMethod, ability);
					templateBind.attackOrUseButton = Bind.isAttackOrUseButton(inputBindTemplate);
					templateBind.standShiftVariation = isStandShiftVariation(powerClass, inputBindTemplate);
					group.binds.add(templateBind);
				}
			}
			for (SeparateBindTemplate bind :
					groupTemplate.additionalSeparateBinds) {
				ClientInputBind inputBind =
						ClientInputBind.toClientInput(bind.input());
				if (inputBind != null) {
					AbilityControlsEntry ability = controls.entry(bind.ability());
					Bind templateBind = new Bind(
							inputBind, bind.inputMethod(), ability);
					templateBind.attackOrUseButton = Bind.isAttackOrUseButton(bind.input());
					templateBind.standShiftVariation = isStandShiftVariation(powerClass, bind.input());
					group.binds.add(templateBind);
				}
			}
			
			// ability hotbars
			for (AbilitiesHotbar hotbarTemplate : groupTemplate.hotbars) {
				int i = 0;
				Hotbar clientHotbar = new Hotbar(
						ClientInputBind.toClientInput(hotbarTemplate.useAbilityKey), 
						ClientInputBind.toClientInput(hotbarTemplate.switchAbilityKey));
				for (Map<InputKey.Modifier, Map<InputMethod, String>> slotTemplate : hotbarTemplate.slots) {
					HotbarSlot slot = new HotbarSlot(i++);
					for (var slotVariation : slotTemplate.entrySet()) {
						InputKey.Modifier modifier = slotVariation.getKey();
						for (var abilityEntry : slotVariation.getValue().entrySet()) {
							slot.binds.declare(modifier, abilityEntry.getKey(), controls.entry(abilityEntry.getValue()));
						}
					}
					slot.binds.applyDeclaredMoves();
					clientHotbar.slots.add(slot);
					clientHotbar.layout.add(slot);
				}
				group.hotbars.add(clientHotbar);
			}
		}
		
		return controls;
	}
	
}
