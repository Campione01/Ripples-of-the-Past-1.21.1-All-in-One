package rotp.core.api.entity;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import com.mojang.datafixers.util.Pair;

import rotp.core.api.history.EntityCopy;
import rotp.core.api.history.HistoryPreservation;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.StandHands;
import rotp.core.subsystems.history.apply.AttachmentRestore;
import rotp.core.subsystems.history.apply.CopiedBeings;
import rotp.core.subsystems.history.apply.StandLinks;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.uniqueness.CreatureStands;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A live entity's state taken and put back on the same live entity, with what the core keeps besides its saved data or
 * would lose in a plain load: for a rewind or a pull-back (Gold Experience Requiem's Return to Zero, King Crimson's
 * Epitaph). The entity stays in its level with its UUID. What the entity's saved data does not hold (a player's carried
 * stack, crafting grid, item cooldowns, an open menu, its vehicle, what its Stand holds: {@link StandHands}) is the
 * caller's. Server side.
 */
public final class EntityStateRestore {

	/**
	 * @param tag the entity's saved data with its type id and without its passengers; for a type that does not come back
	 *            whole from that, also what can be seen from outside ({@code WorldCopies})
	 * @param frozen whether stopped time held it (its saved AI off may be the freeze's; {@link #restore} knows that)
	 * @param noPhysics the entity's noPhysics, which its saved data does not hold
	 */
	public record Snapshot(CompoundTag tag, boolean frozen, boolean noPhysics) {
		public Snapshot {
			tag = tag.copy();
		}
	}

	private EntityStateRestore() {}

	/**
	 * The entity as it is now. One that fails as it saves itself is taken as far as it goes, which is enough to restore it as
	 * long as it lives. Whoever lets go of the entity and keeps the tag asks first whether one can be made of that alone:
	 * {@link rotp.core.api.history.WorldCopies#canMake} with {@code EntityCopy.of(tag, null)}, and whether that is all
	 * of it: {@code EntityCopy.of(tag, entity).way()} is not {@link rotp.core.api.history.CopyWay#OBJECT}.
	 */
	public static Snapshot capture(Entity entity) {
		CompoundTag tag = entity instanceof Player ? null : EntityCopies.take(entity);
		if (tag == null) {
			tag = entity.saveWithoutId(new CompoundTag());
			ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
			tag.putString("id", type.toString());
			tag.remove("Passengers");
		}
		return new Snapshot(tag, TimeStopState.shouldFreezeOnServer(entity), entity.noPhysics);
	}

	/**
	 * Gives the live entity the snapshot's state. What it gained since goes, effects first of all (a load only adds them);
	 * an entity that is no player gives up its attachments of since too, and a player keeps them. Its summoned Stand stays
	 * its user's (a load puts a new Stand power that would not know it; a Stand of another type is unsummoned), and a mob
	 * that stopped time holds now stays held, where it now stands (TimeStopState#repinOrRelease). Then its trackers, and a
	 * player himself, are sent its place, its effects (the removed ones too) and its equipment, and a player his inventory
	 * and selected slot. Items of the snapshot that no longer fit into the entity are laid at its place.
	 */
	public static void restore(Entity entity, Snapshot snapshot) {
		ServerLevel level = levelOf(entity);
		Set<Holder<MobEffect>> oldEffects = effectsOf(entity);
		List<ItemStack> over = List.of();
		if (entity instanceof Player player) {
			load(player, dataOf(snapshot), oldEffects, null);
		}
		else {
			over = EntityCopies.restore(entity, dataOf(snapshot), false).over();
		}
		finish(level, entity, snapshot, oldEffects);
		Leftovers.lay(level, entity.position(), over);
	}

	/**
	 * As {@link #restore(Entity, Snapshot)}, for an ability that undoes all that somebody did and may have to take that back:
	 * a player, too, gives up the attachments of since, and nothing is laid down yet.
	 *
	 * @param proofItems with {@link ProofItems#STAY} the things proof against Stands stay with whoever has them now, and so
	 *                   do the attachments that no rewind touches ({@link HistoryPreservation}). To take a step back, give
	 *                   the snapshot of right before it with {@link ProofItems#GO_BACK}
	 * @return the items of the snapshot that have no place in the entity any more; the caller gives them to the player or
	 *         lays them down once nothing takes the step back
	 */
	public static List<ItemStack> restore(Entity entity, Snapshot snapshot, ProofItems proofItems) {
		ServerLevel level = levelOf(entity);
		Set<Holder<MobEffect>> oldEffects = effectsOf(entity);
		CompoundTag tag = dataOf(snapshot);
		boolean proofItemsStay = proofItems == ProofItems.STAY;
		List<ItemStack> over = new ArrayList<>();
		if (entity instanceof Player player) {
			CompoundTag now = player.saveWithoutId(new CompoundTag());
			if (proofItemsStay) {
				StandProofHistory.turnBack(tag, now, player.registryAccess(), over);
				AttachmentHistory.keepPlayerData(tag, now);
			}
			load(player, tag, oldEffects, now.getCompound(Entity.ATTACHMENTS_NBT_KEY));
		}
		else {
			over.addAll(CopiedBeings.load(entity, EntityCopy.of(tag, null), proofItemsStay));
		}
		finish(level, entity, snapshot, oldEffects);
		return over;
	}

