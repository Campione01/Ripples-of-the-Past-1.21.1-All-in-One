package rotp.addons.twoh.overwrite.conversion.body;

import java.util.List;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.conversion.VesselContents;
import rotp.addons.twoh.overwrite.undo.Contents;
import rotp.core.api.history.SilentBlocks;
import rotp.core.api.history.WorldHistory;

/**
 * What lies in a being that is a block. While it walks, the block's own store is with the being and in no level; it goes into the
 * world with the block when that settles and comes back when it lifts off. Whatever ends the being as that block lets it out where
 * it is. Server side.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class BodyContents {
    private static final AttachmentType<BlockEntity> STORE = AttachmentType.<BlockEntity>builder(() -> null).serialize(new Saved()).build();

    private BodyContents() {}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.id("walking_contents"), () -> STORE);
    }

    /** The store of the walking block this being is; null when nothing was ever in it, and while the block is settled. */
    @Nullable
    static BlockEntity of(LivingEntity being) {
        return being.getExistingDataOrNull(STORE);
    }

    /** The same, made if there is none yet; null for a block that stores nothing. */
    @Nullable
    static BlockEntity open(LivingEntity being, BlockState block) {
        BlockEntity store = of(being);
        if (store != null || !(block.getBlock() instanceof EntityBlock made)) return store;
        store = made.newBlockEntity(BlockPos.ZERO, block);
        if (store != null) being.setData(STORE, store);
        return store;
    }

    /** The being is this block from now on: what does not belong into that comes out. */
    static void fit(LivingEntity being, BlockState block) {
        BlockEntity store = of(being);
        if (store == null) return;
        if (store.getType().isValid(block)) store.setBlockState(block);
        else empty(being);
    }

    /**
     * What the being holds goes into its block, which stands in this cell by now. What cannot is let out there.
     *
     * @param formedGameTime in ticks, when it was first made something. It can hold these things since then
     */
    public static void give(LivingEntity being, ServerLevel level, BlockPos cell, long formedGameTime) {
        BlockEntity store = of(being);
        if (store == null) return;
        CompoundTag saved = save(store, level.registryAccess());
        if (saved == null || !SilentBlocks.loadBlockEntity(level, cell, saved)) {
            empty(being);
            return;
        }
        being.removeData(STORE);
        if (Contents.count(saved) != 0) WorldHistory.tellWritten(level, List.of(cell), formedGameTime);
    }

    /** The being takes along what was in its block, which has just gone out of its cell. What it cannot take is let out there. */
    public static void take(LivingEntity being, ServerLevel level, BlockPos cell, BlockEntity left) {
        WalkingForm form = WalkingForms.of(being);
        BlockEntity store = form == null ? null : copy(left, BlockPos.ZERO, form.block(), level.registryAccess());
        if (store != null) being.setData(STORE, store);
        else letOut(level, cell, left);
    }

    /** What the being holds is void: the same lies in its block. */
    public static void forget(LivingEntity being) {
        being.removeData(STORE);
    }

    /** What lies in this being comes out where it is, once; nothing happens to one that holds nothing. */
    public static void empty(LivingEntity being) {
        BlockEntity store = being.removeData(STORE);
        BodyChest.close(being);
        if (store == null || !(being.level() instanceof ServerLevel level)) return;
        BlockPos cell = WalkingBody.cell(being);
        BlockEntity here = copy(store, cell, store.getBlockState(), level.registryAccess());
        if (here != null) {
            here.setLevel(level);
            letOut(level, cell, here);
        }
        else if (store instanceof Container box) Containers.dropContents(level, cell, box);
    }

    /** The block's code lets it out as if it were broken there. */
    private static void letOut(ServerLevel level, BlockPos cell, BlockEntity store) {
        Walkers walkers = Walkers.of(level);
        walkers.emptied = store;
        try {
            VesselContents.leave(level, cell, store.getBlockState(), Blocks.AIR.defaultBlockState(), store);
        }
        finally {
            walkers.emptied = null;
        }
    }

    @Nullable
    private static BlockEntity copy(BlockEntity store, BlockPos cell, BlockState block, HolderLookup.Provider registries) {
        CompoundTag saved = save(store, registries);
        return saved == null ? null : BlockEntity.loadStatic(cell, block, saved, registries);
    }

    /** @return null when the block of another mod cannot be saved, as the game leaves it out of a chunk then */
    @Nullable
    private static CompoundTag save(BlockEntity store, HolderLookup.Provider registries) {
        try {
            return store.saveWithId(registries);
        }
        catch (RuntimeException failure) {
            LogUtils.getLogger().error("What lies in {} cannot be taken along", store.getBlockState(), failure);
            return null;
        }
    }

    private static final class Saved implements IAttachmentSerializer<CompoundTag, BlockEntity> {
        @Override
        @Nullable
        public BlockEntity read(IAttachmentHolder holder, CompoundTag tag, HolderLookup.Provider registries) {
            BlockState block = NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), tag.getCompound("Block"));
            return BlockEntity.loadStatic(BlockPos.ZERO, block, tag.getCompound("Store"), registries);
        }

        @Override
        @Nullable
        public CompoundTag write(@Nullable BlockEntity store, HolderLookup.Provider registries) {
            CompoundTag saved = store == null ? null : save(store, registries);
            if (saved == null) return null;
            CompoundTag tag = new CompoundTag();
            tag.put("Block", NbtUtils.writeBlockState(store.getBlockState()));
            tag.put("Store", saved);
            return tag;
        }
    }
}
