package rotp.core.client.input;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.core.api.temporal.TemporalSuspension.Action;
import rotp.core.api.temporal.TemporalSuspension.Phase;
import rotp.core.api.temporal.TemporalSuspension.Snapshot;
import rotp.core.api.temporal.TemporalSuspensionInput;
import rotp.core.api.temporal.TemporalSuspensionInput.SlotIcons;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.input.controlscheme.ClientControlScheme.AbilityControlsEntry;
import rotp.core.client.input.controlscheme.ClientControlScheme.InputsByKeyModifier;
import rotp.core.client.input.controlscheme.VariationKey;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.event.level.LevelEvent;

@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class TemporalSuspensionClientState {
	private static final Map<AbilityId, Snapshot> SNAPSHOTS = new HashMap<>();
	@Nullable private static LocalPlayer owner;
	@Nullable private static ClientLevel level;

	private TemporalSuspensionClientState() {}

	public static void receive(Player recipient, AbilityId abilityId, Snapshot incoming) {
		Minecraft mc = Minecraft.getInstance();
		if (recipient == null || recipient != mc.player || mc.level == null) {
			return;
		}
		updateScope(mc);
		if (isNewer(SNAPSHOTS.get(abilityId), incoming)) {
			SNAPSHOTS.put(abilityId, incoming);
		}
	}

	private static void updateScope(Minecraft mc) {
		if (owner != mc.player || level != mc.level) {
			clear();
			owner = mc.player;
			level = mc.level;
		}
	}

	@SubscribeEvent
	static void onLevelUnload(LevelEvent.Unload event) {
		if (level == event.getLevel()) clear();
	}

	public static void clear() {
		SNAPSHOTS.clear();
		owner = null;
		level = null;
	}

	static boolean isNewer(@Nullable Snapshot previous, Snapshot incoming) {
		if (previous == null || previous.sessionId() != incoming.sessionId()) {
			return previous == null || incoming.sessionId() > previous.sessionId();
		}
		if (previous.phase() == Phase.IDLE || incoming.segmentOrdinal() < previous.segmentOrdinal()) {
			return false;
		}
		if (incoming.revision() != previous.revision()) {
			return incoming.revision() > previous.revision();
		}
		return incoming.segmentOrdinal() == previous.segmentOrdinal()
				&& (incoming.phase() == previous.phase() && incoming.serverGameTick() > previous.serverGameTick()
						|| previous.phase() == Phase.OPENING && incoming.phase() == Phase.ACTIVE
								&& incoming.serverGameTick() >= previous.serverGameTick());
	}

	public static boolean hasSession(AbilityId abilityId) {
		updateScope(Minecraft.getInstance());
		Snapshot snapshot = SNAPSHOTS.get(abilityId);
		return snapshot != null && snapshot.phase() != Phase.IDLE;
	}

	@Nullable
	public static Slot resolveSlot(@Nullable InputsByKeyModifier binds, KeyModifier modifier, boolean variationHeld) {
		updateScope(Minecraft.getInstance());
		if (binds == null || SNAPSHOTS.isEmpty()) {
			return null;
		}
		Slot slot = findSlot(binds, modifier, variationHeld, binds.movesByModifier.get(modifier));
		if (slot == null && modifier != KeyModifier.NONE) {
			slot = findSlot(binds, modifier, variationHeld, binds.movesByModifier.get(KeyModifier.NONE));
		}
		return slot;
	}

	@Nullable
	private static Slot findSlot(InputsByKeyModifier binds, KeyModifier modifier, boolean variationHeld,
			@Nullable Map<InputMethod, List<AbilityControlsEntry>> entries) {
		if (entries == null) {
			return null;
		}
		for (List<AbilityControlsEntry> byInputMethod : entries.values()) {
			for (AbilityControlsEntry entry : byInputMethod) {
				Power<?> power = ClientPowerCache.getPower(entry.moveId());
				Ability base = power != null ? power.getAbility(entry.abilityName()) : null;
				if (!(base instanceof TemporalSuspensionInput temporal)) {
					continue;
				}
				Snapshot snapshot = SNAPSHOTS.get(base.abilityId);
				if (snapshot == null || snapshot.phase() == Phase.IDLE || snapshot.normalAction() == Action.BASE) {
					continue;
				}
				if (variationHeld && snapshot.variationAction() == Action.BASE && hasNativeVariation(binds, modifier, entry)) {
					return null;
				}
				Action action = temporal.temporalActionForInput(power, snapshot, variationHeld);
				AbilityConditionCheck ability = entry.getAbility();
				return new Slot(base, ability, temporal.temporalSuspensionIcons(), snapshot,
						action == Action.BASE ? snapshot.normalAction() : action, action != Action.BASE);
			}
		}
		return null;
	}

	private static boolean hasNativeVariation(InputsByKeyModifier binds, KeyModifier modifier, AbilityControlsEntry base) {
		if (modifier != VariationKey.modifier()) {
			return false;
		}
		Map<InputMethod, List<AbilityControlsEntry>> variation = binds.movesByModifier.get(modifier);
		return variation != null && variation.values().stream().flatMap(List::stream)
				.anyMatch(entry -> entry.powerClass() == base.powerClass() && !entry.equals(base) && entry.isAvailable());
	}

	public record Slot(Ability baseAbility, @Nullable AbilityConditionCheck ability, SlotIcons icons, Snapshot snapshot,
			Action action, boolean modifierAllowsPress) {
		public ResourceLocation spriteId() {
			return icons.spriteIdFor(action, snapshot.phase());
		}

		public String actionTranslationKey() {
			ResourceLocation id = icons.idFor(action);
			return id.getNamespace() + ".ability." + id.getPath();
		}

		public boolean canPress() {
			return modifierAllowsPress && !snapshot.isOpeningLocked(action)
					&& (snapshot.phase() != Phase.SUSPENDED || holdRemaining(0) > 0);
		}

		public float holdRemaining(float partialTick) {
			return remaining(snapshot.holdTicksRemaining(), partialTick);
		}

		public float openingProgress(float partialTick) {
			return snapshot.openerTotalTicks() - remaining(snapshot.openerTicksRemaining(), partialTick);
		}

		private float remaining(int ticks, float partialTick) {
			if (snapshot.phase() == Phase.SUSPENDED && baseAbility instanceof TimeStopAbility
					&& TimeStopRestrictions.isHeldByAbsoluteStop(owner)) {
				return ticks;
			}
			long clientTick = level != null ? level.getGameTime() : snapshot.serverGameTick();
			return Mth.clamp(ticks - (float) Math.max(0L, clientTick - snapshot.serverGameTick()) - partialTick, 0, ticks);
		}
	}
}