	/**
	 * Makes the bases and the saved modifiers of a live entity's attributes those of its saved data, for whoever loads that
	 * data onto it by themselves: a load alone only adds modifiers, so what a form has added since would stay for good. To be
	 * called right before the load, which reads the health by the maximum it finds. Modifiers that are not saved stay (worn
	 * armor, native gifts), and so do those of an effect the entity still has. Server side.
	 *
	 * @param saved as {@link Entity#saveWithoutId} writes it; without attributes in it nothing changes
	 */
	public static void restoreAttributes(LivingEntity entity, CompoundTag saved) {
		EntityCopies.makeAttributes(entity, saved);
	}

	private static ServerLevel levelOf(Entity entity) {
		if (!(entity.level() instanceof ServerLevel level)) {
			throw new IllegalStateException("An entity state may only be restored on the server");
		}
		return level;
	}

	private static Set<Holder<MobEffect>> effectsOf(Entity entity) {
		return entity instanceof LivingEntity living ? Set.copyOf(living.getActiveEffectsMap().keySet()) : Set.of();
	}

	private static CompoundTag dataOf(Snapshot snapshot) {
		CompoundTag tag = snapshot.tag().copy();
		tag.remove("Passengers");
		return tag;
	}

	private static void finish(ServerLevel level, Entity entity, Snapshot snapshot, Set<Holder<MobEffect>> oldEffects) {
		entity.noPhysics = snapshot.noPhysics();
		TimeStopState.repinOrReleaseOnServer(entity);
		sync(level, entity, oldEffects);
	}

	/** @param attachments those the player has now, to give up what the tag does not name; null if they keep them */
	private static void load(Player player, CompoundTag tag, Set<Holder<MobEffect>> oldEffects,
			@Nullable CompoundTag attachments) {
		CreatureStands.comesBack(player);
		oldEffects.forEach(player::removeEffect);
		tag.putUUID(Entity.UUID_TAG, player.getUUID());
		tag.remove("id");
		restoreAttributes(player, tag);
		// before the load, which reads the health by the maximum it finds: an attachment of since may have lowered that
		AttachmentRestore.removeAbsent(player, attachments, tag.getCompound(Entity.ATTACHMENTS_NBT_KEY));
		StandLinks.keepingOut(player, () -> {
			player.load(tag);
			return player;
		});
		EntityCopies.dropUnnamed(player, tag);
		AttachmentRestore.sync(player, tag.getCompound(Entity.ATTACHMENTS_NBT_KEY).getAllKeys());
	}

	private static void sync(ServerLevel level, Entity entity, Set<Holder<MobEffect>> oldEffects) {
		for (Holder<MobEffect> effect : oldEffects) {
			level.getChunkSource().broadcastAndSend(entity, new ClientboundRemoveMobEffectPacket(entity.getId(), effect));
		}
		if (!(entity instanceof BlockAttachedEntity)) {
			// what hangs on a block has not moved, and a client would take the place in this packet for that of its block
			level.getChunkSource().broadcastAndSend(entity, new ClientboundTeleportEntityPacket(entity));
		}
		if (entity instanceof LivingEntity living) {
			for (var effect : living.getActiveEffectsMap().values()) {
				level.getChunkSource().broadcastAndSend(entity, new ClientboundUpdateMobEffectPacket(entity.getId(), effect, true));
			}
			List<Pair<EquipmentSlot, ItemStack>> equipment = new ArrayList<>();
			for (EquipmentSlot slot : EnumSet.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.FEET,
					EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD)) {
				equipment.add(Pair.of(slot, living.getItemBySlot(slot).copy()));
			}
			level.getChunkSource().broadcastAndSend(entity, new ClientboundSetEquipmentPacket(entity.getId(), equipment));
		}
		if (entity instanceof ServerPlayer player) {
			player.connection.teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
			player.inventoryMenu.broadcastFullState();
			player.containerMenu.broadcastFullState();
			player.connection.send(new ClientboundSetCarriedItemPacket(player.getInventory().selected));
			player.resetSentInfo();
		}
	}
}
