package rotp.core.api.entity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.ApiStatus;
import rotp.core.api.world.FinishedChunks;
import rotp.core.api.world.StandingPlaces;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;

/** A server-owned spectator binding. The caller owns the vessel and decides when it is lost or replaced. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class PlayerVessels {
    private static final int RELEASE_DROP_BLOCKS = 3;
    private static final TicketType<UUID> RELEASE_TICKET = TicketType.create("rotp_vessel_release", UUID::compareTo, 100);
    private static final Set<RelativeMovement> KEEP_LOOK = Set.of(RelativeMovement.Y_ROT, RelativeMovement.X_ROT);
    private static final Map<ResourceLocation, BiPredicate<ServerPlayer, DamageSource>> LETHAL_HIT_HANDLERS =
            new LinkedHashMap<>();
    private static volatile List<BiPredicate<ServerPlayer, DamageSource>> lethalHitHandlers = List.of();

    private PlayerVessels() {}

    public record Location(ResourceKey<Level> dimension, Vec3 position) {
        private static final Codec<Location> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Location::dimension),
                Vec3.CODEC.fieldOf("position").forGetter(Location::position)).apply(instance, Location::new));

        public static Location of(Entity entity) {
            return new Location(entity.level().dimension(), entity.position());
        }

        private boolean finite() {
            return Double.isFinite(position.x) && Double.isFinite(position.y) && Double.isFinite(position.z);
        }
    }

    public enum AnchorKind implements StringRepresentable {
        ENTITY("entity"), ITEM("item"), BLOCK("block");

        private static final Codec<AnchorKind> CODEC = StringRepresentable.fromEnum(AnchorKind::values);
        private final String serializedName;

        AnchorKind(String serializedName) {
            this.serializedName = serializedName;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }
    }

    public record Anchor(AnchorKind kind, Location location, @Nullable UUID entityId) {
        private static final Codec<Anchor> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                AnchorKind.CODEC.fieldOf("kind").forGetter(Anchor::kind),
                Location.CODEC.fieldOf("location").forGetter(Anchor::location),
                UUIDUtil.CODEC.optionalFieldOf("entity").forGetter(anchor -> Optional.ofNullable(anchor.entityId)))
                .apply(instance, (kind, location, entity) -> new Anchor(kind, location, entity.orElse(null))));

        public static Anchor entity(Entity target) {
            return new Anchor(AnchorKind.ENTITY, above(target), target.getUUID());
        }

        public static Anchor entity(UUID target, Location lastKnownPlace) {
            return new Anchor(AnchorKind.ENTITY, lastKnownPlace, target);
        }

        public static Anchor item(ServerLevel level, Vec3 position) {
            return new Anchor(AnchorKind.ITEM, new Location(level.dimension(), position), null);
        }

        public static Anchor block(ServerLevel level, BlockPos pos) {
            return new Anchor(AnchorKind.BLOCK, new Location(level.dimension(), Vec3.atBottomCenterOf(pos.above())), null);
        }

        private static Location above(Entity target) {
            return new Location(target.level().dimension(), target.position().add(0, target.getBbHeight(), 0));
        }

        private boolean valid() {
            return kind != null && location != null && location.finite() && (kind == AnchorKind.ENTITY) == (entityId != null);
        }
    }

    public record Options(boolean keepPowers, boolean rideEntity) {
        public static final Options PINNED = new Options(false, false);
        private static final Codec<Options> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.BOOL.optionalFieldOf("keep_powers", false).forGetter(Options::keepPowers),
                Codec.BOOL.optionalFieldOf("ride_entity", false).forGetter(Options::rideEntity)).apply(instance, Options::new));
    }

    public record Binding(UUID token, ResourceLocation source, @Nullable UUID owner, Anchor anchor,
            Options options, GameType savedMode, Location savedPlace) {
        private static final Codec<Binding> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("token").forGetter(Binding::token),
                ResourceLocation.CODEC.fieldOf("source").forGetter(Binding::source),
                UUIDUtil.CODEC.optionalFieldOf("owner").forGetter(binding -> Optional.ofNullable(binding.owner)),
                Anchor.CODEC.fieldOf("anchor").forGetter(Binding::anchor),
                Options.CODEC.fieldOf("options").forGetter(Binding::options),
                GameType.CODEC.fieldOf("saved_mode").forGetter(Binding::savedMode),
                Location.CODEC.fieldOf("saved_place").forGetter(Binding::savedPlace))
                .apply(instance, (token, source, owner, anchor, options, mode, place) ->
                        new Binding(token, source, owner.orElse(null), anchor, options, mode, place)));

        private Binding at(Anchor updated) {
            return new Binding(token, source, owner, updated, options, savedMode, savedPlace);
        }
    }

    /** Used when a caller wants the previous position instead of the vessel's current position. */
    public record Release(Location location, boolean findSafePlace) {
        private static final Codec<Release> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Location.CODEC.fieldOf("location").forGetter(Release::location),
                Codec.BOOL.optionalFieldOf("safe_place", false).forGetter(Release::findSafePlace)).apply(instance, Release::new));
    }

    @ApiStatus.Internal
    public record View(boolean bound, boolean keepsPowers) {
        public static final View FREE = new View(false, false);
        public static final StreamCodec<RegistryFriendlyByteBuf, View> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, View::bound, ByteBufCodecs.BOOL, View::keepsPowers, View::new);
    }

    public static boolean bind(ServerPlayer player, UUID token, ResourceLocation source, @Nullable UUID owner,
            Anchor anchor, Options options) {
        if (!player.isAlive() || LivingComponentPossession.isPossessingSomeone(player) || !anchor.valid()
                || player.getUUID().equals(anchor.entityId())) return false;
        Binding binding = new Binding(token, source, owner, anchor, options, player.gameMode.getGameModeForPlayer(),
                Location.of(player));
        if (!importBinding(player.server, player.getUUID(), binding)) return false;
        player.setGameMode(GameType.SPECTATOR);
        if (!player.isSpectator()) {
            Data.get(player.server).remove(player.getUUID());
            return false;
        }
        enter(player, binding);
        return true;
    }

    /** Adopts a saved binding from an add-on before restoring the player's state. */
    public static boolean importBinding(MinecraftServer server, UUID player, Binding binding) {
        if (!binding.anchor.valid() || player.equals(binding.anchor.entityId()) || !binding.savedPlace.finite()) return false;
        Data data = Data.get(server);
        if (data.entries.containsKey(player)) return false;
        data.put(player, new Entry(binding, null));
        return true;
    }

    public static Optional<Binding> binding(MinecraftServer server, UUID player) {
        Entry entry = Data.get(server).entries.get(player);
        return entry != null && entry.release == null ? Optional.of(entry.binding) : Optional.empty();
    }

    public static List<UUID> boundPlayers(MinecraftServer server, ResourceLocation source, UUID owner) {
        return Data.get(server).entries.entrySet().stream()
                .filter(entry -> entry.getValue().release == null && source.equals(entry.getValue().binding.source)
                        && owner.equals(entry.getValue().binding.owner))
                .map(Map.Entry::getKey).toList();
    }

    public static boolean updateAnchor(MinecraftServer server, UUID player, UUID token, Anchor anchor) {
        if (!anchor.valid() || player.equals(anchor.entityId())) return false;
        Binding binding = binding(server, player).filter(value -> token.equals(value.token)).orElse(null);
        if (binding == null) return false;
        if (!anchor.equals(binding.anchor)) Data.get(server).put(player, new Entry(binding.at(anchor), null));
        return true;
    }

    public static boolean release(ServerPlayer player, UUID token, @Nullable Release release) {
        return release(player.server, player.getUUID(), player, token, release);
    }

    /** Ends a matching binding or records its release for the player's next login. */
    public static boolean release(MinecraftServer server, UUID player, UUID token, @Nullable Release release) {
        return release(server, player, server.getPlayerList().getPlayer(player), token, release);
    }

    private static boolean release(MinecraftServer server, UUID playerId, @Nullable ServerPlayer player,
            UUID token, @Nullable Release release) {
        Binding binding = binding(server, playerId).filter(value -> token.equals(value.token)).orElse(null);
        if (binding == null || release != null && !release.location.finite()) return false;
        Data.get(server).put(playerId, new Entry(binding, release != null ? release : new Release(binding.anchor.location, false)));
        if (player != null) recover(player);
        return true;
    }

    public static boolean isBound(Entity entity) {
        return view(entity).bound;
    }

    public static boolean keepsPowers(Entity entity) {
        return view(entity).keepsPowers;
    }

    private static View view(Entity entity) {
        if (entity instanceof ServerPlayer player) {
            Entry entry = Data.get(player.server).entries.get(player.getUUID());
            if (entry != null && entry.release == null) return new View(true, entry.binding.options.keepPowers);
        }
        else if (entity instanceof Player && entity.level().isClientSide()
                && entity.hasData(ModDataAttachmentTypes.PLAYER_VESSEL_VIEW.get())) {
            return entity.getData(ModDataAttachmentTypes.PLAYER_VESSEL_VIEW.get());
        }
        return View.FREE;
    }

    public interface Registration extends AutoCloseable {
        @Override
        void close();
    }

    public static synchronized Registration registerLethalHitHandler(ResourceLocation source,
            BiPredicate<ServerPlayer, DamageSource> handler) {
        LETHAL_HIT_HANDLERS.put(source, Objects.requireNonNull(handler));
        lethalHitHandlers = List.copyOf(LETHAL_HIT_HANDLERS.values());
        return () -> unregisterLethalHitHandler(source, handler);
    }

    private static synchronized void unregisterLethalHitHandler(ResourceLocation source,
            BiPredicate<ServerPlayer, DamageSource> handler) {
        if (LETHAL_HIT_HANDLERS.remove(source, handler)) lethalHitHandlers = List.copyOf(LETHAL_HIT_HANDLERS.values());
    }

    @ApiStatus.Internal
    public static boolean handleLethalHit(ServerPlayer player, DamageSource source) {
        return !LivingRevivalBlockers.isBlocked(player, LivingRevivalKind.LETHAL_DAMAGE_RESCUE)
                && lethalHitHandlers.stream().anyMatch(handler -> handler.test(player, source));
    }

    public static void recover(ServerPlayer player) {
        Data data = Data.get(player.server);
        Entry entry = data.entries.get(player.getUUID());
        if (entry == null) return;
        if (entry.release == null) {
            player.setGameMode(GameType.SPECTATOR);
            if (player.isSpectator()) {
                enter(player, entry.binding);
            }
            return;
        }
        if (entry.release.findSafePlace && data.waitForGround(player, entry.release.location)) return;
        player.setGameMode(entry.binding.savedMode);
        if (player.gameMode.getGameModeForPlayer() != entry.binding.savedMode) return;
        data.remove(player.getUUID());
        player.stopRiding();
        // A captive may have dismounted or changed to an item anchor before the release.
        moveReleasedPlayer(player, entry.release, entry.binding.options.rideEntity);
        sync(player, View.FREE);
    }

    // Whoever holds them would ask for the former id, so the binding ends here. A body that is no spectator was bound under
    // neither name: what the new one still has was kept for an earlier body of that name.
    @SubscribeEvent
    public static void onHostIdChanged(HostIdChangedEvent event) {
        ServerPlayer host = event.getHost();
        Data data = Data.get(host.server);
        Entry former = data.entries.get(event.getFormerId());
        Entry entry = former != null ? former : host.isSpectator() ? data.entries.get(host.getUUID()) : null;
        data.remove(event.getFormerId());
        data.remove(host.getUUID());
        if (entry != null) {
            data.put(host.getUUID(), new Entry(entry.binding, entry.release != null ? entry.release
                    : new Release(entry.binding.anchor.location, true)));
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) recover(player);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) Data.get(player.server).dropTickets(player.getUUID());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) recover(player);
    }

    @SubscribeEvent
    public static void onModeChange(PlayerEvent.PlayerChangeGameModeEvent event) {
        if (event.getNewGameMode() != GameType.SPECTATOR && isBound(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isAlive()) return;
        Entry entry = Data.get(player.server).entries.get(player.getUUID());
        if (entry != null) {
            if (entry.release != null || !player.isSpectator()) recover(player);
            else applyBinding(player, entry.binding);
        }
    }

    private static void sync(ServerPlayer player, View view) {
        player.setData(ModDataAttachmentTypes.PLAYER_VESSEL_VIEW.get(), view);
    }

    private static void enter(ServerPlayer player, Binding binding) {
        player.closeContainer();
        player.setCamera(player);
        if (!binding.options.keepPowers) {
            StandPower power = StandPower.get(player);
            if (power != null && power.getPowerType() != null && power.isSummoned()) {
                power.getPowerType().forceUnsummon(player, power);
            }
            var action = LivingComponentAction.getCurEntityAction(player);
            if (action != null) action.forceStop();
        }
        applyBinding(player, binding);
        sync(player, new View(true, binding.options.keepPowers));
    }

    private static void applyBinding(ServerPlayer player, Binding binding) {
        Anchor anchor = binding.anchor;
        Entity vessel = findEntity(player.server, anchor);
        if (vessel != null) {
            Anchor current = Anchor.entity(vessel);
            if (!anchor.equals(current)) {
                Data.get(player.server).put(player.getUUID(), new Entry(binding.at(current), null));
                anchor = current;
            }
            if (binding.options.rideEntity && player.level() == vessel.level()) {
                if (player.getVehicle() != vessel) player.startRiding(vessel, true);
                if (player.getVehicle() == vessel) return;
            }
        }
        player.stopRiding();
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        ServerLevel level = player.server.getLevel(anchor.location.dimension);
        if (level != null) move(player, level, anchor.location.position);
    }

    @Nullable
    private static Entity findEntity(MinecraftServer server, Anchor anchor) {
        if (anchor.entityId == null) return null;
        ServerLevel expected = server.getLevel(anchor.location.dimension);
        Entity found = expected != null ? expected.getEntity(anchor.entityId) : null;
        if (found != null && found.isAlive()) return found;
        for (ServerLevel level : server.getAllLevels()) {
            if (level == expected) continue;
            found = level.getEntity(anchor.entityId);
            if (found != null && found.isAlive()) return found;
        }
        return null;
    }

    private static void move(ServerPlayer player, ServerLevel level, Vec3 position) {
        if (player.serverLevel() != level) {
            player.teleportTo(level, position.x, position.y, position.z, player.getYRot(), player.getXRot());
        }
        else if (player.position().distanceToSqr(position) > 1.0E-8) {
            player.setPos(position);
            if (player.connection != null) player.connection.teleport(position.x, position.y, position.z, 0, 0, KEEP_LOOK);
            level.getChunkSource().move(player);
        }
    }

    private static void moveReleasedPlayer(ServerPlayer player, Release release, boolean rider) {
        ServerLevel level = player.server.getLevel(release.location.dimension);
        Vec3 spot = release.location.position;
        if (level != null) {
            if ((!rider && !release.findSafePlace) || safeSpot(level, player, spot, rider)) {
                move(player, level, spot);
                return;
            }
            if (rider) {
                Vec3 feet = StandingPlaces.find(level, player, player.getDimensions(Pose.STANDING),
                        spot, player.getY(), 3, RELEASE_DROP_BLOCKS, 3);
                if (feet != null || !release.findSafePlace) {
                    move(player, level, feet != null ? feet : spot);
                    return;
                }
            }
        }
        if (release.findSafePlace && !safeSpot(player.serverLevel(), player, player.position(), rider)) {
            DimensionTransition respawn = player.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.DO_NOTHING);
            move(player, respawn.newLevel(), respawn.pos());
        }
    }

    private static boolean safeSpot(ServerLevel level, ServerPlayer player, Vec3 spot, boolean rider) {
        var size = player.getDimensions(Pose.STANDING);
        AABB body = size.makeBoundingBox(spot);
        AABB fall = body.expandTowards(0, -RELEASE_DROP_BLOCKS, 0);
        if (!rider) {
            // A pinned vessel keeps its own release rules, including water.
            return spot.y >= level.getMinBuildHeight() && spot.y < level.getMaxBuildHeight()
                    && level.getWorldBorder().isWithinBounds(spot.x, spot.z)
                    && FinishedChunks.areReadyForCollision(level, BlockPos.containing(body.minX, body.minY, body.minZ),
                            BlockPos.containing(body.maxX, body.maxY, body.maxZ))
                    && level.noCollision(body) && !level.noCollision(fall)
                    && level.getBlockStates(fall).noneMatch(state ->
                            state.getFluidState().is(FluidTags.LAVA) || state.is(BlockTags.FIRE));
        }
        if (!StandingPlaces.isClear(level, player, size, spot, player.getY())) return false;
        // Keep the rider's exact offset when its short drop to the floor is clear and dry.
        return !level.noBlockCollision(player, fall) && level.getBlockStates(fall).noneMatch(state ->
                !state.getFluidState().isEmpty() || state.is(BlockTags.FIRE) || state.is(Blocks.MAGMA_BLOCK));
    }

    private record Entry(Binding binding, @Nullable Release release) {
        private static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Binding.CODEC.fieldOf("binding").forGetter(Entry::binding),
                Release.CODEC.optionalFieldOf("release").forGetter(entry -> Optional.ofNullable(entry.release)))
                .apply(instance, (binding, release) -> new Entry(binding, release.orElse(null))));
    }

    private static final class Data extends SavedData {
        private static final Codec<Map<UUID, Entry>> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Entry.CODEC);
        private static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        private final Map<UUID, Entry> entries = new LinkedHashMap<>();
        private record Arrival(ServerLevel level, List<ChunkPos> chunks, long deadline) {}
        private final Map<UUID, Arrival> arrivals = new LinkedHashMap<>();

        private boolean waitForGround(ServerPlayer player, Location at) {
            ServerLevel level = player.server.getLevel(at.dimension);
            AABB box = player.getDimensions(Pose.STANDING).makeBoundingBox(at.position);
            if (level == null || FinishedChunks.areReadyForCollision(level,
                    BlockPos.containing(box.minX, 0, box.minZ), BlockPos.containing(box.maxX, 0, box.maxZ))) return false;
            Arrival pending = arrivals.computeIfAbsent(player.getUUID(), id -> {
                var chunks = BlockPos.betweenClosedStream(box.inflate(1, 0, 1)).map(ChunkPos::new).distinct().toList();
                chunks.forEach(chunk -> level.getChunkSource().addRegionTicket(RELEASE_TICKET, chunk, 0, id));
                return new Arrival(level, chunks, player.server.getTickCount() + RELEASE_TICKET.timeout());
            });
            return player.server.getTickCount() < pending.deadline;
        }

        private void dropTickets(UUID id) {
            Arrival job = arrivals.remove(id);
            if (job != null) job.chunks.forEach(chunk -> job.level.getChunkSource().removeRegionTicket(RELEASE_TICKET, chunk, 0, id));
        }

        private static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "jojo_ripples_player_vessels");
        }

        private void put(UUID player, Entry entry) {
            entries.put(player, entry);
            setDirty();
        }

        private void remove(UUID player) {
            dropTickets(player);
            entries.remove(player);
            setDirty();
        }

        private static Data load(CompoundTag tag, HolderLookup.Provider registries) {
            Data data = new Data();
            CODEC.parse(NbtOps.INSTANCE, tag).resultOrPartial(JojoMod.getLogger()::warn).ifPresent(data.entries::putAll);
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            return (CompoundTag) CODEC.encodeStart(NbtOps.INSTANCE, entries).getOrThrow();
        }
    }
}
