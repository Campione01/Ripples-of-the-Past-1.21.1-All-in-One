package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
import net.minecraft.world.entity.animal.horse.Donkey;
import net.minecraft.world.entity.animal.horse.Mule;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.entity.vehicle.MinecartHopper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import rotp.core.api.history.WorldHistory;

/** Server-side identities and direct slot observations of corpse storage. */
@EventBusSubscriber(modid = D4CAddon.MOD_ID)
public final class D4CCorpseStorage {
    private static final String MARKER = "rotp_d4c_corpse_storage";

    private record Location(ResourceKey<Level> dimension, BlockPos pos) {
        static Location at(ServerLevel level, BlockPos pos) {
            return new Location(level.dimension(), pos.immutable());
        }
    }

    private static final class Storage {
        final UUID id;
        final boolean placedByPlayer;
        @Nullable final UUID carrier;
        final Map<UUID, Integer> slots = new HashMap<>();
        Location location;
        boolean inTransit;

        Storage(UUID id, boolean placedByPlayer, @Nullable UUID carrier, Location location) {
            this.id = id;
            this.placedByPlayer = placedByPlayer;
            this.carrier = carrier;
            this.location = location;
        }
    }

    private record Placement(BlockEvent.EntityPlaceEvent event, BlockEntity entity) {}
    private record Inventory(Container container, int firstSlot) {}
    private record Join(Entity entity, EntityJoinLevelEvent event) {}

    private final D4CCorpseRegistry registry;
    private final Map<UUID, Storage> byId = new HashMap<>();
    private final Map<Location, Storage> blocks = new HashMap<>();
    private final Map<ResourceKey<Level>, Map<Long, Set<BlockPos>>> indexedBlocks = new HashMap<>();
    private final Map<UUID, Storage> mobile = new HashMap<>();
    private final Map<ResourceKey<Level>, Map<UUID, Entity>> loadedEntities = new HashMap<>();
    private final Map<ResourceKey<Level>, List<Join>> joining = new HashMap<>();
    private final Map<ResourceKey<Level>, Set<BlockPos>> dirtyBlocks = new HashMap<>();
    // With an original in them whose booked place could not be asked.
    private final Map<ResourceKey<Level>, Set<BlockPos>> waitingBlocks = new HashMap<>();
    private final Map<ResourceKey<Level>, List<Placement>> placements = new HashMap<>();

    D4CCorpseStorage(D4CCorpseRegistry registry) {
        this.registry = registry;
    }

