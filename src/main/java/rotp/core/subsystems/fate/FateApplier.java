package rotp.core.subsystems.fate;

import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.fate.CauseVisual;
import rotp.core.api.fate.FateCause;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.FateNode;
import rotp.core.api.fate.NodeHandler;
import rotp.core.api.fate.SceneHandler;
import rotp.core.mixin.fate.AttachmentHolderFateAccessor;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandAwakening;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.history.apply.AttachmentRestore;

import net.minecraft.core.Holder;
import rotp.core.subsystems.history.image.StandProofHistory;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Brings a node about on its subject. A qualitative node forces its result. A quantitative node moves the amount
 * toward the recorded one in the recorded direction only: an injury never heals, help never hurts, and what was used
 * up is taken only as far as the subject has it, so nothing is created and nothing is owed.
 */
final class FateApplier {
	private static final Logger LOGGER = LogUtils.getLogger();

	private FateApplier() {}

	/**
	 * What came of bringing a node about.
	 *
	 * @param happened whether the node happened: a death an answer avoided, an effect that a rule turned down, a removal
	 *                 that was cancelled and a Stand that somebody else has did not, and nothing of them is shown or recorded
	 * @param outcome  the creature a conversion made, which takes the place of the recorded outcome; null for any other node
	 */
	record Brought(boolean happened, @Nullable Mob outcome) {
		static final Brought HAPPENED = new Brought(true, null);
		static final Brought AVOIDED = new Brought(false, null);
	}

	/**
	 * What came of bringing a hit about: the nodes of it that happened, and the ones that did not.
	 *
	 * @param applied how many of the nodes of the hit happened
	 * @param voided  how many did not
	 */
	record HitBrought(int applied, int voided) {}

	/** A node that happened shows its cause and is recorded again into the open recordings; one that did not is neither. */
	static Brought bringAbout(FateRuntime runtime, LivingEntity subject, FateNode node) {
		Brought brought = bring(runtime, subject, node);
		if (brought.happened()) {
			record(runtime, subject, node, brought);
		}
		return brought;
	}

	/**
	 * A fated death with the rest of its hit ({@link FateKinds#HIT}), its injuries and effects: the nodes of the hit in the order it
	 * was recorded, the death among them. The death comes first, for it is what the subject's answers can avoid; and a death
	 * avoided is a hit that did not land: none of the rest is brought about, shown or recorded. A death that stands brings the rest
	 * about after it, in the order they were recorded (what is left of him has nothing to lower, but they are shown, counted and
	 * recorded, as the hit was), and is recorded where it was. A part that cannot be brought about is void and the others stand, as
	 * one node's failure is no other's.
	 */
	static HitBrought bringAboutHit(FateRuntime runtime, LivingEntity subject, FateNode death, List<FateNode> hit) {
		Brought brought = bring(runtime, subject, death);
		if (!brought.happened()) {
			return new HitBrought(0, hit.size());
		}
		int happened = 0;
		for (FateNode part : hit) {
			if (part == death) {
				record(runtime, subject, death, brought);
				happened++;
			}
			else if (bringPart(runtime, subject, part)) {
				happened++;
			}
		}
		return new HitBrought(happened, hit.size() - happened);
	}

	private static boolean bringPart(FateRuntime runtime, LivingEntity subject, FateNode part) {
		try {
			return bringAbout(runtime, subject, part).happened();
		}
		catch (RuntimeException exception) {
			LOGGER.error("Fate ledger: the node {} of {} could not be brought about", part.kind(), part.subject(), exception);
			return false;
		}
	}

	// brought about and shown, not yet recorded
	private static Brought bring(FateRuntime runtime, LivingEntity subject, FateNode node) {
		ServerPlayer player = subject instanceof ServerPlayer serverPlayer ? serverPlayer : null;
		CompoundTag before = player != null ? runtime.attachmentSnapshot(player) : null;
		boolean outer = FateRuntime.applying;
		FateRuntime.applying = true;
		Brought brought;
		try {
			brought = apply(subject, node);
			if (brought.happened()) {
				FateCause cause = node.cause();
				ResourceLocation key = cause.visualKey();
				CauseVisual visual = key != null ? FateRuntime.VISUALS.get(key) : null;
				if (visual != null) {
					visual.show(subject, node);
				}
			}
		}
		finally {
			FateRuntime.applying = outer;
		}
		// for a death an answer avoided too: what the answer changed in his data meanwhile is no change of his own
		if (player != null) {
			runtime.rebase(player, before);
		}
		return brought;
	}

