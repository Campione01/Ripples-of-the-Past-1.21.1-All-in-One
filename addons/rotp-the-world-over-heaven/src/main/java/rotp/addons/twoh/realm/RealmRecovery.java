package rotp.addons.twoh.realm;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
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
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Factory<RealmRecovery> FACTORY = new Factory<>(RealmRecovery::new, RealmRecovery::load);
    private static final Codec<List<Arena>> ARENAS_CODEC = Arena.CODEC.listOf();
    private static final Codec<Map<UUID, ParticipantReturn>> RETURNS_CODEC =
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, ParticipantReturn.CODEC);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final Supplier<AttachmentType<Optional<ParticipantReturn>>> REALM_RETURN =
            ATTACHMENTS.register("realm_return", () -> AttachmentType.<Optional<ParticipantReturn>>builder(Optional::empty)
                    .serialize(ParticipantReturn.CODEC.optionalFieldOf("return").codec(), Optional::isPresent)
                    .copyOnDeath().build());

    public record ReturnPoint(ResourceKey<Level> dimension, Vec3 position, float yaw, float pitch) {
        private static final Codec<ReturnPoint> CODEC = RecordCodecBuilder.create(instance -> instance.group(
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

    private final Map<UUID, Arena> arenas = new LinkedHashMap<>();
    private final Map<UUID, ParticipantReturn> nonPlayerReturns = new LinkedHashMap<>();
    private long nextArenaSlot;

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

    public void saveArena(Arena arena) {
        if (!arena.equals(arenas.put(arena.id(), arena))) {
            setDirty();
        }
    }

    /** Pending return points can still be needed when an entity loads after arena cleanup. */
    public void removeArena(UUID sessionId) {
        if (arenas.remove(sessionId) != null) {
            setDirty();
        }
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
        return attachedReturn(entity).filter(entry -> entry.sessionId().equals(sessionId))
                .or(() -> Optional.ofNullable(nonPlayerReturns.get(entity.getUUID()))
                        .filter(entry -> entry.sessionId().equals(sessionId)))
                .map(ParticipantReturn::point);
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
        data.nextArenaSlot = Math.max(0, tag.getLong("next_arena_slot"));
        ARENAS_CODEC.parse(NbtOps.INSTANCE, tag.getList("arenas", Tag.TAG_COMPOUND))
                .resultOrPartial(LOGGER::warn)
                .ifPresent(rows -> rows.forEach(arena -> data.arenas.putIfAbsent(arena.id(), arena)));
        RETURNS_CODEC.parse(NbtOps.INSTANCE, tag.getCompound("returns"))
                .resultOrPartial(LOGGER::warn)
                .ifPresent(data.nonPlayerReturns::putAll);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong("next_arena_slot", nextArenaSlot);
        tag.put("arenas", ARENAS_CODEC.encodeStart(NbtOps.INSTANCE, arenas()).getOrThrow());
        tag.put("returns", RETURNS_CODEC.encodeStart(NbtOps.INSTANCE, nonPlayerReturns).getOrThrow());
        return tag;
    }
}
