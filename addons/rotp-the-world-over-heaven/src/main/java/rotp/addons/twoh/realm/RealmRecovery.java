package rotp.addons.twoh.realm;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/** Return points and arena locations for recovery on the server thread. */
public final class RealmRecovery extends SavedData {
    public static final String DATA_NAME = "rotp_twoh_realm_sessions";
    private static final String NEXT_ARENA_SLOT = "next_arena_slot";
    private static final String ARENAS = "arenas";
    /** Only there when it is so. */
    private static final String GROUND_KEPT = "ground_kept";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Factory<RealmRecovery> FACTORY = new Factory<>(RealmRecovery::new, RealmRecovery::load);
    private static final Codec<List<Arena>> ARENAS_CODEC = Arena.CODEC.listOf();
    private static final Codec<Map<UUID, ParticipantReturn>> RETURNS_CODEC =
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, ParticipantReturn.CODEC);
    private static final Codec<Map<UUID, List<SetBlock>>> SET_BLOCKS_CODEC =
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, SetBlock.CODEC.listOf());
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final Supplier<AttachmentType<Optional<ParticipantReturn>>> REALM_RETURN =
            ATTACHMENTS.register("realm_return", () -> AttachmentType.<Optional<ParticipantReturn>>builder(Optional::empty)
                    .serialize(ParticipantReturn.CODEC.optionalFieldOf("return").codec(), Optional::isPresent)
                    .copyOnDeath().build());
    private static final Supplier<AttachmentType<Optional<FallingSetBlock>>> FALLING_SET_BLOCK =
            ATTACHMENTS.register("realm_set_block", () -> AttachmentType.<Optional<FallingSetBlock>>builder(Optional::empty)
                    .serialize(FallingSetBlock.CODEC.optionalFieldOf("set").codec(), Optional::isPresent).build());

    public record ReturnPoint(ResourceKey<Level> dimension, Vec3 position, float yaw, float pitch) {
        public static final Codec<ReturnPoint> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(ReturnPoint::dimension),
                Vec3.CODEC.fieldOf("position").forGetter(ReturnPoint::position),
                Codec.FLOAT.fieldOf("yaw").forGetter(ReturnPoint::yaw),
                Codec.FLOAT.fieldOf("pitch").forGetter(ReturnPoint::pitch)
        ).apply(instance, ReturnPoint::new));

        public static ReturnPoint of(Entity entity) {
            return new ReturnPoint(entity.level().dimension(), entity.position(), entity.getYRot(), entity.getXRot());
        }
    }

    public record Arena(UUID id, UUID caster, Vec3 centre, double radius, ReturnPoint casterReturn,
            Optional<RealmRealityCopy.Shape> realityCopy) {
        private static final Codec<Arena> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Arena::id),
                UUIDUtil.CODEC.fieldOf("caster").forGetter(Arena::caster),
                Vec3.CODEC.fieldOf("centre").forGetter(Arena::centre),
                Codec.DOUBLE.fieldOf("radius").forGetter(Arena::radius),
                ReturnPoint.CODEC.fieldOf("caster_return").forGetter(Arena::casterReturn),
                RealmRealityCopy.Shape.CODEC.optionalFieldOf("reality_copy").forGetter(Arena::realityCopy)
        ).apply(instance, Arena::new));

        public Arena(UUID id, UUID caster, Vec3 centre, double radius, ReturnPoint casterReturn) {
            this(id, caster, centre, radius, casterReturn, Optional.empty());
        }
    }

    public record ParticipantReturn(UUID sessionId, ReturnPoint point) {
        private static final Codec<ParticipantReturn> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("session").forGetter(ParticipantReturn::sessionId),
                ReturnPoint.CODEC.fieldOf("point").forGetter(ParticipantReturn::point)
        ).apply(instance, ParticipantReturn::new));
    }

    /**
     * A block that somebody has brought into an arena and set there.
     *
     * @param from what was taken from his stacks for it, without what the block has taken into itself. Several when more went into the
     *             same cell
     */
    public record SetBlock(BlockPos cell, UUID setter, List<ItemStack> from) {
        private static final Codec<SetBlock> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("cell").forGetter(SetBlock::cell),
                UUIDUtil.CODEC.fieldOf("setter").forGetter(SetBlock::setter),
                ItemStack.CODEC.listOf().fieldOf("from").forGetter(SetBlock::from)
        ).apply(instance, SetBlock::new));
    }

    /** On the body of a set block as long as it falls. */
    private record FallingSetBlock(UUID arena, SetBlock block) {
        private static final Codec<FallingSetBlock> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("arena").forGetter(FallingSetBlock::arena),
                SetBlock.CODEC.fieldOf("block").forGetter(FallingSetBlock::block)
        ).apply(instance, FallingSetBlock::new));
    }

    private final Map<UUID, Arena> arenas = new LinkedHashMap<>();
    private final Map<UUID, ParticipantReturn> nonPlayerReturns = new LinkedHashMap<>();
    /** By arena and cell. */
    private final Map<UUID, Map<BlockPos, SetBlock>> setBlocks = new HashMap<>();
    private long nextArenaSlot;
    private boolean groundKept;

    private RealmRecovery() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    public static RealmRecovery get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public List<Arena> arenas() {
        return List.copyOf(arenas.values());
    }

    long nextArenaSlot() {
        return nextArenaSlot;
    }

    public long allocateArenaSlot() {
        long slot = nextArenaSlot;
        nextArenaSlot = Math.incrementExact(nextArenaSlot);
        setDirty();
        return slot;
    }

    /** From now on no ground leaves this save: something that has not come out can still lie in an arena without a row. */
    void keepGround() {
        if (groundKept) return;
        groundKept = true;
        setDirty();
    }

    public void saveArena(Arena arena) {
        if (!arena.equals(arenas.put(arena.id(), arena))) {
            setDirty();
        }
    }

    /** Pending return points can still be needed when an entity loads after arena cleanup. */
    public void removeArena(UUID sessionId) {
        setBlocks.remove(sessionId);
        if (arenas.remove(sessionId) != null) {
            setDirty();
        }
    }

    public List<SetBlock> setBlocks(UUID arena) {
        return List.copyOf(setBlocks.getOrDefault(arena, Map.of()).values());
    }

    void putSetBlock(UUID arena, SetBlock block) {
        setBlocks.computeIfAbsent(arena, ignored -> new LinkedHashMap<>()).put(block.cell(), block);
        setDirty();
    }

    /** What is known of the block that was set here, which is forgotten with that; null when nobody has set one. */
    @Nullable
    SetBlock takeSetBlock(UUID arena, BlockPos cell) {
        var block = setBlocks.getOrDefault(arena, Map.of()).get(cell);
        if (block == null) return null;
        setBlocks.get(arena).remove(cell);
        setDirty();
        return block;
    }

    /** The block that was set here falls as this body, which has from now on what is known of it. */
    void letFall(UUID arena, BlockPos cell, Entity body) {
        var block = takeSetBlock(arena, cell);
        if (block != null) body.setData(FALLING_SET_BLOCK, Optional.of(new FallingSetBlock(arena, block)));
    }

    /** What is known of the block that falls as this body, which is forgotten with that; null when it was not set in this arena. */
    @Nullable
    SetBlock takeFalling(UUID arena, Entity body) {
        var falling = body.getExistingData(FALLING_SET_BLOCK).flatMap(value -> value).orElse(null);
        if (falling == null || !falling.arena().equals(arena)) return null;
        body.removeData(FALLING_SET_BLOCK);
        return falling.block();
    }

    /** All that were set in this arena and stand, which are forgotten with that. */
    List<SetBlock> takeSetBlocks(UUID arena) {
        var blocks = setBlocks(arena);
        if (setBlocks.remove(arena) != null) setDirty();
        return blocks;
    }

    public void setReturn(Entity entity, UUID sessionId, ReturnPoint point) {
        ParticipantReturn entry = new ParticipantReturn(sessionId, point);
        entity.setData(REALM_RETURN, Optional.of(entry));
        if (!(entity instanceof Player) && !entry.equals(nonPlayerReturns.put(entity.getUUID(), entry))) {
            setDirty();
        }
    }

    public Optional<ParticipantReturn> returnFor(Entity entity) {
        return attachedReturn(entity).or(() -> Optional.ofNullable(nonPlayerReturns.get(entity.getUUID())));
    }

    public Optional<ReturnPoint> returnFor(Entity entity, UUID sessionId) {
        return attachedReturn(entity).filter(entry -> entry.sessionId().equals(sessionId)).map(ParticipantReturn::point)
                .or(() -> returnFor(entity.getUUID(), sessionId));
    }

    /** The same for a being that is in no world now; always empty for a player. */
    Optional<ReturnPoint> returnFor(UUID entityId, UUID sessionId) {
        return returnFor(entityId).filter(entry -> entry.sessionId().equals(sessionId)).map(ParticipantReturn::point);
    }

    Optional<ParticipantReturn> returnFor(UUID entityId) {
        return Optional.ofNullable(nonPlayerReturns.get(entityId));
    }

    public void clearReturn(Entity entity, UUID sessionId) {
        if (attachedReturn(entity).filter(entry -> entry.sessionId().equals(sessionId)).isPresent()) {
            entity.removeData(REALM_RETURN);
        }
        clearReturn(entity.getUUID(), sessionId);
    }

    public void clearReturn(UUID entityId, UUID sessionId) {
        ParticipantReturn entry = nonPlayerReturns.get(entityId);
        if (entry != null && entry.sessionId().equals(sessionId)) {
            nonPlayerReturns.remove(entityId);
            setDirty();
        }
    }

    private static Optional<ParticipantReturn> attachedReturn(Entity entity) {
        return entity.getExistingData(REALM_RETURN).flatMap(value -> value);
    }

    public static RealmRecovery load(CompoundTag tag, HolderLookup.Provider registries) {
        RealmRecovery data = new RealmRecovery();
        data.nextArenaSlot = Math.max(0, tag.getLong(NEXT_ARENA_SLOT));
        var arenas = arenas(tag);
        // The next save is without the row that cannot be read.
        if (tag.contains(GROUND_KEPT) || arenas.isError()) data.keepGround();
        arenas.resultOrPartial(LOGGER::warn)
                .ifPresent(rows -> rows.forEach(arena -> data.arenas.putIfAbsent(arena.id(), arena)));
        RETURNS_CODEC.parse(NbtOps.INSTANCE, tag.getCompound("returns"))
                .resultOrPartial(LOGGER::warn)
                .ifPresent(data.nonPlayerReturns::putAll);
        SET_BLOCKS_CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.getCompound("set_blocks"))
                .resultOrPartial(LOGGER::warn)
                .ifPresent(rows -> rows.forEach((arena, blocks) -> {
                    var there = data.setBlocks.computeIfAbsent(arena, ignored -> new LinkedHashMap<>());
                    // The item of another mod can be unknown by now.
                    blocks.stream().filter(block -> !block.from().isEmpty()).forEach(block -> there.put(block.cell(), block));
                }));
        return data;
    }

    /** An error when not every arena can be read, with those that can. */
    private static DataResult<List<Arena>> arenas(CompoundTag tag) {
        return tag.contains(NEXT_ARENA_SLOT, Tag.TAG_LONG) && tag.contains(ARENAS, Tag.TAG_LIST)
                ? ARENAS_CODEC.parse(NbtOps.INSTANCE, tag.get(ARENAS)) : DataResult.error(() -> "No arenas in the saved file");
    }

    /**
     * What a saved file says of the places of the Dark Dimension.
     *
     * @param nextSlot no place from this one on has been used, as far as the file knows; after a crash this one can have been
     * @param arenas   those whose ground is still needed
     */
    record SavedPlaces(long nextSlot, List<Arena> arenas) {}

    /**
     * Reads the file as it lies on the disk, while no level is open. {@link #load} goes on without an arena it cannot read; here that
     * one would count as closed, so nothing is told at all.
     *
     * @return empty when the ground of all arenas has to stay, see {@link #keepGround}
     * @throws IOException when the file cannot be read, or not every arena in it
     */
    static Optional<SavedPlaces> placesOnDisk(Path file) throws IOException {
        CompoundTag data = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getCompound("data");
        if (data.contains(GROUND_KEPT)) return Optional.empty();
        return Optional.of(new SavedPlaces(data.getLong(NEXT_ARENA_SLOT), arenas(data).getOrThrow(IOException::new)));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong(NEXT_ARENA_SLOT, nextArenaSlot);
        tag.put(ARENAS, ARENAS_CODEC.encodeStart(NbtOps.INSTANCE, arenas()).getOrThrow());
        if (groundKept) tag.putBoolean(GROUND_KEPT, true);
        tag.put("returns", RETURNS_CODEC.encodeStart(NbtOps.INSTANCE, nonPlayerReturns).getOrThrow());
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        var blocks = new CompoundTag();
        setBlocks.forEach((arena, there) -> {
            var rows = new ListTag();
            // One by one: an item that cannot be saved takes no other with it.
            there.values().forEach(block -> SetBlock.CODEC.encodeStart(ops, block).resultOrPartial(LOGGER::warn).ifPresent(rows::add));
            blocks.put(arena.toString(), rows);
        });
        tag.put("set_blocks", blocks);
        return tag;
    }
}