	// recorded as what happened this time: to this creature, and into the creature the conversion made now
	private static void record(FateRuntime runtime, LivingEntity subject, FateNode node, Brought brought) {
		CompoundTag payload = node.payload();
		Mob outcome = brought.outcome();
		if (outcome != null) {
			payload = payload.copy();
			payload.putUUID("Outcome", outcome.getUUID());
		}
		runtime.reapplied(subject, new FateNode(node.kind(), subject.getUUID(), node.offset(), payload, node.cause(), node.clip()));
	}

	/**
	 * A player's use of a block: brought about at its place, with his side of it.
	 *
	 * @return whether the place took it; one that holds another kind of block now is skipped, and the node is void
	 */
	static boolean bringAboutBlockUse(FateRuntime runtime, ServerPlayer player, FateNode node) {
		CompoundTag before = runtime.attachmentSnapshot(player);
		boolean outer = FateRuntime.applying;
		FateRuntime.applying = true;
		boolean taken;
		try {
			taken = BlockUses.apply(player, node);
		}
		finally {
			FateRuntime.applying = outer;
		}
		runtime.rebase(player, before);
		if (taken) {
			runtime.reapplied(player, new FateNode(node.kind(), player.getUUID(), node.offset(), node.payload(), node.cause(), null));
		}
		return taken;
	}

	/** A node with no subject: the add-on's scene, shown where its payload says. */
	static boolean bringAboutScene(FateRuntime runtime, FateNode node) {
		SceneHandler handler = FateRuntime.SCENES.get(node.kind());
		if (handler == null) {
			LOGGER.warn("Fate ledger: no scene handler is registered for the node kind {}; its node is dropped", node.kind());
			return false;
		}
		boolean outer = FateRuntime.applying;
		FateRuntime.applying = true;
		try {
			handler.apply(runtime.server, node);
		}
		finally {
			FateRuntime.applying = outer;
		}
		runtime.reapplied(null, node);
		return true;
	}

	private static Brought apply(LivingEntity subject, FateNode node) {
		ResourceLocation kind = node.kind();
		CompoundTag payload = node.payload();
		if (kind.equals(FateKinds.DEATH)) {
			return kill(subject, node) ? Brought.HAPPENED : Brought.AVOIDED;
		}
		if (kind.equals(FateKinds.INJURY)) {
			injure(subject, node);
		}
		else if (kind.equals(FateKinds.HELP)) {
			float target = Math.min(subject.getMaxHealth(), scaled(subject, payload));
			if (subject.getHealth() < target) {
				subject.setHealth(target);
			}
		}
		else if (kind.equals(FateKinds.EFFECT_GAINED)) {
			Holder<MobEffect> effect = effect(payload);
			if (effect != null) {
				Entity giver = node.cause().attacker() != null ? find(subject, node.cause()) : null;
				subject.addEffect(new MobEffectInstance(effect, payload.getInt("Duration"), payload.getInt("Amplifier"),
						payload.getBoolean("Ambient"), payload.getBoolean("Visible"), payload.getBoolean("ShowIcon")), giver);
				// the result is what he carries now: a rule of another mod can turn the effect down (no harmful effect attaches
				// while he erases time), and one he carries already at that strength or more needs no putting on
				MobEffectInstance carried = subject.getEffect(effect);
				if (carried == null || carried.getAmplifier() < payload.getInt("Amplifier")) {
					return Brought.AVOIDED;
				}
			}
		}
		else if (kind.equals(FateKinds.EFFECT_LOST)) {
			Holder<MobEffect> effect = effect(payload);
			if (effect != null) {
				subject.removeEffect(effect);
				// a cancelled removal left it on him; one he did not carry has nothing to leave
				if (subject.hasEffect(effect)) {
					return Brought.AVOIDED;
				}
			}
		}
		else if (kind.equals(FateKinds.STAND_CHANGE)) {
			Optional<StandInstance> stand = payload.contains("Stand")
					? StandInstance.CODEC.parse(NbtOps.INSTANCE, payload.get("Stand")).result() : Optional.empty();
			StandPower power = PowerClass.STAND.attachGet(subject);
			power.setStandInstance(stand);
			// a Stand that somebody else has by now stays theirs, and the subject keeps what they had
			if (stand.isPresent() && power.getStandInstance().map(StandInstance::getStandId)
					.filter(stand.get().getStandId()::equals).isEmpty()) {
				return Brought.AVOIDED;
			}
		}
		else if (kind.equals(FateKinds.STAND_AWAKENING)) {
			StandPower power = StandPower.get(subject);
			if (power != null) {
				power.userStandAwakeningState.setStage(subject,
						StandAwakening.AwakeningStage.valueOf(payload.getString("Stage")));
			}
		}
		else if (kind.equals(FateKinds.CONVERSION)) {
			Mob made = convert(subject, payload);
			return made != null ? new Brought(true, made) : Brought.HAPPENED;
		}
		else if (kind.equals(FateKinds.MOD_DATA)) {
			modData(subject, node);
		}
		else if (kind.equals(FateKinds.EQUIPMENT) || kind.equals(FateKinds.ITEMS_USED) || kind.equals(FateKinds.DURABILITY)
				|| kind.equals(FateKinds.EXPERIENCE_SPENT)) {
			if (subject instanceof ServerPlayer player) {
				PlayerNodes.apply(player, kind, payload);
			}
		}
		else if (kind.equals(FateKinds.BLOCK_USE)) {
			if (subject instanceof ServerPlayer player) {
				BlockUses.apply(player, node);
			}
		}
		else {
			NodeHandler handler = FateRuntime.KINDS.get(kind);
			if (handler == null) {
				LOGGER.warn("Fate ledger: no handler is registered for the node kind {}; its node is dropped", kind);
				return Brought.HAPPENED;
			}
			handler.apply(subject, node);
		}
		return Brought.HAPPENED;
	}

