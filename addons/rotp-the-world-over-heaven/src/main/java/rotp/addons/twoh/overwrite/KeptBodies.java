package rotp.addons.twoh.overwrite;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.subsystems.history.copy.EntityCopies;

/**
 * Beings and things that a write has taken out of the world and that its undo brings back. Their record is the data that
 * {@code EntityStateRestore.capture} gave of them. Some of other mods cannot be made again from that alone, so of these the
 * object itself is held as well while the server runs. After a restart only the data is left, and the game itself would not
 * have kept more of them. Server thread.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class KeptBodies {
    /** Beyond that the one that was taken first is let go and comes back from its data. */
    private static final int MAX_HELD = 1_024;
    /** By their UUIDs: the records are read anew from their files now and then. One that is back stays here, unused. */
    private static final LinkedHashMap<UUID, Entity> HELD = new LinkedHashMap<>();

    private KeptBodies() {}

    /** Whether it may be taken out of the world at all. What belongs to whoever made it, as a Stand does, may not. */
    static boolean canHold(Entity being) {
        return !EntityCopies.isMakers(being);
    }

    /**
     * To be told of each one right after it has left the world.
     *
     * @param body its record
     */
    public static void hold(Entity being, CompoundTag body) {
        HELD.remove(being.getUUID());
        if (!EntityCopies.inParts(body) && being.getType().canSerialize()) return;
        HELD.put(being.getUUID(), being);
        if (HELD.size() > MAX_HELD) HELD.pollFirstEntry();
    }

    /**
     * The being or thing of this record, not yet in its level. If it does not get there, {@link #putAway} it.
     *
     * @param body its record, which stays as it is
     * @param over gets what it held and does not take back; the caller lays that down once it is in its level
     * @return null if nothing can be made of the record
     */
    @Nullable
    public static Entity make(ServerLevel level, CompoundTag body, List<ItemStack> over) {
        Entity held = body.hasUUID(Entity.UUID_TAG) ? HELD.get(body.getUUID(Entity.UUID_TAG)) : null;
        if (held != null && !held.isAddedToLevel() && held.level() == level
                && EntityType.getKey(held.getType()).toString().equals(body.getString(Entity.ID_TAG))) {
            if (held.isRemoved()) held.revive();
            over.addAll(EntityCopies.restore(held, body, false).over());
            return held;
        }
        // Loading may change the data.
        var made = EntityCopies.make(body.copy(), level, false);
        if (made != null) {
            over.addAll(made.over());
            return made.being();
        }
        // The core makes none of a kind that the game never saves. With the object gone, what it had written is all there is.
        return EntityCopies.isNeverSaved(body) ? EntityType.loadEntityRecursive(body.copy(), level, being -> being) : null;
    }

    /** One that was made and did not get into its level is gone as before, for whoever has heard of it as well. */
    public static void putAway(Entity being) {
        EntityCopies.dispose(being);
    }

    /** From now on their data is all there is of them, as after a restart. */
    public static void letGo() {
        HELD.clear();
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        letGo();
    }
}
