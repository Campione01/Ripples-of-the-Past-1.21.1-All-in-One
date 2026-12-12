package rotp.addons.maidinheaven.compat.tlm;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.github.tartaricacid.touhoulittlemaid.api.event.MaidTombstoneEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.ops.MihScheduler;

/** Moves the discs out of the maid before TLM saves the film or drops her belongings. */
final class MihDiscTombstone {
    private static final Map<UUID, Stash> STASH = new HashMap<>();

    private record Stash(List<ItemStack> discs, ServerLevel level, Vec3 where) {}

    private MihDiscTombstone() {}

    static void register(IEventBus game) {
        game.addListener(EventPriority.LOWEST, MihDiscTombstone::onDeath);
        game.addListener(EventPriority.LOWEST, true, MihDiscTombstone::onTombstone);
        game.addListener(MihDiscTombstone::onServerStopped);
    }

    private static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof EntityMaid maid) || !(maid.level() instanceof ServerLevel level)) {
            return;
        }
        List<ItemStack> discs = DiscBackpack.takeAll(maid);
        if (discs.isEmpty()) {
            return;
        }
        UUID id = maid.getUUID();
        STASH.put(id, new Stash(discs, level, maid.position()));
        // If no tombstone event comes, the discs fall where she died.
        MihScheduler.later(0, () -> drop(STASH.remove(id)));
    }

    private static void onTombstone(MaidTombstoneEvent event) {
        Stash stash = STASH.remove(event.getMaid().getUUID());
        if (stash == null) {
            return;
        }
        if (event.isCanceled()) {
            drop(stash);
            return;
        }
        var items = event.getTombstone().getItems();
        for (ItemStack disc : stash.discs()) {
            ItemStack remainder = ItemHandlerHelper.insertItemStacked(items, disc, false);
            if (!remainder.isEmpty()) {
                drop(stash, remainder);
            }
        }
    }

    private static void drop(Stash stash) {
        if (stash == null) {
            return;
        }
        for (ItemStack disc : stash.discs()) {
            drop(stash, disc);
        }
    }

    private static void drop(Stash stash, ItemStack disc) {
        ItemEntity item = new ItemEntity(stash.level(), stash.where().x, stash.where().y + 0.5D, stash.where().z, disc);
        item.setDefaultPickUpDelay();
        stash.level().addFreshEntity(item);
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        STASH.clear();
    }
}