	// ---- death and injury

	/**
	 * @return false when an answer avoided the death: nothing was forced on its subject. A creature that lives on after a
	 *         settled one ({@link FateKinds#SETTLED}) has met it all the same
	 */
	private static boolean kill(LivingEntity subject, FateNode node) {
		ServerLevel level = (ServerLevel) subject.level();
		Holder<DamageType> type = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
				.getHolderOrThrow(FateLedger.FATE_DAMAGE);
		FateDamageSource source = new FateDamageSource(type, find(subject, node.cause()), node);
		// a cause that carries the tag itself kills past the same answers without a fate
		if (subject instanceof Mob mob && node.payload().getBoolean(FateKinds.SETTLED)
				&& !pictureSource(level, node.cause()).is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			if (LimitBreakingHits.settledDeath(mob, source, Float.MAX_VALUE)) {
				return true;
			}
		}
		else {
			subject.hurt(source, Float.MAX_VALUE);
		}
		if (source.avoided()) {
			// an answer took him out of reach and cancelled the hit: a death nobody dealt is not forced on him
			return false;
		}
		// not isAlive(): health a listener left as NaN is neither above nothing nor dead, and the fated death stands
		if (!subject.isRemoved() && !subject.isDeadOrDying()) {
			// Player death packets take their cause from the combat tracker even when hurt was rejected.
			if (subject instanceof ServerPlayer) {
				subject.getCombatTracker().recordDamage(source, subject.getHealth());
			}
			subject.setHealth(0.0F);
			subject.die(source);
		}
		return true;
	}

	private static void injure(LivingEntity subject, FateNode node) {
		CompoundTag payload = node.payload();
		float target = Math.max(1.0F, scaled(subject, payload));
		boolean lowered = false;
		if (subject.getHealth() > target) {
			subject.setHealth(target);
			lowered = true;
		}
		if (payload.contains("AbsorptionAfter") && subject.getAbsorptionAmount() > payload.getFloat("AbsorptionAfter")) {
			subject.setAbsorptionAmount(payload.getFloat("AbsorptionAfter"));
			lowered = true;
		}
		// the cause comes again with the result: the hurt of its damage type, and its blame if the attacker is there
		ServerLevel level = (ServerLevel) subject.level();
		Entity attacker = find(subject, node.cause());
		level.broadcastDamageEvent(subject, pictureSource(level, node.cause()));
		if (lowered && attacker instanceof LivingEntity living && living != subject) {
			subject.setLastHurtByMob(living);
		}
	}

