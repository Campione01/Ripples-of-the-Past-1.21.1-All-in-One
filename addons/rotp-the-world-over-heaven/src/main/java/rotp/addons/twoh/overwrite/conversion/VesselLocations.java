package rotp.addons.twoh.overwrite.conversion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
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
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.realm.mixin.RealmEntitySectionsMixin;
import net.minecraft.world.level.entity.EntitySection;

/** Identifies vessel stacks and inspects their last known locations without loading chunks. */
public final class VesselLocations {
    private static final String VESSEL = "rotp_twoh:vessel";
    private static final String ORIGINAL_MAX_SIZE = "original_max_size";
    private static final int SEARCH_RANGE = 16;
    /** The close event still finds the menu on its player, though it no longer holds anything for him. */
    private static final Set<AbstractContainerMenu> CLOSED = Collections.newSetFromMap(new WeakHashMap<>());

    /** A carrier is an entity with the thing on it: a chest on wheels or on a mount, a frame, a mob's bag, an enderman's hands. */
    public enum Kind {
        ENTITY, BLOCK, INVENTORY, CONTAINER, ENDER_CHEST, CARRIER, UNTRACKED;

        private boolean needsEntity() {
            return this == ENTITY || this == INVENTORY || this == ENDER_CHEST || this == CARRIER;
        }
    }

    public enum Presence { PRESENT, ABSENT, UNAVAILABLE }

    public record Token(UUID id, long generation) {}

    public record Site(Kind kind, ResourceKey<Level> dimension, Vec3 position, @Nullable UUID entity) {}

    public record Observation(Presence presence, Site site) {}

    private record SlotMatch(ItemStack stack, Predicate<ItemStack> replace) {}

    private VesselLocations() {}

    public static Site entity(Entity entity) {
        return new Site(Kind.ENTITY, entity.level().dimension(), entity.position(), entity.getUUID());
    }

    public static Site block(ServerLevel level, BlockPos pos) {
        return new Site(Kind.BLOCK, level.dimension(), Vec3.atBottomCenterOf(pos), null);
    }

    public static Site inventory(ServerPlayer holder) {
        return new Site(Kind.INVENTORY, holder.level().dimension(), holder.position(), holder.getUUID());
    }

    static Site carrier(Entity carrier) {
        return new Site(Kind.CARRIER, carrier.level().dimension(), carrier.position(), carrier.getUUID());
    }

    public static Site container(ServerLevel level, BlockPos pos) {
        return new Site(Kind.CONTAINER, level.dimension(), Vec3.atBottomCenterOf(pos), null);
    }

