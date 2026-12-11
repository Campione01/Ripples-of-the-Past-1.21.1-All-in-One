package rotp.addons.twoh.overwrite.conversion;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.realm.mixin.RealmEntitySectionsMixin;
import net.minecraft.world.level.entity.EntitySection;

/** Identifies vessel stacks and inspects their last known locations without loading chunks. */
public final class VesselLocations {
    private static final String VESSEL = "rotp_twoh:vessel";
    private static final String ORIGINAL_MAX_SIZE = "original_max_size";

    public enum Kind { ENTITY, BLOCK, INVENTORY, CONTAINER, UNTRACKED }

    public enum Presence { PRESENT, ABSENT, UNAVAILABLE }

    public record Token(UUID id, long generation) {}

    public record Site(Kind kind, ResourceKey<Level> dimension, Vec3 position, @Nullable UUID entity) {}

    public record Observation(Presence presence, Site site) {}

    private record SlotMatch(ItemStack stack, @Nullable Consumer<ItemStack> replace) {}

    private VesselLocations() {}

    public static Site entity(Entity entity) {
        return new Site(Kind.ENTITY, entity.level().dimension(), entity.position(), entity.getUUID());
    }

    public static Site block(ServerLevel level, BlockPos pos) {
        return new Site(Kind.BLOCK, level.dimension(), Vec3.atLowerCornerOf(pos), null);
    }

    public static Site inventory(ServerPlayer holder) {
        return new Site(Kind.INVENTORY, holder.level().dimension(), holder.position(), holder.getUUID());
    }

    public static Site container(ServerLevel level, BlockPos pos) {
        return new Site(Kind.CONTAINER, level.dimension(), Vec3.atLowerCornerOf(pos), null);
    }

    public static CompoundTag save(Site site) {
        CompoundTag tag = new CompoundTag();
        tag.putString("kind", site.kind().name());
        tag.putString("dimension", site.dimension().location().toString());
        tag.putDouble("x", site.position().x);
        tag.putDouble("y", site.position().y);
        tag.putDouble("z", site.position().z);
        if (site.entity() != null) {
            tag.putUUID("entity", site.entity());
        }
        return tag;
    }

