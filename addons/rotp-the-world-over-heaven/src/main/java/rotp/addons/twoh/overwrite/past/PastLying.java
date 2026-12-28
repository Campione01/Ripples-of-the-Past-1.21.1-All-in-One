package rotp.addons.twoh.overwrite.past;

import java.util.List;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/** Something on the ground: which thing it is, and where it lies, or lay until somebody took it. */
record PastLying(UUID item, PastSpot spot) {
    /** Things of a kind that lie as near as this may have become one. */
    private static final double HEAP_BLOCKS = 4;
    static final Codec<PastLying> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(PastLying::item),
            PastSpot.CODEC.fieldOf("spot").forGetter(PastLying::spot)
    ).apply(instance, PastLying::new));

    static PastLying of(ItemEntity lying) {
        return new PastLying(lying.getUUID(), PastSpot.of(lying));
    }

    /** Before so many are taken from there. Only a whole heap can lie there again as the same thing. */
    static PastLying before(ItemEntity lying, int count) {
        return count < lying.getItem().getCount() ? new PastLying(UUID.randomUUID(), PastSpot.of(lying)) : of(lying);
    }

    /** It, wherever it lies in a loaded world. */
    @Nullable
    ItemEntity find(MinecraftServer server) {
        return PastPockets.lying(server, item);
    }

    /** What lies around that place and is just like this: it may have become one with that. */
    List<ItemEntity> around(MinecraftServer server, ItemStack stack) {
        ServerLevel level = server.getLevel(spot.dimension());
        return level == null ? List.of() : level.getEntitiesOfClass(ItemEntity.class,
                AABB.ofSize(spot.place(), 2 * HEAP_BLOCKS, 2 * HEAP_BLOCKS, 2 * HEAP_BLOCKS),
                heap -> heap.isAlive() && ItemStack.isSameItemSameComponents(heap.getItem(), stack));
    }

    /** Whether it can lie in a place that has to be loaded first. */
    boolean waits(PastScene scene) {
        return find(scene.server()) == null && scene.waitsFor(spot);
    }

    /** Whether {@link #lay} finds a place for something. */
    boolean canHold(MinecraftServer server, @Nullable Entity otherwise) {
        return otherwise != null || spot.level(server) != null;
    }

    /**
     * Lets this lie there again, or at the feet of somebody while the place is not loaded.
     *
     * @param otherwise null when there is nobody
     * @return the heap that it is in now; null when it can lie nowhere, or another mod does not let it
     */
    @Nullable
    ItemEntity lay(MinecraftServer server, ItemStack stack, @Nullable Entity otherwise) {
        ServerLevel level = spot.level(server);
        if (level == null) return otherwise == null ? null : PastPockets.drop(otherwise, stack);
        ItemEntity there = find(server);
        if (there != null && ItemEntity.areMergable(there.getItem(), stack)) {
            there.setItem(stack.copyWithCount(there.getItem().getCount() + stack.getCount()));
            return there;
        }
        var thing = new ItemEntity(level, spot.place().x, spot.place().y, spot.place().z, stack.copy(), 0, 0, 0);
        thing.setDefaultPickUpDelay();
        // Whoever knows of it finds the same thing there once more.
        if (there == null) thing.setUUID(item);
        return PastPockets.lies(thing) ? thing : null;
    }
}
