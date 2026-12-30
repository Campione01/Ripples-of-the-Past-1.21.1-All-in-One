package rotp.core.impl.stands.goldexperience;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import rotp.core.api.creature.LifeformCopies;
import rotp.core.core.JojoMod;
import rotp.core.mrpresident.MrPresidentRoomStateOwner;
import rotp.core.subsystems.history.items.ItemWatcher;

/** A copy can expire while its chunk is unloaded. Its source is returned when the entity next loads. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class LifeformCopyReturns extends SavedData {
	private static final String FILE = "jojo_ripples_gene_returns";
	private static final Factory<LifeformCopyReturns> FACTORY = new Factory<>(LifeformCopyReturns::new, LifeformCopyReturns::load);
	private final Map<UUID, ItemStack> pending = new HashMap<>();

	private static LifeformCopyReturns get(ServerLevel level) {
		return level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, FILE);
	}

	static void restore(ServerLevel level, UUID id, @Nullable Entity target, ItemStack source, Entity maker) {
		if (source.isEmpty()) return;
		if (target != null && release(target, source, maker)) return;
		LifeformCopyReturns data = get(level);
		if (data.pending.putIfAbsent(id, source.copy()) == null) {
			ItemWatcher.awaitingReturn(maker, id, source);
			data.setDirty();
		}
		if (target instanceof Mob mob) mob.setNoAi(true);
	}

	private static boolean release(Entity target, ItemStack source, Entity from) {
		if (!(target.level() instanceof ServerLevel level)) return false;
		ItemEntity item = new ItemEntity(level, target.getX(), target.getY(), target.getZ(), source.copy());
		item.setDefaultPickUpDelay();
		if (!level.addFreshEntity(item)) return false;
		ItemWatcher.returned(item, from);
		Entity body = target instanceof GETransformationEntity transformation ? transformation.getTransformationTarget() : target;
		if (body instanceof Mob mob) {
			MrPresidentRoomStateOwner.get(level.getServer()).retireLifeformCopyRoom(level.getServer(), mob.getUUID());
			LifeformCopies.clearStand(mob);
		}
		if (body != null && body != target) body.discard();
		target.discard();
		return true;
	}

	private boolean releasePending(Entity entity) {
		ItemStack item = pending.get(entity.getUUID());
		if (item == null || !release(entity, item, entity)) return false;
		pending.remove(entity.getUUID());
		setDirty();
		return true;
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onArrival(EntityJoinLevelEvent event) {
		if (event.getLevel() instanceof ServerLevel level && LifeformCopies.isCopy(event.getEntity())
				&& get(level).releasePending(event.getEntity())) event.setCanceled(true);
	}

	@SubscribeEvent
	public static void onDrops(LivingDropsEvent event) {
		if (LifeformCopies.isCopy(event.getEntity())) event.setCanceled(true);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onGrief(EntityMobGriefingEvent event) {
		if (LifeformCopies.isBossCopy(event.getEntity())) event.setCanGrief(false);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onExplosion(ExplosionEvent.Detonate event) {
		if (LifeformCopies.isBossCopy(event.getExplosion().getIndirectSourceEntity())
				|| LifeformCopies.isBossCopy(event.getExplosion().getDirectSourceEntity())) event.getAffectedBlocks().clear();
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onInteract(PlayerInteractEvent.EntityInteract event) {
		if (LifeformCopies.isCopy(event.getTarget())) {
			event.setCanceled(true);
			event.setCancellationResult(InteractionResult.FAIL);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
		if (LifeformCopies.isCopy(event.getTarget())) {
			event.setCanceled(true);
			event.setCancellationResult(InteractionResult.FAIL);
		}
	}

	private static LifeformCopyReturns load(CompoundTag tag, HolderLookup.Provider registries) {
		LifeformCopyReturns data = new LifeformCopyReturns();
		ListTag items = tag.getList("Returns", Tag.TAG_COMPOUND);
		for (int i = 0; i < items.size(); i++) {
			CompoundTag entry = items.getCompound(i);
			if (!entry.hasUUID("Id")) continue;
			ItemStack stack = ItemStack.parseOptional(registries, entry.getCompound("Item"));
			if (!stack.isEmpty()) data.pending.putIfAbsent(entry.getUUID("Id"), stack);
		}
		return data;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		ListTag items = new ListTag();
		pending.forEach((id, item) -> {
			CompoundTag entry = new CompoundTag();
			entry.putUUID("Id", id);
			entry.put("Item", item.save(registries));
			items.add(entry);
		});
		tag.put("Returns", items);
		return tag;
	}
}
