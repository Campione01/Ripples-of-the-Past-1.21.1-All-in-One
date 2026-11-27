package rotp.core.subsystems.fate;

import java.util.Optional;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.api.fate.FateCause;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.FateNode;
import rotp.core.powersystem.standpower.StandAwakening;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandInstance;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.StatAwardEvent;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.player.AnvilRepairEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEnchantItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Turns what the game says befell a creature or a player into nodes. Results are recorded, with their causes: what a
 * subject's own state does to him (hunger, air, an effect's own damage) is his own process and no node, and neither
 * is anything a node does when it comes due.
 */
public final class FateRecorder {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** Damage that is the subject's own state at work, when nobody dealt it. */
	private static final TagKey<DamageType> OWN_STATE =
			TagKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "fate_own_state"));
	/** Health given at once in more than this is help from outside; regeneration comes in smaller steps. */
	private static final float HELP_STEP = 1.0F;

	private FateRecorder() {}

	@Nullable
	private static FateRuntime recording(Entity entity) {
		if (!FateRuntime.recording || FateRuntime.applying || entity.level().isClientSide()
				|| (!(entity instanceof Mob) && !FateRuntime.isRealPlayer(entity))) {
			return null;
		}
		return FateRuntime.current();
	}

	@Nullable
	private static ResourceLocation standOf(DamageSource source) {
		StandDamageContext.Owner owner = StandDamageContext.attackerOf(source);
		return owner != null && owner.type() != null ? owner.type().getId() : null;
	}

	private static FateNode node(ResourceLocation kind, Entity subject, CompoundTag payload, FateCause cause) {
		return new FateNode(kind, subject.getUUID(), 0, payload, cause, null);
	}

	// ---- injury, death, help

	static void damaged(LivingDamageEvent.Post event) {
		LivingEntity entity = event.getEntity();
		FateRuntime runtime = recording(entity);
		DamageSource source = event.getSource();
		if (runtime == null || event.getNewDamage() <= 0.0F || entity.isDeadOrDying() || FateLedger.isFate(source)
				|| (source.getEntity() == null && source.is(OWN_STATE))) {
			return;
		}
		CompoundTag payload = new CompoundTag();
		payload.putFloat("HealthAfter", entity.getHealth());
		payload.putFloat("MaxHealth", entity.getMaxHealth());
		payload.putFloat("AbsorptionAfter", entity.getAbsorptionAmount());
		payload.putFloat("Lost", event.getNewDamage());
		runtime.record(entity, node(FateKinds.INJURY, entity, payload, FateCause.of(source, standOf(source))), true);
	}

	static void died(LivingDeathEvent event) {
		LivingEntity entity = event.getEntity();
		if (FateRuntime.applying || entity.level().isClientSide()) {
			return;
		}
		FateRuntime runtime = FateRuntime.current();
		if (runtime == null) {
			return;
		}
		if (FateRuntime.running) {
			runtime.diedForReal(entity);
		}
		if (recording(entity) != null) {
			DamageSource source = event.getSource();
			runtime.record(entity, node(FateKinds.DEATH, entity, new CompoundTag(), FateCause.of(source, standOf(source))), true);
		}
	}

	/**
	 * A creature's drops belong to its death's node: the rewind takes the first ones away, and the fated death drops
	 * the recorded stacks in place of a fresh roll.
	 */
	static void dropped(LivingDropsEvent event) {
		LivingEntity entity = event.getEntity();
		if (entity instanceof Player || entity.level().isClientSide()) {
			return;
		}
		if (event.getSource() instanceof FateDamageSource fate) {
			for (EquipmentSlot slot : EquipmentSlot.values()) {
				ItemStack equipped = entity.getItemBySlot(slot);
				if (StandProofHistory.keepsStack(equipped)) {
					addDrop(event, entity, equipped);
					entity.setItemSlot(slot, ItemStack.EMPTY);
				}
			}
			if (fate.node().payload().contains("Drops", Tag.TAG_LIST)) {
				event.getDrops().removeIf(drop -> !StandProofHistory.keepsStack(drop.getItem()));
				ListTag recorded = fate.node().payload().getList("Drops", Tag.TAG_COMPOUND);
				for (int index = 0; index < recorded.size(); index++) {
					ItemStack stack = ItemStack.parseOptional(entity.registryAccess(), recorded.getCompound(index));
					if (!stack.isEmpty() && !StandProofHistory.keepsStack(stack)) {
						addDrop(event, entity, stack);
					}
				}
			}
			return;
		}
		FateRuntime runtime = recording(entity);
		if (runtime == null) {
			return;
		}
		ListTag drops = new ListTag();
		for (ItemEntity drop : event.getDrops()) {
			if (!drop.getItem().isEmpty() && !StandProofHistory.keepsStack(drop.getItem())) {
				drops.add(drop.getItem().save(entity.registryAccess()));
			}
		}
		for (LedgerRecordingImpl open : runtime.recordings) {
			FateNode death = open.takes() ? open.lastOf(entity.getUUID(), FateKinds.DEATH) : null;
			if (death != null) {
				death.payload().put("Drops", drops.copy());
			}
		}
	}

	static void healed(LivingHealEvent event) {
		LivingEntity entity = event.getEntity();
		FateRuntime runtime = recording(entity);
		if (runtime == null || event.getAmount() <= HELP_STEP || entity.isDeadOrDying()) {
			return;
		}
		CompoundTag payload = new CompoundTag();
		payload.putFloat("HealthAfter", Math.min(entity.getMaxHealth(), entity.getHealth() + event.getAmount()));
		payload.putFloat("MaxHealth", entity.getMaxHealth());
		runtime.record(entity, node(FateKinds.HELP, entity, payload, running()), false);
	}

	// the Stand whose code runs right now, if any: what an ability gives or does has no damage source to name it
	private static FateCause running() {
		StandDamageContext.Owner owner = StandDamageContext.running();
		return owner != null && owner.type() != null ? FateCause.ofAbility(owner.type().getId()) : FateCause.NONE;
	}

	// ---- effects

	static void effectAdded(MobEffectEvent.Added event) {
		LivingEntity entity = event.getEntity();
		FateRuntime runtime = recording(entity);
		MobEffectInstance added = event.getEffectInstance();
		MobEffectInstance old = event.getOldEffectInstance();
		// an effect he has already, put on again at the same strength, is not gained
		if (runtime == null || added == null || (old != null && added.getAmplifier() <= old.getAmplifier())) {
			return;
		}
		Optional<ResourceLocation> id = added.getEffect().unwrapKey().map(key -> key.location());
		if (id.isEmpty()) {
			return;
		}
		CompoundTag payload = new CompoundTag();
		payload.putString("Effect", id.get().toString());
		payload.putInt("Amplifier", added.getAmplifier());
		payload.putInt("Duration", added.getDuration());
		payload.putBoolean("Ambient", added.isAmbient());
		payload.putBoolean("Visible", added.isVisible());
		payload.putBoolean("ShowIcon", added.showIcon());
		FateCause cause = running();
		Entity giver = event.getEffectSource();
		if (giver != null && giver != entity) {
			cause = cause.withAttacker(giver);
		}
		runtime.record(entity, node(FateKinds.EFFECT_GAINED, entity, payload, cause), false);
	}

	static void effectRemoved(MobEffectEvent.Remove event) {
		LivingEntity entity = event.getEntity();
		FateRuntime runtime = recording(entity);
		if (runtime == null || event.getEffect() == null || !entity.hasEffect(event.getEffect())) {
			return;
		}
		Optional<ResourceLocation> id = event.getEffect().unwrapKey().map(key -> key.location());
		if (id.isPresent()) {
			CompoundTag payload = new CompoundTag();
			payload.putString("Effect", id.get().toString());
			runtime.record(entity, node(FateKinds.EFFECT_LOST, entity, payload, running()), false);
		}
	}

	// ---- creatures

	static void converted(LivingConversionEvent.Post event) {
		LivingEntity entity = event.getEntity();
		FateRuntime runtime = recording(entity);
		if (runtime == null) {
			return;
		}
		CompoundTag payload = new CompoundTag();
		payload.putString("From", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
		payload.putString("To", BuiltInRegistries.ENTITY_TYPE.getKey(event.getOutcome().getType()).toString());
		payload.putUUID("Outcome", event.getOutcome().getUUID());
		runtime.record(entity, node(FateKinds.CONVERSION, entity, payload, FateCause.NONE), false);
	}

	private static void addDrop(LivingDropsEvent event, LivingEntity entity, ItemStack stack) {
		ItemEntity drop = new ItemEntity(entity.level(), entity.getX(), entity.getY(), entity.getZ(), stack);
		drop.setDefaultPickUpDelay();
		event.getDrops().add(drop);
	}

	// ---- players' equipment and items

	static void equipmentChanged(LivingEquipmentChangeEvent event) {
		LivingEntity entity = event.getEntity();
		EquipmentSlot slot = event.getSlot();
		// a new player object finds all it wears "changed" in its first ticks: the rewind made it, nothing befell him
		if (!(entity instanceof ServerPlayer player) || player.isCreative() || entity.tickCount <= 2
				|| (!slot.isArmor() && slot != EquipmentSlot.OFFHAND)) {
			return;
		}
		FateRuntime runtime = recording(entity);
		ItemStack from = event.getFrom();
		ItemStack to = event.getTo();
		if (runtime == null || ItemStack.isSameItem(from, to)) {
			return;
		}
		PlayerLook look = runtime.looks.get(player.getUUID());
		if (to.isEmpty() && look != null && look.broke.containsKey(slot)) {
			return;
		}
		CompoundTag payload = new CompoundTag();
		payload.putString("Slot", slot.getName());
		payload.put("Item", (to.isEmpty() ? from : to).copyWithCount(1).save(entity.registryAccess()));
		payload.putString("Change", to.isEmpty() ? "taken_off" : "put_on");
		runtime.record(entity, node(FateKinds.EQUIPMENT, entity, payload, FateCause.NONE), false);
	}

	/** From the game's own break of a worn or held item. */
	public static void itemBroke(LivingEntity entity, Item item, EquipmentSlot slot) {
		if (!(entity instanceof ServerPlayer player) || player.isCreative()) {
			return;
		}
		FateRuntime runtime = recording(entity);
		if (runtime == null) {
			return;
		}
		runtime.looks.computeIfAbsent(player.getUUID(), uuid -> new PlayerLook()).broke.put(slot, runtime.ticks() + 2);
		CompoundTag payload = new CompoundTag();
		payload.putString("Slot", slot.getName());
		payload.put("Item", new ItemStack(item).save(entity.registryAccess()));
		payload.putString("Change", "broken");
		runtime.record(entity, node(FateKinds.EQUIPMENT, entity, payload, FateCause.NONE), false);
	}

	static void finishedUsing(LivingEntityUseItemEvent.Finish event) {
		FateRuntime runtime = recording(event.getEntity());
		if (runtime != null && event.getEntity() instanceof ServerPlayer player && !event.getItem().isEmpty()) {
			runtime.looks.computeIfAbsent(player.getUUID(), uuid -> new PlayerLook()).usedUp = event.getItem().getItem();
		}
	}

	static void tossed(ItemTossEvent event) {
		FateRuntime runtime = recording(event.getPlayer());
		if (runtime != null && event.getPlayer() instanceof ServerPlayer player) {
			runtime.looks.computeIfAbsent(player.getUUID(), uuid -> new PlayerLook()).tossed.add(event.getEntity().getItem().getItem());
		}
	}

	// ---- blocks players use

	/** Before a player's use of a block: the place, as it stands now, is looked at again at the tick's end. */
	static void usedBlock(PlayerInteractEvent.RightClickBlock event) {
		if (!(event.getEntity() instanceof ServerPlayer player) || player.isCreative() || player.isSpectator()
				|| !(event.getLevel() instanceof ServerLevel level)) {
			return;
		}
		FateRuntime runtime = recording(player);
		BlockPos pos = event.getPos();
		if (runtime == null || !level.isLoaded(pos) || !BlockUses.watched(level, pos, level.getBlockState(pos))) {
			return;
		}
		BlockUses.Place place = BlockUses.Place.of(level, pos);
		if (level.getBlockState(pos).is(Blocks.JUKEBOX) && event.getHand() == InteractionHand.MAIN_HAND) {
			boolean secondaryUse = player.isSecondaryUseActive()
					&& (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty())
					&& !(player.getMainHandItem().doesSneakBypassUse(level, pos, player)
						&& player.getOffhandItem().doesSneakBypassUse(level, pos, player));
			place.jukeboxEjection = event.getUseBlock().isTrue() || (event.getUseBlock().isDefault() && !secondaryUse);
		}
		runtime.looks.computeIfAbsent(player.getUUID(), uuid -> new PlayerLook()).touch(place, event.getItemStack());
	}

	static void blockGameEvent(VanillaGameEvent event) {
		if (!(event.getCause() instanceof ServerPlayer player) || !(event.getLevel() instanceof ServerLevel level)) {
			return;
		}
		PlayerLook look = lookOf(player);
		if (look != null) {
			look.blockGameEvent(level, BlockPos.containing(event.getEventPosition()),
					event.getVanillaEvent().equals(GameEvent.EAT));
		}
	}

	@Nullable
	public static Runnable beforeContainerClick(AbstractContainerMenu menu, ServerPlayer player) {
		if (!FateRuntime.recording || player.containerMenu != menu) {
			return null;
		}
		try {
			if (player.isCreative() || player.isSpectator()) {
				return null;
			}
			FateRuntime runtime = recording(player);
			PlayerLook look = runtime != null ? runtime.looks.get(player.getUUID()) : null;
			Runnable record = look != null ? look.beforeContainerClick(runtime, player, menu) : null;
			if (record == null) {
				return null;
			}
			return () -> {
				try {
					record.run();
				}
				catch (RuntimeException exception) {
					LOGGER.error("Fate ledger: could not record a container click for {}", player.getGameProfile().getName(), exception);
				}
			};
		}
		catch (RuntimeException exception) {
			LOGGER.error("Fate ledger: could not observe a container click for {}", player.getGameProfile().getName(), exception);
			return null;
		}
	}

	// ---- stations: what an anvil or an enchanting table made of his item (G10)

	@Nullable
	private static PlayerLook lookOf(Player entity) {
		if (!(entity instanceof ServerPlayer player) || player.isCreative() || player.isSpectator()) {
			return null;
		}
		FateRuntime runtime = recording(player);
		return runtime != null ? runtime.looks.get(player.getUUID()) : null;
	}

	static void menuOpened(PlayerContainerEvent.Open event) {
		PlayerLook look = lookOf(event.getEntity());
		if (look != null) {
			look.menuOpened(event.getContainer());
		}
	}

	static void anvilTaken(AnvilRepairEvent event) {
		PlayerLook look = lookOf(event.getEntity());
		if (look != null) {
			look.anvilTaken((ServerPlayer) event.getEntity(), event.getOutput(), event.getLeft(), event.getRight());
		}
	}

	static void enchanted(PlayerEnchantItemEvent event) {
		PlayerLook look = lookOf(event.getEntity());
		if (look != null) {
			look.enchanted((ServerPlayer) event.getEntity(), event.getEnchantedItem());
		}
	}

	static void statAwarded(StatAwardEvent event) {
		if (event.getStat().getType() != Stats.CUSTOM || !Stats.ENCHANT_ITEM.equals(event.getStat().getValue())) {
			return;
		}
		PlayerLook look = lookOf(event.getEntity());
		if (look != null) {
			look.enchantCounted((ServerPlayer) event.getEntity());
		}
	}

	// ---- the core's own typed nodes

	/** A Stand gained, lost or changed for another. */
	public static void standChanged(LivingEntity user, Optional<StandInstance> now) {
		FateRuntime runtime = recording(user);
		if (runtime == null) {
			return;
		}
		CompoundTag payload = new CompoundTag();
		now.flatMap(stand -> StandInstance.CODEC.encodeStart(NbtOps.INSTANCE, stand).result())
				.ifPresent(saved -> payload.put("Stand", saved));
		runtime.record(user, node(FateKinds.STAND_CHANGE, user, payload, FateCause.NONE), false);
	}

	public static void awakeningChanged(LivingEntity user, StandAwakening.AwakeningStage stage) {
		FateRuntime runtime = recording(user);
		if (runtime == null) {
			return;
		}
		CompoundTag payload = new CompoundTag();
		payload.putString("Stage", stage.name());
		runtime.record(user, node(FateKinds.STAND_AWAKENING, user, payload, FateCause.NONE), false);
	}
}