    /** On its way to somewhere else, or gone from here without a trace. */
    static Site untracked(Level level, Vec3 last) {
        return new Site(Kind.UNTRACKED, level.dimension(), last, null);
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
                || kind.needsEntity() && entity == null) {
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

    /** @param expectedBlock what the thing is while it is a block, standing, falling or carried; null for all others */
    public static Observation observe(MinecraftServer server, Site site, Token token,
                                      @Nullable ResourceLocation expectedBlock) {
        ServerLevel level = server.getLevel(site.dimension());
        if (site.kind() == Kind.UNTRACKED) {
            return new Observation(Presence.ABSENT, site);
        }
        if (site.kind() == Kind.ENTITY) {
            return observeEntity(server, level, site, entity -> matches(entity, token));
        }
        if (site.kind() == Kind.CARRIER) {
            return observeEntity(server, level, site, entity -> expectedBlock == null ? carried(entity, token) != null
                    : entity instanceof EnderMan enderman && is(enderman.getCarriedBlock(), expectedBlock));
        }
        if (site.kind() == Kind.INVENTORY || site.kind() == Kind.ENDER_CHEST) {
            ServerPlayer holder = server.getPlayerList().getPlayer(site.entity());
            if (holder == null) {
                return new Observation(Presence.UNAVAILABLE, site);
            }
            if (site.kind() == Kind.ENDER_CHEST) {
                // It has no place of its own: the last one is where the thing was put in.
                return new Observation(find(holder.getEnderChestInventory(), token) != null
                        ? Presence.PRESENT : Presence.ABSENT, site);
            }
            if (held(holder, token) != null) {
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
            boolean there = is(chunk.getBlockState(pos), expectedBlock)
                    || chunk.getBlockEntity(pos) instanceof PistonMovingBlockEntity moving && is(moving.getMovedState(), expectedBlock);
            return new Observation(there ? Presence.PRESENT : Presence.ABSENT, site);
        }
        boolean complete = connectedChestLoaded(level, pos, chunk.getBlockState(pos));
        if (findContainerItem(level, chunk, pos, token, complete, false) != null) {
            return new Observation(Presence.PRESENT, site);
        }
        return new Observation(complete ? Presence.ABSENT : Presence.UNAVAILABLE, site);
    }

    private static boolean is(@Nullable BlockState state, @Nullable ResourceLocation block) {
        return state != null && BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(block);
    }

    /**
     * Looks for a stack that moved on without a word: what lies or drives around its last place, the storages beside it,
     * then the players. A hopper, a mob or a menu of another mod takes things this way.
     */
    @Nullable
    static Site search(MinecraftServer server, Site last, Token token) {
        ServerLevel level = server.getLevel(last.dimension());
        Vec3 from = last.position();
        Entity mover = last.kind() == Kind.INVENTORY ? server.getPlayerList().getPlayer(last.entity())
                : last.kind() == Kind.CARRIER ? findEntity(server, level, last, entity -> true) : null;
        if (mover != null) {
            level = (ServerLevel) mover.level();
            from = mover.position();
        }
        if (level != null) {
            for (Entity entity : level.getEntities((Entity) null, AABB.ofSize(from, 2 * SEARCH_RANGE, 2 * SEARCH_RANGE, 2 * SEARCH_RANGE),
                    entity -> entity.isAlive() && !(entity instanceof Player))) {
                if (entity instanceof ItemEntity item ? contains(item.getItem(), token) : carried(entity, token) != null) {
                    return entity instanceof ItemEntity ? entity(entity) : carrier(entity);
                }
            }
            ChunkPos middle = new ChunkPos(BlockPos.containing(from));
            for (int x = middle.x - 1; x <= middle.x + 1; x++) {
                for (int z = middle.z - 1; z <= middle.z + 1; z++) {
                    LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                    if (chunk == null) continue;
                    for (BlockPos pos : List.copyOf(chunk.getBlockEntities().keySet())) {
                        if (findContainerItem(level, chunk, pos, token,
                                connectedChestLoaded(level, pos, chunk.getBlockState(pos)), false) != null) {
                            return container(level, pos);
                        }
                    }
                }
            }
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (held(player, token) != null) return inventory(player);
            if (find(player.getEnderChestInventory(), token) != null) {
                return new Site(Kind.ENDER_CHEST, level == null ? last.dimension() : level.dimension(), from, player.getUUID());
            }
        }
        return null;
    }

    /** Where a menu that names no block keeps this stack, or a place nobody can read. */
    static Site storageOf(ServerPlayer viewer, Token token) {
        Site here = inventory(viewer);
        Site found = search(viewer.server, here, token);
        return found != null && !(found.kind() == Kind.INVENTORY && viewer.getUUID().equals(found.entity())) ? found
                : untracked(viewer.level(), here.position());
    }

    static void closed(AbstractContainerMenu menu) {
        CLOSED.add(menu);
    }

    private static Observation observeEntity(MinecraftServer server, @Nullable ServerLevel level, Site site,
                                             Predicate<Entity> matches) {
        Entity found = findEntity(server, level, site, matches);
        if (found != null) {
            return new Observation(Presence.PRESENT, site.kind() == Kind.CARRIER ? carrier(found) : entity(found));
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
        SlotMatch match = stackAt(server, site, token, false);
        return match != null && StandProof.protects(matchingStack(match.stack(), token));
    }

    /** A copy of the thing alone, without its stamp and without what others put into it. Empty when it is not there. */
    static ItemStack stack(MinecraftServer server, Site site, Token token) {
        SlotMatch match = stackAt(server, site, token, false);
        ItemStack thing = match == null ? ItemStack.EMPTY : matchingStack(match.stack(), token).copy();
        strip(thing);
        VesselContents.empty(thing);
        return thing;
    }

    /**
     * @param left what stays in its place
     * @return the stack taken out; empty when it is protected or its storage does not give it out
     */
    static ItemStack removeItem(MinecraftServer server, Site site, Token token, ItemStack left) {
        SlotMatch match = stackAt(server, site, token, true);
        if (match == null) match = stackAt(server, site, token, false);
        if (match == null) return ItemStack.EMPTY;
        ItemStack thing = matchingStack(match.stack(), token).copy();
        return !StandProof.protects(thing) && match.replace().test(replaced(match.stack(), token, left)) ? thing : ItemStack.EMPTY;
    }

    @Nullable
    private static SlotMatch stackAt(MinecraftServer server, Site site, Token token, boolean writable) {
        ServerLevel level = server.getLevel(site.dimension());
        return switch (site.kind()) {
            case ENTITY -> findEntity(server, level, site, entity -> entity instanceof ItemEntity && matches(entity, token))
                    instanceof ItemEntity item ? new SlotMatch(item.getItem(), replacement -> {
                        item.setItem(replacement);
                        if (replacement.isEmpty()) {
                            item.discard();
                        }
                        return true;
                    }) : null;
            case CARRIER -> {
                Entity carrier = findEntity(server, level, site, entity -> carried(entity, token) != null);
                yield carrier == null ? null : carried(carrier, token);
            }
            case INVENTORY, ENDER_CHEST -> {
                ServerPlayer holder = server.getPlayerList().getPlayer(site.entity());
                yield holder == null ? null : site.kind() == Kind.INVENTORY ? held(holder, token)
                        : find(holder.getEnderChestInventory(), token);
            }
            case CONTAINER -> {
                BlockPos pos = BlockPos.containing(site.position());
                LevelChunk chunk = level == null ? null : loadedChunk(level, pos);
                yield chunk == null ? null : findContainerItem(level, chunk, pos, token,
                        connectedChestLoaded(level, pos, chunk.getBlockState(pos)), writable);
            }
            case BLOCK, UNTRACKED -> null;
        };
    }

    /** What a player has about him: his inventory, the cursor, the crafting grid and what lies loose in an open menu. */
    @Nullable
    private static SlotMatch held(ServerPlayer holder, Token token) {
        SlotMatch match = find(holder.getInventory(), token);
        if (match == null) match = find(holder.inventoryMenu.getCraftSlots(), token);
        if (match == null) match = onCursor(holder.inventoryMenu, token);
        AbstractContainerMenu menu = holder.containerMenu;
        if (match != null || menu == holder.inventoryMenu || CLOSED.contains(menu)) return match;
        match = onCursor(menu, token);
        if (match != null) return match;
        for (Slot slot : menu.slots) {
            if (loose(slot) && contains(slot.getItem(), token)) {
                return new SlotMatch(slot.getItem(), replacement -> {
                    slot.set(replacement);
                    return true;
                });
            }
        }
        return null;
    }

    @Nullable
    private static SlotMatch onCursor(AbstractContainerMenu menu, Token token) {
        return contains(menu.getCarried(), token) ? new SlotMatch(menu.getCarried(), replacement -> {
            menu.setCarried(replacement);
            return true;
        }) : null;
    }

    /** Goes back to the player when the menu closes, unlike what a block, an entity or another storage keeps. */
    private static boolean loose(Slot slot) {
        Container container = slot.container;
        return !(slot instanceof SlotItemHandler || container instanceof Inventory || container instanceof BlockEntity
                || container instanceof CompoundContainer || container instanceof Entity
                || container instanceof PlayerEnderChestContainer || container instanceof ResultContainer);
    }

    @Nullable
    private static SlotMatch carried(Entity entity, Token token) {
        if (entity instanceof Player || entity instanceof ItemEntity) return null;
        if (entity instanceof ItemFrame frame) {
            return contains(frame.getItem(), token) ? new SlotMatch(frame.getItem(), replacement -> {
                frame.setItem(replacement);
                return true;
            }) : null;
        }
        SlotMatch match = entity instanceof InventoryCarrier bag ? find(bag.getInventory(), token)
                : entity instanceof Container container ? find(container, token) : null;
        return match != null ? match : find(entity.getCapability(Capabilities.ItemHandler.ENTITY), token, false);
    }

    @Nullable
    private static SlotMatch findContainerItem(ServerLevel level, LevelChunk chunk, BlockPos pos, Token token,
                                               boolean complete, boolean writable) {
        BlockEntity blockEntity = chunk.getBlockEntity(pos);
        if (complete) {
            BlockState state = chunk.getBlockState(pos);
            IItemHandler unsided = BlockOverwrites.itemHandler(level, pos, state, blockEntity, null);
            SlotMatch match = find(unsided, token, writable);
            if (match != null) {
                return match;
            }
            for (Direction side : Direction.values()) {
                IItemHandler handler = BlockOverwrites.itemHandler(level, pos, state, blockEntity, side);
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
                return new SlotMatch(item, replacement -> {
                    if (modifiable == null) {
                        return replacement.isEmpty() && contains(handler.extractItem(slot, 1, true), token)
                                && !handler.extractItem(slot, 1, false).isEmpty();
                    }
                    modifiable.setStackInSlot(slot, replacement);
                    return true;
                });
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
                    return true;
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

    private static ItemStack replaced(ItemStack stack, Token token, ItemStack left) {
        if (token.equals(token(stack).orElse(null))) {
            return left;
        }
        ItemStack replacement = stack.copy();
        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        if (container != null) {
            List<ItemStack> contents = new ArrayList<>(container.stream().toList());
            for (int index = 0; index < contents.size(); index++) {
                if (token.equals(token(contents.get(index)).orElse(null))) {
                    contents.set(index, left);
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
                    if (left.isEmpty()) contents.remove(index);
                    else contents.set(index, left);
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
