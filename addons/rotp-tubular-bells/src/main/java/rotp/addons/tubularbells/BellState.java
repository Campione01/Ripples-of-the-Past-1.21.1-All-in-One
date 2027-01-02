package rotp.addons.tubularbells;

import java.util.HashMap;
import java.util.Collection;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.api.history.BodyTraces;
import rotp.core.subsystems.history.items.ItemWatcher;


@EventBusSubscriber(modid = TubularBellsAddon.MOD_ID)
public final class BellState implements INBTSerializable<CompoundTag>, BodyTraces {
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TubularBellsAddon.MOD_ID);
    private static final Supplier<AttachmentType<BellState>> STATE =
            TYPES.register("bell_state", () -> AttachmentType.serializable(BellState::new).build());

    private static final Supplier<AttachmentType<Flocks>> FLOCKS =
            TYPES.register("flocks", () -> AttachmentType.serializable(Flocks::new).build());
    private final Map<UUID, UUID> legacyBatches = new HashMap<>();

    record Reservation(BalloonForm form, UUID batch) {}

    // A balloon and its owner may be saved, unloaded or destroyed independently.
    private static final class Flocks implements INBTSerializable<CompoundTag> {
        final Map<UUID, Map<UUID, Reservation>> byOwner = new HashMap<>();

        @Override
        public CompoundTag serializeNBT(HolderLookup.Provider provider) {
            CompoundTag tag = new CompoundTag();
            ListTag entries = new ListTag();
            byOwner.forEach((owner, flock) -> flock.forEach((id, slot) -> {
                var entry = new CompoundTag();
                entry.putUUID("Owner", owner);
                entry.putUUID("Balloon", id);
                entry.putString("Form", slot.form.name());
                if (slot.batch != null) entry.putUUID("Batch", slot.batch);
                entries.add(entry);
            }));
            tag.put("Flocks", entries);
            return tag;
        }

        @Override
        public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
            byOwner.clear();
            for (Tag value : tag.getList("Flocks", Tag.TAG_COMPOUND)) {
                CompoundTag entry = (CompoundTag) value;
                if (!entry.hasUUID("Owner") || !entry.hasUUID("Balloon")) continue;
                for (BalloonForm form : BalloonForm.values()) {
                    if (form != BalloonForm.CUSHION && form.name().equals(entry.getString("Form"))) {
                        byOwner.computeIfAbsent(entry.getUUID("Owner"), ignored -> new HashMap<>())
                                .put(entry.getUUID("Balloon"), new Reservation(form,
                                        entry.hasUUID("Batch") ? entry.getUUID("Batch") : null));
                        break;
                    }
                }
            }
        }
    }

    private static Flocks flocks(ServerLevel level) {
        return level.getServer().overworld().getData(FLOCKS);
    }

    static Collection<Reservation> reserved(LivingEntity user) {
        return flocks((ServerLevel) user.level()).byOwner.getOrDefault(user.getUUID(), Map.of()).values();
    }
    long sealedUntil;
    long releaseAt;
    int breathTicks;
    boolean holding;
    BellActions.Inflation breath;
    boolean guarding;

    static void register(IEventBus bus) {
        TYPES.register(bus);
        bus.addListener(BellState::registerPackets);
    }

    static BellState get(LivingEntity user) {
        return user.getData(STATE);
    }

    static boolean present(LivingEntity user) {
        return user.hasData(STATE);
    }

    static List<BalloonEntity> active(LivingEntity user) {
        if (!(user.level() instanceof ServerLevel level)) return List.of();
        return flocks(level).byOwner.getOrDefault(user.getUUID(), Map.of()).keySet().stream()
                .map(level::getEntity).filter(BalloonEntity.class::isInstance)
                .map(BalloonEntity.class::cast).filter(b -> b.ownedBy(user) && b.isAlive() && !b.reverting())
                .toList();
    }

    static void track(LivingEntity user, BalloonEntity balloon) {
        track(user, balloon, get(user).legacyBatches.get(balloon.getUUID()));
    }

    static void track(LivingEntity user, BalloonEntity balloon, UUID batch) {
        if (balloon.form() != BalloonForm.CUSHION && !balloon.reverting()) {
            flocks((ServerLevel) user.level()).byOwner.computeIfAbsent(user.getUUID(), ignored -> new HashMap<>())
                    .putIfAbsent(balloon.getUUID(), new Reservation(balloon.form(), batch));
        }
    }

    static boolean holdsStock(BalloonEntity balloon) {
        var flock = flocks((ServerLevel) balloon.level()).byOwner.getOrDefault(balloon.ownerId(), Map.of());
        Reservation slot = flock.get(balloon.getUUID());
        return slot != null && balloon.getUUID().equals(slot.batch);
    }

    static boolean claimStock(LivingEntity user, BalloonEntity balloon) {
        ServerLevel level = (ServerLevel) balloon.level();
        var flock = flocks(level).byOwner.get(balloon.ownerId());
        Reservation slot = flock == null ? null : flock.get(balloon.getUUID());
        if (slot == null || slot.batch == null) return false;
        if (level.getEntity(slot.batch) instanceof BalloonEntity first && first != balloon) {
            ItemWatcher.awaitingReturn(first, balloon.getUUID(), balloon.material());
        }
        flock.replaceAll((id, other) -> slot.batch.equals(other.batch) ? new Reservation(other.form, null) : other);
        if (user != null) get(user).legacyBatches.values().removeIf(slot.batch::equals);
        return true;
    }

    static void forget(BalloonEntity balloon) {
        var owners = flocks((ServerLevel) balloon.level()).byOwner;
        UUID owner = balloon.ownerId();
        var flock = owners.get(owner);
        if (flock == null) return;
        UUID id = balloon.getUUID();
        Reservation removed = flock.remove(id);
        if (removed == null) return;
        if (flock.isEmpty()) owners.remove(owner);
        else if (id.equals(removed.batch)) {
            // A snap spends no stock. Keep the payment on one surviving sibling.
            for (var entry : flock.entrySet()) {
                if (!id.equals(entry.getValue().batch)) continue;
                UUID sibling = entry.getKey();
                ItemWatcher.awaitingReturn(balloon, sibling, balloon.material());
                flock.replaceAll((key, slot) -> id.equals(slot.batch) ? new Reservation(slot.form, sibling) : slot);
                break;
            }
        }
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("Seal", sealedUntil);
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        // A legacy UUID alone may already be stale. Only a returning balloon can reserve the slot.
        legacyBatches.clear();
        for (int i = 0; tag.hasUUID("Balloon" + i); i++) {
            UUID id = tag.getUUID("Balloon" + i);
            if (tag.hasUUID("Batch" + i)) legacyBatches.put(id, tag.getUUID("Batch" + i));
        }
        sealedUntil = tag.getLong("Seal");
    }

    @Override
    public void onBodyPutBack(LivingEntity body) {
        BellActions.stopGuard(body);
    }

    public static int remainingBreath(LivingEntity user) {
        return present(user) ? (int) Math.max(0, get(user).releaseAt - user.level().getGameTime()) : 0;
    }

    static float breathFrame(LivingEntity user, float partial) {
        if (!present(user)) return -1;
        BellState state = get(user);
        if (state.breathTicks == 0) return -1;
        float elapsed = state.breathTicks - (state.releaseAt - user.level().getGameTime()) + partial;
        float frame = Math.max(0, elapsed * 10 / state.breathTicks);
        return state.holding ? Math.min(frame, 7) : frame < 10 ? frame : -1;
    }

    private static Snapshot snapshot(LivingEntity user) {
        BellState state = get(user);
        return new Snapshot(user.getId(), user.getUUID(), user.level().dimension().location(),
                state.releaseAt, state.breathTicks, state.holding, state.guarding);
    }

    static void sync(LivingEntity user) {
        if (!user.level().isClientSide()) PacketDistributor.sendToPlayersTrackingEntityAndSelf(user, snapshot(user));
    }

    @SubscribeEvent
    public static void tracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof LivingEntity target
                && present(target)) PacketDistributor.sendToPlayer(player, snapshot(target));
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (present(event.getEntity())) sync(event.getEntity());
    }

    @SubscribeEvent
    public static void changedWorld(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (present(event.getEntity())) sync(event.getEntity());
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (present(event.getEntity())) sync(event.getEntity());
    }

    private static void registerPackets(RegisterPayloadHandlersEvent event) {
        event.registrar("3").playToClient(Snapshot.TYPE, Snapshot.CODEC, (packet, ctx) -> {
            var level = ctx.player().level();
            if (level.dimension().location().equals(packet.dimension)
                    && level.getEntity(packet.id) instanceof LivingEntity user && user.getUUID().equals(packet.uuid)) {
                BellState state = get(user);
                state.releaseAt = packet.release;
                state.breathTicks = packet.duration;
                state.holding = packet.holding;
                state.guarding = packet.guard;
            }
        });
    }

    private record Snapshot(int id, UUID uuid, ResourceLocation dimension, long release, int duration, boolean holding,
                            boolean guard) implements CustomPacketPayload {
        private static final Type<Snapshot> TYPE = new Type<>(TubularBellsAddon.id("state"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeVarInt(value.id);
                    buf.writeUUID(value.uuid);
                    buf.writeResourceLocation(value.dimension);
                    buf.writeLong(value.release);
                    buf.writeVarInt(value.duration);
                    buf.writeBoolean(value.holding);
                    buf.writeBoolean(value.guard);
                }, buf -> new Snapshot(buf.readVarInt(), buf.readUUID(), buf.readResourceLocation(),
                        buf.readLong(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean()));

        @Override
        public Type<Snapshot> type() {
            return TYPE;
        }
    }
}
