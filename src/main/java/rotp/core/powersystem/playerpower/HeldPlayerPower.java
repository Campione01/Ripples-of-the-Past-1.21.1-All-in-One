package rotp.core.powersystem.playerpower;

import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import rotp.core.api.playerpower.PlayerPowerTransitions.SlotSnapshot;
import rotp.core.api.power.NativeGift;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerData;
import rotp.core.powersystem.PowerType;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * One held type of an entity's {@link PlayerPower}, the root: to the abilities, the data and the hooks of that type it is
 * "the power", with its own type, data and moveset. Everything else is the root's, which alone ticks, syncs and saves.
 * Once the type is taken away the view has no power. Get one with {@link PlayerPower#heldPower}.
 */
final class HeldPlayerPower extends PlayerPower {
	private final PlayerPower root;
	private final PlayerPowerType<?> type;

	HeldPlayerPower(PlayerPower root, PlayerPowerType<?> type) {
		super(root.getUser());
		this.root = root;
		this.type = type;
	}

	// the root is registered; these run inside the super constructor
	@Override public void addTicking(Entity entity) {}
	@Override public void addSynchronization(Entity entity) {}
	@Override public void tick() {}


	// its own type; its moveset and available moves are the inherited ones, on its own fields

	@Override public PlayerPowerType<?> getPowerType() { return root.holds(type) ? type : null; }
	@Override public boolean hasPower() { return root.holds(type); }
	@Override PlayerPower own() { return hasPower() ? this : null; }


	// what all held types share

	@Override public PlayerPower root() { return root; }
	@Override public boolean holds(@Nullable PlayerPowerType<?> type) { return root.holds(type); }
	@Override public List<PlayerPowerType<?>> heldTypes() { return root.heldTypes(); }
	@Override @Nullable public PlayerPower heldPower(@Nullable PlayerPowerType<?> type) { return root.heldPower(type); }
	@Override public PlayerPower ofType(@Nullable ResourceLocation typeId) { return root.ofType(typeId); }
	@Override protected Power<?> asHeld(@Nullable PowerType type) { return root.asHeld(type); }

	@Override public PowerData getPowerTypeData(PowerType powerType) { return root.getPowerTypeData(powerType); }
	@Override public Optional<CompoundTag> peekTypeDataNbt(@Nullable ResourceLocation id) { return root.peekTypeDataNbt(id); }
	@Override public void afterConfigApply() { root.afterConfigApply(); }
	@Override public void refreshMoveset() { root.refreshMoveset(); }
	@Override public int nativeGiftLevel(NativeGift gift) { return root.nativeGiftLevel(gift); }
	@Override public void onNewBody() { root.onNewBody(); }
	@Override public void onBodyPutBack(LivingEntity body) { root.onBodyPutBack(body); }

	@Override public boolean isPausedInStoppedTime() { return root.isPausedInStoppedTime(); }
	@Override public int getCooldownSteps() { return root.getCooldownSteps(); }
	@Override public float getCooldownPartialTick(float partialTick) { return root.getCooldownPartialTick(partialTick); }
	@Override public int getLeapCooldown() { return root.getLeapCooldown(); }
	@Override public void setLeapCooldown(int cooldown) { root.setLeapCooldown(cooldown); }
	@Override public void syncLeapCooldown() { root.syncLeapCooldown(); }


	// giving, taking, choosing

	@Override public void setPowerType(@Nullable PlayerPowerType<?> newType) { root.setPowerType(newType); }
	@Override public boolean trySetPowerType(PlayerPowerType<?> newType) { return root.trySetPowerType(newType); }
	@Override public boolean givePower(PlayerPowerType<?> newType) { return root.givePower(newType); }
	@Override public boolean takePower(PlayerPowerType<?> heldType) { return root.takePower(heldType); }

	@Override
	public boolean replacePower(PlayerPowerType<?> old, PlayerPowerType<?> replacement) {
		return root.replacePower(old, replacement);
	}

	@Override public boolean choosePower(PlayerPowerType<?> heldType) { return root.choosePower(heldType); }
	@Override public void chosenByClient(ResourceLocation before, ResourceLocation chosen) { root.chosenByClient(before, chosen); }
	@Override public void applyTrackedHeld(HeldPowers next) { root.applyTrackedHeld(next); }

	@Override
	public void heldNamedByServer(HeldPowers named, int choicesHeard, boolean barOpen) {
		root.heldNamedByServer(named, choicesHeard, barOpen);
	}

	@Override
	public Optional<SlotSnapshot> exchangeReversibleSlot(@Nullable ResourceLocation expectedCurrent,
			@Nullable PlayerPowerType<?> replacementType, @Nullable CompoundTag archivedData) {
		return root.exchangeReversibleSlot(expectedCurrent, replacementType, archivedData);
	}

	@Override @Nullable public PlayerPowerType<?> getTemporaryType() { return root.getTemporaryType(); }
	@Override @Nullable public PlayerPowerType<?> getRetainedTemporaryType() { return root.getRetainedTemporaryType(); }
	@Override public boolean isDelegating(@Nullable PlayerPowerType<?> retainedType) { return root.isDelegating(retainedType); }

	@Override
	public boolean beginTemporaryTransition(PlayerPowerType<?> temporaryType) {
		return root.beginTemporaryTransition(temporaryType);
	}

	@Override public boolean endTemporaryTransition() { return root.endTemporaryTransition(); }

	@Override
	public boolean restoreTemporaryTypeData(PlayerPowerType<?> restoredType, CompoundTag restoredDataNbt,
			int deathTimeLeapCooldown, PlayerPower temporarySource, @Nullable PlayerPowerType<?> temporaryType) {
		return root.restoreTemporaryTypeData(restoredType, restoredDataNbt, deathTimeLeapCooldown, temporarySource, temporaryType);
	}

	@Override
	public Optional<CompoundTag> serializeRetainedTemporaryData(PlayerPowerType<?> retainedType) {
		return root.serializeRetainedTemporaryData(retainedType);
	}


	// saving and syncing

	@Override public void syncToPlayer(ServerPlayer player) { root.syncToPlayer(player); }
	@Override public void syncToTracking(ServerPlayer player) { root.syncToTracking(player); }
	@Override public void onPlayerClone(Player newPlayer, boolean wasDeath) { root.onPlayerClone(newPlayer, wasDeath); }
	@Override public void onPlayerCloneData(PlayerPower newPower, boolean wasDeath) { root.onPlayerCloneData(newPower, wasDeath); }
	@Override public CompoundTag serializeNBT(HolderLookup.Provider provider) { return root.serializeNBT(provider); }
	@Override public void deserializeNBT(HolderLookup.Provider provider, CompoundTag nbt) { root.deserializeNBT(provider, nbt); }
}