	static float scaledHealth(LivingEntity subject, CompoundTag payload) {
		return scaled(subject, payload);
	}

	// the recorded health as a share of his maximum then, on his maximum now
	private static float scaled(LivingEntity subject, CompoundTag payload) {
		float recorded = payload.getFloat("HealthAfter");
		float recordedMax = payload.getFloat("MaxHealth");
		float max = subject.getMaxHealth();
		return recordedMax > 0.0F && Math.abs(recordedMax - max) > 1.0E-4F ? recorded / recordedMax * max : recorded;
	}

	// a source of the recorded damage type that blames nobody: its hurt animation, its sound and its tags
	private static DamageSource pictureSource(ServerLevel level, FateCause cause) {
		if (cause.damageType() != null) {
			Optional<Holder.Reference<DamageType>> type = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
					.getHolder(ResourceKey.create(Registries.DAMAGE_TYPE, cause.damageType()));
			if (type.isPresent()) {
				return new DamageSource(type.get());
			}
		}
		return level.damageSources().generic();
	}

	@Nullable
	private static Entity find(LivingEntity subject, FateCause cause) {
		return cause.attacker() != null ? ((ServerLevel) subject.level()).getEntity(cause.attacker()) : null;
	}

	@Nullable
	private static Holder<MobEffect> effect(CompoundTag payload) {
		ResourceLocation id = ResourceLocation.tryParse(payload.getString("Effect"));
		return id != null ? BuiltInRegistries.MOB_EFFECT.getHolder(id).orElse(null) : null;
	}

	// ---- creatures