    @Nullable
    private static D4CCorpseStorage storage(ServerLevel level) {
        var server = level.getServer();
        return server.isSameThread() && server.overworld() != null
                ? D4CCorpseRegistry.get(server).storage() : null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerPlacement(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer) || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        D4CCorpseStorage storage = storage(level);
        if (storage == null) {
            return;
        }
        List<BlockSnapshot> snapshots = event instanceof BlockEvent.EntityMultiPlaceEvent multiple
                ? multiple.getReplacedBlockSnapshots() : List.of(event.getBlockSnapshot());
        for (BlockSnapshot snapshot : snapshots) {
            BlockEntity entity = loadedBlock(level, snapshot.getPos());
            // The other half of a chest can appear in the same placement snapshots as its state changes.
            if (isStorageBlock(entity) && snapshot.getState().getBlock() != entity.getBlockState().getBlock()) {
                storage.placements.computeIfAbsent(level.dimension(), ignored -> new ArrayList<>())
                        .add(new Placement(event, entity));
            }
        }
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getChunk() instanceof LevelChunk chunk && chunk.getLevel() instanceof ServerLevel level) {
            D4CCorpseStorage storage = storage(level);
            if (storage != null) {
                storage.positions(level, chunk).forEach(pos -> storage.queue(level, pos));
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (event.getChunk() instanceof LevelChunk chunk && chunk.getLevel() instanceof ServerLevel level) {
            D4CCorpseStorage storage = storage(level);
            if (storage != null) {
                storage.acceptPlacements(level, chunk);
                for (BlockPos pos : storage.positions(level, chunk)) {
                    storage.scanBlock(level, chunk, pos);
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && isStorageCarrier(event.getEntity())) {
            D4CCorpseStorage storage = storage(level);
            if (storage != null) {
                storage.joining.computeIfAbsent(level.dimension(), ignored -> new ArrayList<>())
                        .add(new Join(event.getEntity(), event));
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) {
            D4CCorpseStorage storage = storage(level);
            if (storage != null) {
                storage.scanLevel(level);
            }
        }
    }

    public static void blockChanged(Level level, BlockPos pos) {
        if (level instanceof ServerLevel serverLevel) {
            D4CCorpseStorage storage = storage(serverLevel);
            if (storage != null && isStorageBlock(loadedBlock(serverLevel, pos))) {
                storage.queue(serverLevel, pos);
            }
        }
    }

    public static void blockRemoved(Level level, BlockPos pos) {
        if (level instanceof ServerLevel serverLevel) {
            D4CCorpseStorage storage = storage(serverLevel);
            if (storage != null) {
                storage.forget(storage.blocks.get(Location.at(serverLevel, pos)));
                storage.queue(serverLevel, pos);
            }
        }
    }

    /** Suspicious sand or gravel that goes, dug up, fallen or blown up, drops nothing. An original found in it stays there. */
    public static void dugUp(Level level, BlockPos pos) {
        if (level instanceof ServerLevel serverLevel && storage(serverLevel) != null
                && loadedBlock(serverLevel, pos) instanceof BrushableBlockEntity ground
                && !WorldHistory.isApplying(serverLevel.getServer())) {
            D4CCorpseEvents.layDown(serverLevel, Vec3.atCenterOf(pos), ground.getItem(), left -> {});
        }
    }

    /**
     * Lays down the originals in a container that is about to be written over with everything in it. Not for every block that
     * goes: most drop their things themselves, and a shulker box keeps them in its item.
     */
    public static void layDown(ServerLevel level, BlockPos pos) {
        BlockEntity entity = loadedBlock(level, pos);
        Inventory inventory = isStorageBlock(entity) ? blockInventory(entity) : null;
        if (inventory == null) return;
        for (int i = inventory.firstSlot; i < inventory.container.getContainerSize(); i++) {
            int slot = i;
            D4CCorpseEvents.layDown(level, Vec3.atCenterOf(pos), inventory.container.getItem(slot),
                    stack -> inventory.container.setItem(slot, stack));
        }
    }

    public static void cartPlaced(ServerLevel level, Entity entity) {
        if (entity instanceof MinecartChest || entity instanceof MinecartHopper) {
            D4CCorpseStorage storage = storage(level);
            if (storage != null) {
                storage.registerMobile(level, entity, true);
            }
        }
    }

    public static void horseChestInstalled(AbstractChestedHorse horse, Player player) {
        if (player instanceof ServerPlayer && isPackAnimal(horse) && horse.hasChest() && horse.level() instanceof ServerLevel level) {
            D4CCorpseStorage storage = storage(level);
            if (storage != null) {
                storage.registerMobile(level, horse, true);
            }
        }
    }

    public static void horseChestRemoved(AbstractChestedHorse horse) {
        if (isPackAnimal(horse) && horse.level() instanceof ServerLevel level) {
            D4CCorpseStorage storage = storage(level);
            if (storage != null) {
                storage.discardMobile(horse);
            }
        }
    }

    public static void entityRemoving(Entity entity, Entity.RemovalReason reason) {
        if (!isStorageCarrier(entity) || !(entity.level() instanceof ServerLevel level)) {
            return;
        }
        D4CCorpseStorage storage = storage(level);
        if (storage == null) {
            return;
        }
        Map<UUID, Entity> loaded = storage.loadedEntities.get(level.dimension());
        if (loaded != null) {
            loaded.remove(entity.getUUID(), entity);
        }
        Storage row = storage.mobile.get(entity.getUUID());
        if (row == null || !matches(row, entity.getPersistentData()) || !row.location.dimension.equals(level.dimension())) {
            return;
        }
        if (reason.shouldDestroy()) {
            storage.discardMobile(entity);
        } else if (reason == Entity.RemovalReason.CHANGED_DIMENSION || reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER) {
            row.inTransit = true;
            storage.replaceSlots(row, Map.of());
            storage.registry.storageScanned(row.id, Set.of());
            storage.registry.setDirty();
        }
    }

    public static void beforeMobileSave(Entity entity) {
        if (isStorageCarrier(entity) && !entity.isRemoved() && entity.level() instanceof ServerLevel level) {
            D4CCorpseStorage storage = storage(level);
            if (storage != null) {
                storage.scanMobile(level, entity);
            }
        }
    }

    void reconcileSpring(@Nullable ServerLevel level, UUID id) {
        Storage row = byId.get(id);
        if (level == null || row == null) return;
        if (row.carrier != null) {
            Entity carrier = level.getEntity(row.carrier);
            if (carrier != null) scanMobile(level, carrier);
        } else {
            LevelChunk chunk = loadedChunk(level, row.location.pos);
            if (chunk != null) scanBlock(level, chunk, row.location.pos);
        }
    }

    boolean carries(Entity npc, UUID container, UUID token, ItemStack stack) {
        Storage row = mobile.get(npc.getUUID());
        if (row == null || !row.id.equals(container) || !matches(row, npc.getPersistentData())) return false;
        Inventory inventory = mobileInventory(npc);
        Integer slot = row.slots.get(token);
        return inventory != null && slot != null && slot >= inventory.firstSlot && slot < inventory.container.getContainerSize()
                && inventory.container.getItem(slot) == stack;
    }

    boolean confirms(ServerLevel level, BlockPos at, UUID container, UUID token) {
        return confirms(level, at, container, token, false);
    }

    boolean confirmsReplacement(ServerLevel level, BlockPos at, UUID container, UUID token) {
        return confirms(level, at, container, token, true);
    }

    /** Whether the recorded storage still has a stack of this receipt other than the one seen elsewhere. */
    D4CCorpseRegistry.Custody receiptCustody(MinecraftServer server, UUID container, UUID token, ItemStack seen) {
        Storage row = byId.get(container);
        if (row == null) return D4CCorpseRegistry.Custody.ABSENT;
        ServerLevel level = server.getLevel(row.location.dimension);
        if (row.inTransit || level == null) return D4CCorpseRegistry.Custody.UNKNOWN;
        Inventory inventory;
        if (row.carrier != null) {
            Entity entity = level.getEntity(row.carrier);
            if (entity == null) entity = loadedEntities.getOrDefault(level.dimension(), Map.of()).get(row.carrier);
            if (entity == null || entity.isRemoved()) {
                return level.areEntitiesLoaded(ChunkPos.asLong(row.location.pos))
                        ? D4CCorpseRegistry.Custody.ABSENT : D4CCorpseRegistry.Custody.UNKNOWN;
            }
            if (!matches(row, entity.getPersistentData())) return D4CCorpseRegistry.Custody.ABSENT;
            inventory = mobileInventory(entity);
        } else {
            LevelChunk chunk = loadedChunk(level, row.location.pos);
            if (chunk == null) return D4CCorpseRegistry.Custody.UNKNOWN;
            BlockEntity entity = chunk.getBlockEntity(row.location.pos);
            if (!isStorageBlock(entity) || !matches(row, entity.getPersistentData())) return D4CCorpseRegistry.Custody.ABSENT;
            inventory = blockInventory(entity);
        }
        if (inventory != null) {
            for (int slot = inventory.firstSlot; slot < inventory.container.getContainerSize(); slot++) {
                ItemStack stack = inventory.container.getItem(slot);
                if (stack != seen && token.equals(stack.get(D4CSaintCorpse.TOKEN.get()))) return D4CCorpseRegistry.Custody.HELD;
            }
        }
        return D4CCorpseRegistry.Custody.ABSENT;
    }

    boolean holdsCraftInput(ServerLevel level, BlockPos pos, @Nullable UUID holder, ItemStack ingredient) {
        Storage row = byId.get(holder);
        if (row == null || row.inTransit || !row.location.equals(Location.at(level, pos))
                || !(loadedBlock(level, pos) instanceof CrafterBlockEntity crafter)
                || !matches(row, crafter.getPersistentData())) return false;
        UUID token = ingredient.get(D4CSaintCorpse.TOKEN.get());
        boolean found = false;
        for (int slot = 0; slot < crafter.getContainerSize(); slot++) {
            ItemStack stack = crafter.getItem(slot);
            if (!token.equals(stack.get(D4CSaintCorpse.TOKEN.get())) || !registry.activeStack(stack)) continue;
            if (found || stack != ingredient) return false;
            found = true;
        }
        return found;
    }

    private boolean confirms(ServerLevel level, BlockPos at, UUID container, UUID token, boolean replacement) {
        Storage row = byId.get(container);
        if (row == null || row.inTransit || !row.location.dimension.equals(level.dimension())
                || replacement && !row.placedByPlayer) {
            return false;
        }
        Integer slot = row.slots.get(token);
        if (slot == null) {
            return false;
        }
        if (row.carrier != null) {
            Entity entity = level.getEntity(row.carrier);
            if (entity == null) {
                entity = loadedEntities.getOrDefault(level.dimension(), Map.of()).get(row.carrier);
            }
            if (entity == null || entity.isRemoved()) {
                return !level.areEntitiesLoaded(ChunkPos.asLong(row.location.pos));
            }
            Inventory inventory = mobileInventory(entity);
            return matches(row, entity.getPersistentData()) && hasToken(row, inventory, slot, token, replacement);
        }
        if (!row.location.pos.equals(at)) {
            return false;
        }
        LevelChunk chunk = loadedChunk(level, at);
        if (chunk == null) {
            return true;
        }
        BlockEntity entity = chunk.getBlockEntity(at);
        return isStorageBlock(entity) && matches(row, entity.getPersistentData())
                && hasToken(row, blockInventory(entity), slot, token, replacement);
    }

    private boolean hasToken(Storage row, @Nullable Inventory inventory, int slot, UUID token, boolean replacement) {
        if (inventory == null || slot < inventory.firstSlot || slot >= inventory.container.getContainerSize()) {
            return false;
        }
        ItemStack raw = inventory.container.getItem(slot);
        return (!replacement || !raw.has(D4CSaintCorpse.SEALED_STAND.get()))
                && registry.matchesStorageStamp(token, row.id, raw);
    }

    private void queue(ServerLevel level, BlockPos pos) {
        dirtyBlocks.computeIfAbsent(level.dimension(), ignored -> new HashSet<>()).add(pos.immutable());
    }

    private Set<BlockPos> positions(ServerLevel level, LevelChunk chunk) {
        Set<BlockPos> result = new HashSet<>(chunk.getBlockEntities().keySet());
        result.addAll(indexedBlocks.getOrDefault(level.dimension(), Map.of())
                .getOrDefault(chunk.getPos().toLong(), Set.of()));
        return result;
    }

    private void acceptPlacements(ServerLevel level, @Nullable LevelChunk unloading) {
        List<Placement> pending = placements.remove(level.dimension());
        if (pending == null) {
            return;
        }
        for (Placement placement : pending) {
            BlockEntity entity = placement.entity;
            BlockPos pos = entity.getBlockPos();
            LevelChunk chunk = unloading != null && unloading.getPos().toLong() == ChunkPos.asLong(pos)
                    ? unloading : loadedChunk(level, pos);
            if (!placement.event.isCanceled() && chunk != null && chunk.getBlockEntity(pos) == entity) {
                registerBlock(level, chunk, entity, true);
                queue(level, pos);
            }
        }
    }

    void scanLevel(ServerLevel level) {
        acceptPlacements(level, null);
        List<Join> pending = joining.remove(level.dimension());
        if (pending != null) {
            for (Join join : pending) {
                Entity entity = join.entity;
                if (!join.event.isCanceled() && entity.isAddedToLevel() && !entity.isRemoved()) {
                    loadedEntities.computeIfAbsent(level.dimension(), ignored -> new HashMap<>()).put(entity.getUUID(), entity);
                }
            }
        }
        if (!waitingBlocks.isEmpty() && level.getGameTime() % D4CCorpseEvents.SCAN_INTERVAL_TICKS == 0) {
            Set<BlockPos> waiting = waitingBlocks.remove(level.dimension());
            if (waiting != null) waiting.forEach(pos -> queue(level, pos));
        }
        Set<BlockPos> changed = dirtyBlocks.remove(level.dimension());
        if (changed != null) {
            for (BlockPos pos : changed) {
                LevelChunk chunk = loadedChunk(level, pos);
                if (chunk != null) {
                    scanBlock(level, chunk, pos);
                }
            }
        }
        Map<UUID, Entity> entities = loadedEntities.get(level.dimension());
        if (entities != null) {
            for (Entity entity : List.copyOf(entities.values())) {
                if (!entity.isRemoved()) {
                    scanMobile(level, entity);
                } else {
                    entities.remove(entity.getUUID(), entity);
                }
            }
        }
    }

    private void scanBlock(ServerLevel level, LevelChunk chunk, BlockPos pos) {
        BlockEntity entity = chunk.getBlockEntity(pos);
        Storage row = blocks.get(Location.at(level, pos));
        if (!isStorageBlock(entity)) {
            forget(row);
            return;
        }
        if (row != null && !matches(row, entity.getPersistentData())) {
            forget(row);
            row = null;
        }
        Inventory inventory = blockInventory(entity);
        if (row == null && hasCorpse(inventory)) {
            row = registerBlock(level, chunk, entity, false);
        }
        if (row == null) {
            return;
        }
        Map<UUID, Runnable> contents = scan(level, row, inventory);
        BlockEntity neighbor = doubleChestNeighbor(level, entity);
        if (row.placedByPlayer && !contents.isEmpty()) {
            if (neighbor != null) {
                Storage other = blocks.get(Location.at(level, neighbor.getBlockPos()));
                if (other != null && other.placedByPlayer && matches(other, neighbor.getPersistentData())) {
                    scan(level, other, blockInventory(neighbor)).forEach(contents::putIfAbsent);
                }
            }
            registry.reconcileStorage(row.id, contents);
        }
    }

    private void scanMobile(ServerLevel level, Entity entity) {
        Storage row = mobile.get(entity.getUUID());
        if (row != null && !row.inTransit && !row.location.dimension.equals(level.dimension())) {
            return;
        }
        if (row != null && !matches(row, entity.getPersistentData())) {
            forget(row);
            row = null;
        }
        Inventory inventory = mobileInventory(entity);
        if (row == null && hasCorpse(inventory)) {
            row = registerMobile(level, entity, false);
        }
        if (row == null) {
            return;
        }
        Location current = Location.at(level, entity.blockPosition());
        boolean arrived = row.inTransit;
        if (arrived || !row.location.equals(current)) {
            row.inTransit = false;
            row.location = current;
            if (arrived || !row.slots.isEmpty()) {
                registry.setDirty();
            }
        }
        Map<UUID, Runnable> contents = scan(level, row, inventory);
        if (row.placedByPlayer && !contents.isEmpty()) {
            registry.reconcileStorage(row.id, contents);
        }
    }

    private Map<UUID, Runnable> scan(ServerLevel level, Storage row, @Nullable Inventory inventory) {
        Map<UUID, Integer> observed = new HashMap<>();
        Map<UUID, Runnable> removals = new HashMap<>();
        if (!D4CCorpseRegistry.enforced(level.getServer())) {
            return removals;
        }
        Map<UUID, ItemStack> conflictingSeals = new HashMap<>();
        if (inventory != null) {
            Container container = inventory.container;
            // Resolve recalled wrappers before collecting evidence, even for newly filled earlier slots.
            if (registry.hasSpringChanges()) {
                for (int slot = inventory.firstSlot; slot < container.getContainerSize(); slot++) {
                    ItemStack raw = container.getItem(slot);
                    if (registry.recalled(raw) && registry.settleReceipt(raw, D4CCorpseRegistry.HolderKind.CONTAINER,
                            row.id, null, level, row.location.pos, container, inventory.firstSlot)) {
                        container.setItem(slot, ItemStack.EMPTY);
                        container.setChanged();
                    }
                }
            }
            for (int slot = inventory.firstSlot; slot < container.getContainerSize(); slot++) {
                ItemStack stack = container.getItem(slot);
                if (!D4CSaintCorpse.isCorpse(stack)) {
                    continue;
                }
                UUID oldToken = stack.get(D4CSaintCorpse.TOKEN.get());
                if (registry.recalled(stack)) continue;
                Integer oldSlot = row.slots.get(oldToken);
                boolean duplicate = observed.containsKey(oldToken) || (oldSlot != null && oldSlot != slot
                        && hasToken(row, inventory, oldSlot, oldToken, false));
                if (duplicate) {
                    if (D4CSaintCorpse.isEye(stack.getItem()) && stack.has(D4CSaintCorpse.SEALED_STAND.get())) {
                        conflictingSeals.put(oldToken, stack.copy());
                    }
                    container.setItem(slot, D4CCorpseEvents.replicaOf(stack));
                    continue;
                }
                // A dislodged part is already registered to this carrier. Observing its pack
                // must not advance the version and invalidate the undo receipt.
                var held = registry.instance(stack.getItem(), oldToken);
                if (row.carrier != null && held != null && held.holderKind() == D4CCorpseRegistry.HolderKind.NPC
                        && row.carrier.equals(held.holder()) && registry.activeStack(stack)) {
                    observed.put(oldToken, slot);
                    continue;
                }
                ItemStack before = stack.copy();
                ItemStack accepted = registry.sightInStorage(stack, level, row.location.pos, row.id, row.placedByPlayer);
                if (accepted != stack && D4CSaintCorpse.isEye(before.getItem())
                        && before.has(D4CSaintCorpse.SEALED_STAND.get()) && oldToken != null) {
                    conflictingSeals.put(oldToken, before);
                }
                boolean changed = accepted != stack || !ItemStack.matches(before, accepted);
                if (changed) {
                    container.setItem(slot, accepted);
                }
                ItemStack raw = container.getItem(slot);
                // A carrier is scanned every tick anyway.
                if (row.carrier == null && registry.placeIsSilent(raw, level.getServer())) {
                    waitingBlocks.computeIfAbsent(level.dimension(), ignored -> new HashSet<>()).add(row.location.pos);
                }
                UUID token = raw.get(D4CSaintCorpse.TOKEN.get());
                if (token != null && registry.matchesStorageStamp(token, row.id, raw)) {
                    if (observed.putIfAbsent(token, slot) == null) {
                        int scannedSlot = slot;
                        ItemStack stamped = raw.copy();
                        removals.put(token, () -> {
                            if (ItemStack.matches(container.getItem(scannedSlot), stamped)) {
                                container.setItem(scannedSlot, ItemStack.EMPTY);
                            }
                            if (row.slots.remove(token, scannedSlot)) {
                                registry.setDirty();
                            }
                        });
                    }
                }
            }
        }
        conflictingSeals.forEach((token, eye) -> {
            registry.noteConflictingSeal(eye);
            observed.remove(token);
            removals.remove(token);
        });
        replaceSlots(row, observed);
        registry.storageScanned(row.id, observed.keySet());
        return removals;
    }

    private void replaceSlots(Storage row, Map<UUID, Integer> slots) {
        if (!row.slots.equals(slots)) {
            row.slots.clear();
            row.slots.putAll(slots);
            registry.setDirty();
        }
    }

    private Storage registerBlock(ServerLevel level, LevelChunk chunk, BlockEntity entity, boolean placedByPlayer) {
        Location location = Location.at(level, entity.getBlockPos());
        forget(blocks.get(location));
        Storage row = new Storage(UUID.randomUUID(), placedByPlayer, null, location);
        byId.put(row.id, row);
        putBlock(row);
        entity.getPersistentData().putUUID(MARKER, row.id);
        chunk.setUnsaved(true);
        registry.setDirty();
        return row;
    }

    private Storage registerMobile(ServerLevel level, Entity entity, boolean placedByPlayer) {
        forget(mobile.get(entity.getUUID()));
        Storage row = new Storage(UUID.randomUUID(), placedByPlayer, entity.getUUID(), Location.at(level, entity.blockPosition()));
        byId.put(row.id, row);
        mobile.put(entity.getUUID(), row);
        entity.getPersistentData().putUUID(MARKER, row.id);
        if (entity.isAddedToLevel()) {
            loadedEntities.computeIfAbsent(level.dimension(), ignored -> new HashMap<>()).put(entity.getUUID(), entity);
        }
        registry.setDirty();
        return row;
    }

    private void discardMobile(Entity entity) {
        Storage row = mobile.get(entity.getUUID());
        if (row != null && matches(row, entity.getPersistentData())) {
            forget(row);
            entity.getPersistentData().remove(MARKER);
        }
    }

    private void forget(@Nullable Storage row) {
        if (row == null) {
            return;
        }
        dropRow(row);
        registry.storageScanned(row.id, Set.of());
        registry.setDirty();
    }

    private void putBlock(Storage row) {
        Location location = row.location;
        blocks.put(location, row);
        indexedBlocks.computeIfAbsent(location.dimension, ignored -> new HashMap<>())
                .computeIfAbsent(ChunkPos.asLong(location.pos), ignored -> new HashSet<>()).add(location.pos);
    }

    private static boolean matches(Storage row, CompoundTag marker) {
        return marker.hasUUID(MARKER) && row.id.equals(marker.getUUID(MARKER));
    }

    private static boolean isStorageBlock(@Nullable BlockEntity entity) {
        return entity instanceof Container && !entity.isRemoved() && !entity.getBlockState().is(Blocks.ENDER_CHEST);
    }

    private static boolean isPackAnimal(Entity entity) {
        return entity instanceof Donkey || entity instanceof Mule;
    }

    static boolean isStorageCarrier(Entity entity) {
        return entity instanceof Container || isPackAnimal(entity);
    }

    @Nullable
    private static Inventory blockInventory(BlockEntity entity) {
        // Reading a randomizable inventory with an unopened loot table would itself generate loot.
        if (entity instanceof RandomizableContainer loot && loot.getLootTable() != null) {
            return null;
        }
        return new Inventory((Container) entity, 0);
    }

    @Nullable
    private static Inventory mobileInventory(Entity entity) {
        if (entity instanceof ContainerEntity loot && loot.getLootTable() != null) {
            return null;
        }
        if (entity instanceof AbstractChestedHorse horse && isPackAnimal(horse)) {
            return horse.hasChest() ? new Inventory(horse.getInventory(), 1) : null;
        }
        return entity instanceof Container container ? new Inventory(container, 0) : null;
    }

    private static boolean hasCorpse(@Nullable Inventory inventory) {
        if (inventory != null) {
            for (int slot = inventory.firstSlot; slot < inventory.container.getContainerSize(); slot++) {
                if (D4CSaintCorpse.isCorpse(inventory.container.getItem(slot))) {
                    return true;
                }
            }
        }
        return false;
    }

    @Nullable
    private static LevelChunk loadedChunk(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
    }

    @Nullable
    private static BlockEntity loadedBlock(ServerLevel level, BlockPos pos) {
        LevelChunk chunk = loadedChunk(level, pos);
        return chunk == null ? null : chunk.getBlockEntity(pos);
    }

    @Nullable
    private static BlockEntity doubleChestNeighbor(ServerLevel level, BlockEntity entity) {
        BlockState state = entity.getBlockState();
        if (!(entity instanceof ChestBlockEntity) || !(state.getBlock() instanceof ChestBlock)
                || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) {
            return null;
        }
        BlockPos neighborPos = entity.getBlockPos().relative(ChestBlock.getConnectedDirection(state));
        BlockEntity other = loadedBlock(level, neighborPos);
        if (!(other instanceof ChestBlockEntity) || other.isRemoved()) {
            return null;
        }
        BlockState otherState = other.getBlockState();
        return otherState.getBlock() == state.getBlock() && otherState.getValue(ChestBlock.FACING) == state.getValue(ChestBlock.FACING)
                && otherState.getValue(ChestBlock.TYPE) == state.getValue(ChestBlock.TYPE).getOpposite()
                && neighborPos.relative(ChestBlock.getConnectedDirection(otherState)).equals(entity.getBlockPos()) ? other : null;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag rows = new ListTag();
        for (Storage row : byId.values()) {
            CompoundTag result = new CompoundTag();
            result.putUUID("id", row.id);
            result.putBoolean("placed", row.placedByPlayer);
            result.putString("dimension", row.location.dimension.location().toString());
            result.putLong("pos", row.location.pos.asLong());
            if (row.carrier != null) {
                result.putUUID("carrier", row.carrier);
                result.putBoolean("transit", row.inTransit);
            }
            ListTag slots = new ListTag();
            row.slots.forEach((token, slot) -> {
                CompoundTag observed = new CompoundTag();
                observed.putUUID("token", token);
                observed.putInt("slot", slot);
                slots.add(observed);
            });
            result.put("slots", slots);
            rows.add(result);
        }
        tag.put("containers", rows);
        return tag;
    }

    void load(CompoundTag tag) {
        clear();
        Set<UUID> ids = new HashSet<>();
        Set<Object> locations = new HashSet<>();
        ListTag rows = tag.getList("containers", Tag.TAG_COMPOUND);
        for (int i = 0; i < rows.size(); i++) {
            CompoundTag saved = rows.getCompound(i);
            ResourceLocation dimension = ResourceLocation.tryParse(saved.getString("dimension"));
            if (!saved.hasUUID("id") || dimension == null || !saved.contains("pos", Tag.TAG_LONG)) {
                continue;
            }
            UUID id = saved.getUUID("id");
            UUID carrier = saved.hasUUID("carrier") ? saved.getUUID("carrier") : null;
            Location location = new Location(ResourceKey.create(Registries.DIMENSION, dimension), BlockPos.of(saved.getLong("pos")));
            Storage row = new Storage(id, saved.getBoolean("placed"), carrier, location);
            Object key = carrier != null ? carrier : location;
            boolean freshId = ids.add(id);
            boolean freshLocation = locations.add(key);
            if (!freshId || !freshLocation) {
                dropRow(byId.get(id));
                dropRow(carrier != null ? mobile.get(carrier) : blocks.get(location));
                continue;
            }
            row.inTransit = saved.getBoolean("transit");
            ListTag slots = saved.getList("slots", Tag.TAG_COMPOUND);
            for (int j = 0; j < slots.size(); j++) {
                CompoundTag observed = slots.getCompound(j);
                if (observed.hasUUID("token") && observed.contains("slot", Tag.TAG_INT) && observed.getInt("slot") >= 0) {
                    row.slots.put(observed.getUUID("token"), observed.getInt("slot"));
                }
            }
            byId.put(id, row);
            if (carrier == null) {
                putBlock(row);
            } else {
                mobile.put(carrier, row);
            }
        }
    }

    private void dropRow(@Nullable Storage row) {
        if (row != null) {
            byId.remove(row.id);
            if (row.carrier == null) {
                blocks.remove(row.location);
                Map<Long, Set<BlockPos>> chunks = indexedBlocks.get(row.location.dimension);
                long chunk = ChunkPos.asLong(row.location.pos);
                Set<BlockPos> positions = chunks.get(chunk);
                positions.remove(row.location.pos);
                if (positions.isEmpty()) {
                    chunks.remove(chunk);
                }
            } else {
                mobile.remove(row.carrier);
            }
        }
    }

    void clear() {
        byId.clear();
        blocks.clear();
        indexedBlocks.clear();
        mobile.clear();
        loadedEntities.clear();
        joining.clear();
        dirtyBlocks.clear();
        waitingBlocks.clear();
        placements.clear();
    }
}