    @Nullable
    public static Site load(CompoundTag tag) {
        if (!tag.contains("kind", Tag.TAG_STRING) || !tag.contains("dimension", Tag.TAG_STRING)
                || !tag.contains("x", Tag.TAG_ANY_NUMERIC) || !tag.contains("y", Tag.TAG_ANY_NUMERIC)
                || !tag.contains("z", Tag.TAG_ANY_NUMERIC) || tag.contains("entity") && !tag.hasUUID("entity")) {
            return null;
        }
        Kind kind;
        try {
            kind = Kind.valueOf(tag.getString("kind"));
        } catch (IllegalArgumentException exception) {
            return null;
        }
        ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("dimension"));
        double x = tag.getDouble("x");
        double y = tag.getDouble("y");
        double z = tag.getDouble("z");
        UUID entity = tag.hasUUID("entity") ? tag.getUUID("entity") : null;
        if (dimension == null || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || ((kind == Kind.ENTITY || kind == Kind.INVENTORY) && entity == null)) {
            return null;
        }
        return new Site(kind, ResourceKey.create(Registries.DIMENSION, dimension), new Vec3(x, y, z), entity);
    }

    public static void tag(ItemStack stack, Token token) {
        if (stack.isEmpty()) {
            return;
        }
        CompoundTag stamp = stamp(stack);
        if (stamp == null) {
            stamp = new CompoundTag();
            Integer originalMaxSize = stack.get(DataComponents.MAX_STACK_SIZE);
            if (originalMaxSize != null) {
                stamp.putInt(ORIGINAL_MAX_SIZE, originalMaxSize);
            }
        }
        stamp.putUUID("id", token.id());
        stamp.putLong("generation", token.generation());
        CompoundTag updated = stamp;
        CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> data.put(VESSEL, updated));
        stack.set(DataComponents.MAX_STACK_SIZE, 1);
    }

    public static Optional<Token> token(ItemStack stack) {
        CompoundTag stamp = stamp(stack);
        if (stamp == null || !stamp.hasUUID("id") || !stamp.contains("generation", Tag.TAG_LONG)) {
            return Optional.empty();
        }
        return Optional.of(new Token(stamp.getUUID("id"), stamp.getLong("generation")));
    }

    public static boolean strip(ItemStack stack) {
        CompoundTag stamp = stamp(stack);
        if (stamp == null) {
            return false;
        }
        CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> data.remove(VESSEL));
        int originalMaxSize = stamp.getInt(ORIGINAL_MAX_SIZE);
        if (originalMaxSize >= 1 && originalMaxSize <= 99) {
            stack.set(DataComponents.MAX_STACK_SIZE, originalMaxSize);
        } else {
            stack.remove(DataComponents.MAX_STACK_SIZE);
        }
        return true;
    }

    /** Removes matching stamps from the stack and its immediate contents. */
    public static void stripWhere(ItemStack stack, Predicate<Token> shouldStrip) {
        if (stack.isEmpty()) {
            return;
        }
        stripMatching(stack, shouldStrip);
        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        if (container != null) {
            List<ItemStack> contents = container.stream().toList();
            if (stripMatchingContents(contents, shouldStrip)) {
                stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(contents));
            }
        }
        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) {
            List<ItemStack> contents = bundle.itemCopyStream().toList();
            if (stripMatchingContents(contents, shouldStrip)) {
                stack.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(contents));
            }
        }
    }

    private static boolean stripMatchingContents(List<ItemStack> contents, Predicate<Token> shouldStrip) {
        boolean changed = false;
        for (ItemStack item : contents) {
            changed |= stripMatching(item, shouldStrip);
        }
        return changed;
    }

    private static boolean stripMatching(ItemStack stack, Predicate<Token> shouldStrip) {
        return token(stack).filter(shouldStrip).isPresent() && strip(stack);
    }

    @Nullable
    private static CompoundTag stamp(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (stack.isEmpty() || data == null || !data.contains(VESSEL)) {
            return null;
        }
        CompoundTag tag = data.copyTag();
        return tag.contains(VESSEL, Tag.TAG_COMPOUND) ? tag.getCompound(VESSEL) : null;
    }

    public static List<Token> tokens(ItemStack stack) {
        if (stack.isEmpty()) {
            return List.of();
        }
        List<Token> result = new ArrayList<>();
        token(stack).ifPresent(result::add);
        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        if (container != null) {
            for (ItemStack item : container.nonEmptyItems()) {
                token(item).ifPresent(result::add);
            }
        }
        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) {
            for (ItemStack item : bundle.items()) {
                token(item).ifPresent(result::add);
            }
        }
        return result;
    }

    public static Observation observe(MinecraftServer server, Site site, Token token,
                                      @Nullable ResourceLocation expectedBlock) {
        ServerLevel level = server.getLevel(site.dimension());
        if (site.kind() == Kind.ENTITY) {
            return observeEntity(server, level, site, token);
        }
        if (site.kind() == Kind.INVENTORY) {
            ServerPlayer holder = server.getPlayerList().getPlayer(site.entity());
            if (holder == null) {
                return new Observation(Presence.UNAVAILABLE, site);
            }
            if (find(holder.getInventory(), token) != null) {
                return new Observation(Presence.PRESENT, inventory(holder));
            }
            return new Observation(loadedChunk(holder.serverLevel(), holder.blockPosition()) == null
                    ? Presence.UNAVAILABLE : Presence.ABSENT, site);
        }

        BlockPos pos = BlockPos.containing(site.position());
        LevelChunk chunk = level == null ? null : loadedChunk(level, pos);
        if (chunk == null) {
            return new Observation(Presence.UNAVAILABLE, site);
        }
        if (site.kind() == Kind.BLOCK) {
            ResourceLocation found = BuiltInRegistries.BLOCK.getKey(chunk.getBlockState(pos).getBlock());
            return new Observation(found.equals(expectedBlock) ? Presence.PRESENT : Presence.ABSENT, site);
        }
        if (site.kind() == Kind.CONTAINER) {
            boolean complete = connectedChestLoaded(level, pos, chunk.getBlockState(pos));
            if (findContainerItem(level, chunk, pos, token, complete, false) != null) {
                return new Observation(Presence.PRESENT, site);
            }
            return new Observation(complete ? Presence.ABSENT : Presence.UNAVAILABLE, site);
        }
        return new Observation(Presence.ABSENT, site);
    }

    private static Observation observeEntity(MinecraftServer server, @Nullable ServerLevel level, Site site, Token token) {
        Entity found = findEntity(server, level, site, entity -> matches(entity, token));
        if (found != null) {
            return new Observation(Presence.PRESENT, entity(found));
        }
        BlockPos pos = BlockPos.containing(site.position());
        boolean loaded = level != null && loadedChunk(level, pos) != null
                && level.areEntitiesLoaded(ChunkPos.asLong(pos));
        return new Observation(loaded ? Presence.ABSENT : Presence.UNAVAILABLE, site);
    }

    @Nullable
    public static Entity entityAt(ServerLevel level, Site site) {
        UUID id = site.entity();
        if (id == null) return null;
        Entity visible = level.getEntity(id);
        if (visible != null || level.dimension() != TwohRealm.DIMENSION) return visible;
        // Realm transfers can occupy an entity section before its visible UUID index is populated.
        var sections = ((RealmEntitySectionsMixin) level.getEntities()).rotp_twoh$realmSections();
        return sections.getExistingSectionsInChunk(ChunkPos.asLong(BlockPos.containing(site.position())))
                .flatMap(EntitySection::getEntities)
                .filter(entity -> entity.isAlive() && entity.level() == level && entity.getUUID().equals(id))
                .findFirst().orElse(null);
    }

    @Nullable
    private static Entity findEntity(MinecraftServer server, @Nullable ServerLevel expected, Site site,
                                     Predicate<Entity> matches) {
        UUID id = site.entity();
        Entity found = expected == null ? null : entityAt(expected, site);
        if (found != null && found.isAlive() && matches.test(found)) {
            return found;
        }
        if (id != null) {
            for (ServerLevel level : server.getAllLevels()) {
                if (level != expected) {
                    found = level.getEntity(id);
                    if (found != null && found.isAlive() && matches.test(found)) {
                        return found;
                    }
                }
            }
        }
        return null;
    }

    private static boolean matches(Entity entity, Token token) {
        return !(entity instanceof ItemEntity item) || contains(item.getItem(), token);
    }

    @Nullable
    private static LevelChunk loadedChunk(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private static boolean connectedChestLoaded(ServerLevel level, BlockPos pos, BlockState state) {
        return !(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE
                || loadedChunk(level, pos.relative(ChestBlock.getConnectedDirection(state))) != null;
    }

    static boolean protectedVessel(MinecraftServer server, Site site, Token token) {
        SlotMatch match = findWritableItem(server, site, token);
        return match != null && StandProof.protects(matchingStack(match.stack(), token));
    }

    public static boolean canRemoveItem(MinecraftServer server, Site site, Token token) {
        SlotMatch match = findWritableItem(server, site, token);
        return match != null && match.replace() != null
                && !StandProof.protects(matchingStack(match.stack(), token));
    }

    public static boolean removeItem(MinecraftServer server, Site site, Token token) {
        SlotMatch match = findWritableItem(server, site, token);
        if (match == null || match.replace() == null
                || StandProof.protects(matchingStack(match.stack(), token))) {
            return false;
        }
        match.replace().accept(withoutVessel(match.stack(), token));
        return true;
    }

    @Nullable
    private static SlotMatch findWritableItem(MinecraftServer server, Site site, Token token) {
        if (site.kind() == Kind.ENTITY) {
            Entity found = findEntity(server, server.getLevel(site.dimension()), site,
                    entity -> entity instanceof ItemEntity item && contains(item.getItem(), token));
            if (found instanceof ItemEntity item) {
                return new SlotMatch(item.getItem(), replacement -> {
                    item.setItem(replacement);
                    if (replacement.isEmpty()) {
                        item.discard();
                    }
                });
            }
            return null;
        }
        if (site.kind() == Kind.INVENTORY) {
            ServerPlayer holder = server.getPlayerList().getPlayer(site.entity());
            return holder == null ? null : find(holder.getInventory(), token);
        }
        if (site.kind() == Kind.CONTAINER) {
            ServerLevel level = server.getLevel(site.dimension());
            BlockPos pos = BlockPos.containing(site.position());
            LevelChunk chunk = level == null ? null : loadedChunk(level, pos);
            return chunk == null ? null : findContainerItem(level, chunk, pos, token,
                    connectedChestLoaded(level, pos, chunk.getBlockState(pos)), true);
        }
        return null;
    }

    @Nullable
    private static SlotMatch findContainerItem(ServerLevel level, LevelChunk chunk, BlockPos pos, Token token,
                                               boolean complete, boolean writable) {
        BlockEntity blockEntity = chunk.getBlockEntity(pos);
        if (complete) {
            BlockState state = chunk.getBlockState(pos);
            IItemHandler unsided = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, blockEntity, null);
            SlotMatch match = find(unsided, token, writable);
            if (match != null) {
                return match;
            }
            for (Direction side : Direction.values()) {
                IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, blockEntity, side);
                if (handler != unsided) {
                    match = find(handler, token, writable);
                    if (match != null) {
                        return match;
                    }
                }
            }
        }
        return blockEntity instanceof Container container ? find(container, token) : null;
    }

    @Nullable
    private static SlotMatch find(@Nullable IItemHandler handler, Token token, boolean writable) {
        IItemHandlerModifiable modifiable = handler instanceof IItemHandlerModifiable value ? value : null;
        if (handler == null || (writable && modifiable == null)) {
            return null;
        }
        for (int index = 0; index < handler.getSlots(); index++) {
            ItemStack item = handler.getStackInSlot(index);
            if (contains(item, token)) {
                int slot = index;
                return new SlotMatch(item, modifiable == null ? null : replacement -> modifiable.setStackInSlot(slot, replacement));
            }
        }
        return null;
    }

    @Nullable
    private static SlotMatch find(Container container, Token token) {
        for (int index = 0; index < container.getContainerSize(); index++) {
            ItemStack item = container.getItem(index);
            if (contains(item, token)) {
                int slot = index;
                return new SlotMatch(item, replacement -> {
                    container.setItem(slot, replacement);
                    container.setChanged();
                });
            }
        }
        return null;
    }

    private static boolean contains(ItemStack stack, Token token) {
        return !matchingStack(stack, token).isEmpty();
    }

    private static ItemStack matchingStack(ItemStack stack, Token token) {
        if (token.equals(token(stack).orElse(null))) return stack;
        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        if (container != null) {
            for (ItemStack item : container.nonEmptyItems()) {
                if (token.equals(token(item).orElse(null))) return item;
            }
        }
        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) {
            for (ItemStack item : bundle.items()) {
                if (token.equals(token(item).orElse(null))) return item;
            }
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack withoutVessel(ItemStack stack, Token token) {
        if (token.equals(token(stack).orElse(null))) {
            return ItemStack.EMPTY;
        }
        ItemStack replacement = stack.copy();
        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        if (container != null) {
            List<ItemStack> contents = new ArrayList<>(container.stream().toList());
            for (int index = 0; index < contents.size(); index++) {
                if (token.equals(token(contents.get(index)).orElse(null))) {
                    contents.set(index, ItemStack.EMPTY);
                    replacement.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(contents));
                    return replacement;
                }
            }
        }
        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) {
            List<ItemStack> contents = new ArrayList<>(bundle.itemCopyStream().toList());
            for (int index = 0; index < contents.size(); index++) {
                if (token.equals(token(contents.get(index)).orElse(null))) {
                    contents.remove(index);
                    replacement.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(contents));
                    return replacement;
                }
            }
        }
        return stack;
    }

    public static Optional<BlockPos> physicalContainer(AbstractContainerMenu menu) {
        BlockPos position = null;
        CompoundContainer combined = null;
        ServerPlayer viewer = null;
        for (Slot slot : menu.slots) {
            Container container = slot.container;
            if (slot instanceof SlotItemHandler capabilitySlot && capabilitySlot.getItemHandler() instanceof InvWrapper wrapper) {
                container = wrapper.getInv();
            }
            if (container instanceof Inventory inventory && inventory.player instanceof ServerPlayer player) {
                viewer = player;
            } else if (container instanceof BlockEntity blockEntity && blockEntity.getLevel() instanceof ServerLevel
                    && !blockEntity.isRemoved()) {
                BlockPos candidate = blockEntity.getBlockPos();
                if (position != null && !position.equals(candidate)) {
                    return Optional.empty();
                }
                position = candidate;
            } else if (container instanceof CompoundContainer chest) {
                if (combined != null && combined != chest) {
                    return Optional.empty();
                }
                combined = chest;
            }
        }
        if (position != null || combined == null || viewer == null) {
            return Optional.ofNullable(position);
        }
        // The menu's double chest hides its two block entities. Match a loaded half by inventory identity.
        BlockPos center = viewer.blockPosition();
        ServerLevel level = viewer.serverLevel();
        for (int x = (center.getX() - 8) >> 4; x <= ((center.getX() + 8) >> 4); x++) {
            for (int z = (center.getZ() - 8) >> 4; z <= ((center.getZ() + 8) >> 4); z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    if (blockEntity instanceof Container candidate && !blockEntity.isRemoved() && combined.contains(candidate)) {
                        return Optional.of(blockEntity.getBlockPos());
                    }
                }
            }
        }
        return Optional.empty();
    }
}