	// as the game converts a creature: its place, name, what it wears and holds and its Stand go over, nothing else
	@Nullable
	@SuppressWarnings("unchecked")
	private static Mob convert(LivingEntity subject, CompoundTag payload) {
		ResourceLocation from = ResourceLocation.tryParse(payload.getString("From"));
		ResourceLocation to = ResourceLocation.tryParse(payload.getString("To"));
		if (!(subject instanceof Mob mob) || from == null || to == null
				|| !from.equals(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()))) {
			return null;
		}
		Optional<EntityType<?>> type = BuiltInRegistries.ENTITY_TYPE.getOptional(to);
		return type.isPresent() ? mob.convertTo((EntityType<? extends Mob>) type.get(), true) : null;
	}

	// ---- mod data

	private static void modData(LivingEntity subject, FateNode node) {
		CompoundTag payload = node.payload();
		String id = payload.getString("Attachment");
		ResourceLocation key = ResourceLocation.tryParse(id);
		if (key == null) {
			return;
		}
		NodeHandler handler = FateRuntime.ATTACHMENT_HANDLERS.get(key);
		if (handler != null) {
			handler.apply(subject, node);
			return;
		}
		AttachmentType<?> type = NeoForgeRegistries.ATTACHMENT_TYPES.get(key);
		if (type == null || !FateRuntime.patchesModData(id)) {
			return;
		}
		// only the keys the record changed are set: what the subject did with the rest since is his own
		CompoundTag all = subject.serializeAttachments(subject.registryAccess());
		Tag patched = ModDataDiff.patch(all != null ? all.get(id) : null, payload.getCompound("Set"),
				payload.getList("Removed", Tag.TAG_STRING));
		if (patched == null) {
			subject.removeData(type);
			return;
		}
		CompoundTag one = new CompoundTag();
		one.put(id, patched);
		((AttachmentHolderFateAccessor) subject).jojo_ripples$deserializeAttachments(subject.registryAccess(), one);
		AttachmentRestore.sync(subject, List.of(id));
	}

	/** What a player's own nodes do to his items, his equipment and his experience. */
	static final class PlayerNodes {
		private PlayerNodes() {}

		static void apply(ServerPlayer player, ResourceLocation kind, CompoundTag payload) {
			if (kind.equals(FateKinds.EXPERIENCE_SPENT)) {
				int levels = Math.min(payload.getInt("Levels"), player.experienceLevel);
				if (levels > 0) {
					player.giveExperienceLevels(-levels);
				}
			}
			else if (kind.equals(FateKinds.DURABILITY)) {
				wear(player, payload);
			}
			else if (kind.equals(FateKinds.ITEMS_USED)) {
				useUp(player, payload);
			}
			else {
				equip(player, payload);
			}
		}

		// the damage is put on the item he has in that place now, if it is of the same kind; a break is a node of its own
		private static void wear(ServerPlayer player, CompoundTag payload) {
			EquipmentSlot slot = slot(payload.getString("Role"));
			ItemStack stack = slot != null ? player.getItemBySlot(slot) : ItemStack.EMPTY;
			if (!stack.isEmpty() && !StandProofHistory.keepsStack(stack) && stack.isDamageableItem()
					&& BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(payload.getString("Item"))) {
				stack.setDamageValue(Math.min(stack.getMaxDamage() - 1, stack.getDamageValue() + payload.getInt("Damage")));
			}
		}

		private static void useUp(ServerPlayer player, CompoundTag payload) {
			ItemStack recorded = ItemStack.parseOptional(player.registryAccess(), payload.getCompound("Item"));
			int left = payload.getInt("Count");
			if (recorded.isEmpty() || StandProofHistory.keepsStack(recorded) || left <= 0) {
				return;
			}
			boolean dropped = "dropped".equals(payload.getString("How"));
			Inventory inventory = player.getInventory();
			int taken = 0;
			// the same item with the same data first, then any of its kind
			for (int pass = 0; pass < 2 && left > 0; pass++) {
				for (int index = 0; index < inventory.getContainerSize() && left > 0; index++) {
					ItemStack stack = inventory.getItem(index);
					boolean matches = pass == 0 ? PlayerLook.sameIgnoringWear(stack, recorded) : stack.is(recorded.getItem());
					if (stack.isEmpty() || StandProofHistory.keepsStack(stack) || !matches) {
						continue;
					}
					int take = Math.min(left, stack.getCount());
					ItemStack part = stack.split(take);
					left -= take;
					taken += take;
					if (dropped) {
						player.drop(part, false, false);
					}
				}
			}
			if ("consumed".equals(payload.getString("How")) && taken > 0) {
				FoodProperties food = recorded.getFoodProperties(player);
				if (food != null) {
					for (int eaten = 0; eaten < taken; eaten++) {
						player.getFoodData().eat(food);
					}
				}
			}
			inventory.setChanged();
		}

		// nothing is created: an item is put on only out of his own inventory, and one taken off goes back into it
		private static void equip(ServerPlayer player, CompoundTag payload) {
			EquipmentSlot slot = slot(payload.getString("Slot"));
			ItemStack recorded = ItemStack.parseOptional(player.registryAccess(), payload.getCompound("Item"));
			if (slot == null || recorded.isEmpty() || StandProofHistory.keepsStack(recorded)) {
				return;
			}
			ItemStack worn = player.getItemBySlot(slot);
			if (StandProofHistory.keepsStack(worn)) {
				return;
			}
			switch (payload.getString("Change")) {
				case "taken_off" -> {
					if (worn.is(recorded.getItem())) {
						player.setItemSlot(slot, ItemStack.EMPTY);
						player.getInventory().placeItemBackInInventory(worn);
					}
				}
				case "broken" -> {
					if (worn.is(recorded.getItem())) {
						worn.shrink(1);
						player.onEquippedItemBroken(recorded.getItem(), slot);
					}
				}
				default -> {
					if (worn.is(recorded.getItem())) {
						return;
					}
					Inventory inventory = player.getInventory();
					for (int pass = 0; pass < 2; pass++) {
						for (int index = 0; index < inventory.items.size(); index++) {
							ItemStack stack = inventory.items.get(index);
							boolean matches = pass == 0 ? PlayerLook.sameIgnoringWear(stack, recorded)
									: stack.is(recorded.getItem());
							if (stack.isEmpty() || StandProofHistory.keepsStack(stack) || !matches) {
								continue;
							}
							inventory.items.set(index, ItemStack.EMPTY);
							player.setItemSlot(slot, stack);
							if (!worn.isEmpty()) {
								inventory.placeItemBackInInventory(worn);
							}
							return;
						}
					}
				}
			}
		}

		@Nullable
		private static EquipmentSlot slot(String name) {
			for (EquipmentSlot slot : EquipmentSlot.values()) {
				if (slot.getName().equals(name)) {
					return slot;
				}
			}
			return null;
		}
	}
}
