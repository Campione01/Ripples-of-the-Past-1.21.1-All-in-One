package rotp.addons.twoh.overwrite;

import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TwohAnnihilation;
import rotp.addons.twoh.TwohOperatorOverwrites;
import rotp.addons.twoh.TwohOperatorOverwrites.Outcome;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind.Left;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.realm.RealmArrivalChunks;
import rotp.addons.twoh.realm.RealmRecovery.ReturnPoint;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.realm.RealmService.ArrivalSite;
import rotp.addons.twoh.time.ZeroingContest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.WorldCopies;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Erased marks own the player's return point or the creature's complete saved body. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class DisplacedPlayers {
    private static final Logger LOGGER = LogUtils.getLogger();
    // A creature's return can synchronously fire join callbacks on a different instance with the same UUID.
    private static final Set<UUID> TRANSITIONING = new HashSet<>();
    private static Consumer<ServerPlayer> sync = player -> {};

    /** {@code waiting}: already taken back, and the player returns when he comes online. */
    public record Row(UUID id, UUID targetId, Component displayName, ResourceLocation type, ResourceLocation dimension,
                      Vec3 position, long paidSouls, long createdGameTime, boolean waiting) {
        /** Legacy player rows expose the literal profile name. Views use the full displayName component. */
        public String targetName() {
            return Objects.requireNonNullElse(displayName.tryCollapseToString(), type.toString());
        }

        public boolean player() {
            return type.equals(EntityType.getKey(EntityType.PLAYER));
        }
    }

    private record Creature(ResourceLocation type, Component name, CompoundTag body, boolean noPhysics) {
        private static final Codec<Creature> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("type").forGetter(Creature::type),
                SavedNames.CODEC.fieldOf("name").forGetter(Creature::name),
                CompoundTag.CODEC.fieldOf("body").forGetter(Creature::body),
                Codec.BOOL.optionalFieldOf("no_physics", false).forGetter(Creature::noPhysics)
        ).apply(instance, Creature::new));

        boolean matches(UUID target) {
            return body.hasUUID("UUID") && target.equals(body.getUUID("UUID"))
                    && type.toString().equals(body.getString("id")) && !body.contains("Passengers");
        }
    }

    /** The exit is the way out of the realm for somebody who was erased inside it. */
    private record Entry(UUID id, UUID author, UUID target, String name, ResourceLocation dimension, Vec3 position,
                         float yaw, float pitch, Optional<GameType> mode, long paid, long createdAt, boolean pending,
                         Optional<Creature> creature, Optional<ReturnPoint> exit) {
        private static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Entry::id),
                UUIDUtil.CODEC.fieldOf("author").forGetter(Entry::author),
                UUIDUtil.CODEC.fieldOf("target").forGetter(Entry::target),
                Codec.STRING.optionalFieldOf("name", "").forGetter(Entry::name),
                ResourceLocation.CODEC.fieldOf("dimension").forGetter(Entry::dimension),
                Vec3.CODEC.fieldOf("position").forGetter(Entry::position),
                Codec.FLOAT.fieldOf("yaw").forGetter(Entry::yaw),
                Codec.FLOAT.fieldOf("pitch").forGetter(Entry::pitch),
                GameType.CODEC.optionalFieldOf("mode").forGetter(Entry::mode),
                Codec.LONG.fieldOf("paid").forGetter(Entry::paid),
                Codec.LONG.fieldOf("created_at").forGetter(Entry::createdAt),
                Codec.BOOL.optionalFieldOf("pending", false).forGetter(Entry::pending),
                Creature.CODEC.optionalFieldOf("creature").forGetter(Entry::creature),
                ReturnPoint.CODEC.optionalFieldOf("exit").forGetter(Entry::exit)
        ).apply(instance, Entry::new));

        boolean player() {
            return creature.isEmpty();
        }

        Component displayName() {
            return creature.map(Creature::name).orElseGet(() -> Component.literal(name));
        }

        Row row(MinecraftServer server) {
            ArrivalSite place = destination(server, this);
            return new Row(id, target, displayName(),
                    creature.map(Creature::type).orElseGet(() -> EntityType.getKey(EntityType.PLAYER)),
                    place.level().dimension().location(), place.position(), paid, createdAt, pending);
        }

        Entry queueRestore() {
            return new Entry(id, author, target, name, dimension, position, yaw, pitch, mode, paid, createdAt, true, creature, exit);
        }
    }

    private DisplacedPlayers() {}

    public static void setSync(Consumer<ServerPlayer> listener) {
        sync = Objects.requireNonNull(listener);
    }

    /** A queued return keeps custody until the player actually rejoins and is restored. */
    public static boolean isErased(MinecraftServer server, UUID targetId) {
        Ledger ledger = Ledger.find(server);
        return ledger != null && ledger.entries.containsKey(targetId);
    }

    /** The creature is leaving because its erasure is saving the body: not a death, its writes and marks return with it. */
    static boolean isLeavingForErasure(Entity entity) {
        return entity.getRemovalReason() == Entity.RemovalReason.DISCARDED && !(entity instanceof Player)
                && TRANSITIONING.contains(entity.getUUID()) && entity.level() instanceof ServerLevel level
                && isErased(level.getServer(), entity.getUUID());
    }

    /** Other operation policy and the caster's payment are checked by the caller. */
    public static boolean canErase(ServerPlayer author, LivingEntity target) {
        if (!TwohConfig.enabled() || !TwohSoulEnergy.hasAscended(author) || author == target || !author.isAlive() || author.isSpectator()
                || author.level() != target.level() || !target.isAlive() || target.isRemoved() || target.isSpectator()
                || target instanceof StandEntity || TRANSITIONING.contains(target.getUUID())
                || isErased(author.server, target.getUUID())
                || target.getSelfAndPassengers().skip(1).anyMatch(Player.class::isInstance)) {
            return false;
        }
        if (target instanceof ServerPlayer) {
            return TwohConfig.allowPlayerErase();
        }
        return !(target instanceof Player) && KeptBodies.canHold(target) && !hasProtectedCargo(target);
    }

    public static boolean hasProtectedCargo(LivingEntity target) {
        return !(target instanceof Player) && StandProof.carriesProtected(target);
    }

    public static boolean erase(ServerPlayer author, LivingEntity target, long paidSouls) {
        if (paidSouls < 0 || !canErase(author, target) || !TRANSITIONING.add(target.getUUID())) {
            return false;
        }

        try {
            if (!(target instanceof ServerPlayer player)) {
                return eraseCreature(author, target, paidSouls);
            }

            var entry = new Entry(UUID.randomUUID(), author.getUUID(), player.getUUID(),
                    player.getGameProfile().getName(), player.level().dimension().location(), player.position(),
                    player.getYRot(), player.getXRot(), Optional.of(player.gameMode.getGameModeForPlayer()), paidSouls,
                    player.server.overworld().getGameTime(), false, Optional.empty(), wayOut(player));
            if (!setMode(player, GameType.SPECTATOR)) {
                setMode(player, entry.mode().orElseThrow());
                return false;
            }
            Ledger.get(player.server).put(entry);
            TwohRewindJournal.recordTouched(player.server, entry.target());
            TwohAnnihilation.erase(author, player);
            OverwriteMarks.onErased(author, player);
            return true;
        } finally {
            TRANSITIONING.remove(target.getUUID());
        }
    }

    private static boolean eraseCreature(ServerPlayer author, LivingEntity target, long paidSouls) {
        if (target.isVehicle()) {
            target.ejectPassengers();
            if (target.isVehicle() || !target.isAlive() || hasProtectedCargo(target)) return false;
        }
        Creature creature;
        try {
            var snapshot = EntityStateRestore.capture(target);
            creature = new Creature(EntityType.getKey(target.getType()), target.getName().copy(),
                    snapshot.tag(), snapshot.noPhysics());
        } catch (RuntimeException failure) {
            LOGGER.warn("Could not save erased creature {}", target.getUUID(), failure);
            return false;
        }
        if (!creature.matches(target.getUUID())) return false;
        var entry = new Entry(UUID.randomUUID(), author.getUUID(), target.getUUID(), "",
                target.level().dimension().location(), target.position(), target.getYRot(), target.getXRot(),
                Optional.empty(), paidSouls, author.server.overworld().getGameTime(), false, Optional.of(creature), wayOut(target));
        Ledger ledger = Ledger.get(author.server);
        TwohAnnihilation.erase(author, target);
        ledger.put(entry);
        target.discard();
        if (!target.isRemoved()) {
            ledger.drop(entry);
            return false;
        }
        KeptBodies.hold(target, creature.body());
        TwohRewindJournal.recordTouched(author.server, entry.target());
        OverwriteMarks.onErased(author, target);
        return true;
    }

    private static Optional<ReturnPoint> wayOut(LivingEntity target) {
        return Optional.ofNullable(RealmService.wayOut((ServerLevel) target.level(), target.position(), target));
    }

    public static List<Row> rows(ServerPlayer author) {
        return rowsWithWaiting(author).stream().filter(row -> !row.waiting()).toList();
    }

    public static List<Row> rowsWithWaiting(ServerPlayer author) {
        Ledger ledger = Ledger.find(author.server);
        return ledger == null ? List.of() : ledger.entries.values().stream()
                .filter(entry -> entry.author().equals(author.getUUID())).map(entry -> entry.row(author.server)).toList();
    }

    /** One erasure, as long as it stands. */
    @Nullable
    public static Row row(MinecraftServer server, UUID id) {
        Ledger ledger = Ledger.find(server);
        Entry entry = ledger == null ? null : ledger.byId(id);
        return entry == null ? null : entry.row(server);
    }

    /** Around the place where they come back to, as their author's list says it. */
    public static List<TwohOperatorOverwrites.Row> operatorRows(TwohOperatorOverwrites.Query query) {
        Ledger ledger = Ledger.find(query.server());
        return ledger == null ? List.of() : ledger.entries.values().stream().filter(entry -> {
            ArrivalSite place = destination(query.server(), entry);
            return query.asks(entry.author(), place.level().dimension().location(), place.position());
        }).map(entry -> new TwohOperatorOverwrites.Row(entry.id(), TheWorldOverHeavenAddon.id("erase"), entry.displayName(),
                entry.author(), entry.createdAt(), Set.of(entry.target()))).toList();
    }

    /** An operator's undo, whoever erased the being. A player who is away comes back when he returns. */
    public static Outcome revoke(MinecraftServer server, UUID id) {
        Ledger ledger = Ledger.find(server);
        Entry entry = ledger == null ? null : ledger.byId(id);
        if (entry == null) return Outcome.MISSING;
        ServerPlayer target = entry.player() ? server.getPlayerList().getPlayer(entry.target()) : null;
        if (entry.player() && target == null) {
            if (!entry.pending()) ledger.put(entry.queueRestore());
            return Outcome.WAITS;
        }
        ServerPlayer author = server.getPlayerList().getPlayer(entry.author());
        return canReturn(server, entry) && (target == null ? restoreCreature(ledger, server, entry, author)
                : restoreOnline(ledger, target, entry, author)) ? Outcome.DONE : Outcome.REFUSED;
    }

    /** Player returns can complete while their author is offline, including already queued returns. */
    static List<UUID> playerReturns(ServerPlayer author) {
        Ledger ledger = Ledger.find(author.server);
        return ledger == null ? List.of() : ledger.entries.values().stream()
                .filter(entry -> entry.player() && author.getUUID().equals(entry.author()))
                .map(Entry::target).toList();
    }

    public static boolean canRestore(ServerPlayer author, UUID id) {
        return restorable(author, Ledger.find(author.server), id) != null;
    }

    /** @return whether it is carried out. A player who is offline comes back at his next login, and his {@link #row} waits */
    public static boolean restore(ServerPlayer author, UUID id) {
        MinecraftServer server = author.server;
        Ledger ledger = Ledger.find(server);
        Entry entry = restorable(author, ledger, id);
        if (entry == null) {
            return false;
        }
        if (!entry.player()) {
            return restoreCreature(ledger, server, entry, author);
        }
        ServerPlayer target = server.getPlayerList().getPlayer(entry.target());
        if (target == null) {
            ledger.put(entry.queueRestore());
            return true;
        }
        return restoreOnline(ledger, target, entry, author);
    }

    /** Confirms that this spectator is still displaced by an active TWOH erasure. */
    public static boolean hasActiveErasure(ServerPlayer player) {
        Ledger ledger = Ledger.find(player.server);
        Entry entry = ledger == null ? null : ledger.entries.get(player.getUUID());
        return entry != null && entry.player() && !entry.pending() && player.isSpectator() && player.isAlive()
                && !player.isRemoved();
    }

    /** Whether this spectator is one by an erasure that his own Return to Zero ends. */
    public static boolean canZeroErasure(ServerPlayer player) {
        return hasActiveErasure(player)
                && ZeroingContest.mayTakeBack(player, Ledger.find(player.server).entries.get(player.getUUID()).author());
    }

    /** Return to Zero can restore its own caster from their erasure without a soul transaction. */
    public static Optional<UUID> restoreAfterZeroing(ServerPlayer player) {
        if (!canZeroErasure(player)) {
            return Optional.empty();
        }
        Ledger ledger = Ledger.find(player.server);
        Entry entry = ledger.entries.get(player.getUUID());
        if (!restoreOnline(ledger, player, entry, null)) {
            return Optional.empty();
        }
        syncAuthor(player.server, entry);
        return Optional.of(entry.author());
    }

    @Nullable
    private static Entry restorable(ServerPlayer author, @Nullable Ledger ledger, UUID id) {
        Entry entry = ledger == null ? null : ledger.byId(id);
        return entry != null && !entry.pending() && entry.author().equals(author.getUUID()) && canReturn(author.server, entry) ? entry : null;
    }

    private static boolean canReturn(MinecraftServer server, Entry entry) {
        if (TRANSITIONING.contains(entry.target())) return false;
        if (!entry.player()) {
            if (!entry.creature().orElseThrow().matches(entry.target())) return false;
            for (ServerLevel level : server.getAllLevels()) {
                if (level.getEntity(entry.target()) != null) return false;
            }
            return true;
        }
        ServerPlayer target = server.getPlayerList().getPlayer(entry.target());
        return target == null || target.isAlive() && target.isSpectator();
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Ledger ledger = Ledger.find(player.server);
        Entry entry = ledger == null ? null : ledger.entries.get(player.getUUID());
        if (entry == null || !entry.player()) {
            return;
        }
        if (entry.pending() && ledger.isUnsure(entry.id()) && !player.isSpectator()) {
            // The server died after his return, but he had been saved since.
            ledger.drop(entry);
            syncAuthor(player.server, entry);
        } else if ((entry.pending() || expired(entry, player.server.overworld().getGameTime(),
                TwohConfig.playerStateAutoEndSeconds())) && restoreOnline(ledger, player, entry, null)) {
            syncAuthor(player.server, entry);
        } else if (!player.isSpectator() && TRANSITIONING.add(player.getUUID())) {
            try {
                setMode(player, GameType.SPECTATOR);
            } finally {
                TRANSITIONING.remove(player.getUUID());
            }
        }
    }

    /**
     * An erased creature that comes from the disk is one of a server that died before its world was saved without it, or
     * after its return was. With the record there would be two of it.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level)) return;
        Ledger ledger = Ledger.find(level.getServer());
        Entry entry = ledger == null ? null : ledger.entries.get(event.getEntity().getUUID());
        if (entry == null || entry.player()) return;
        ledger.drop(entry);
        syncAuthor(level.getServer(), entry);
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearDeparted(player);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearDeparted(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onGameModeChange(PlayerEvent.PlayerChangeGameModeEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            // The hook runs before the requested change. It can also observe a completed departure
            // when a second command re-enters spectator before the next tick.
            clearDeparted(player);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        int seconds = TwohConfig.playerStateAutoEndSeconds();
        if (seconds <= 0) {
            return;
        }
        MinecraftServer server = event.getServer();
        Ledger ledger = Ledger.find(server);
        if (ledger == null) {
            return;
        }
        long now = server.overworld().getGameTime();
        var due = ledger.entries.values().stream()
                .filter(entry -> entry.player() && !entry.pending() && expired(entry, now, seconds)).toList();
        for (Entry entry : due) {
            ServerPlayer target = server.getPlayerList().getPlayer(entry.target());
            if (target == null) {
                ledger.put(entry.queueRestore());
                syncAuthor(server, entry);
            } else if (target.isSpectator() && restoreOnline(ledger, target, entry, null)) {
                syncAuthor(server, entry);
            }
        }
    }

    private static boolean expired(Entry entry, long now, int seconds) {
        return seconds > 0 && now - entry.createdAt() >= 20L * seconds;
    }

    private static void clearDeparted(ServerPlayer player) {
        if (player.isSpectator() || TRANSITIONING.contains(player.getUUID())) {
            return;
        }
        Ledger ledger = Ledger.find(player.server);
        Entry entry = ledger == null ? null : ledger.entries.get(player.getUUID());
        if (entry != null && entry.player()) {
            ledger.remove(entry);
            syncAuthor(player.server, entry);
        }
    }

    private static void syncAuthor(MinecraftServer server, Entry entry) {
        ServerPlayer author = server.getPlayerList().getPlayer(entry.author());
        if (author != null) {
            refreshRows(author);
        }
    }

    /** What the author can undo has changed without a request of his. */
    public static void refreshRows(ServerPlayer author) {
        sync.accept(author);
    }

    /** A creature is erased or here as the rewind left it. A player keeps his mode in every rewind, so he keeps his erasure. */
    public static Consumer<Left> beforeRewind(MinecraftServer server) {
        Ledger before = Ledger.get(server);
        return left -> {
            Ledger now = Ledger.get(server);
            if (now == before) return;
            now.entries.values().removeIf(marked -> marked.player() || left.being(marked.target()));
            for (Entry present : before.entries.values()) {
                if (present.player() || left.being(present.target())) now.put(present);
            }
            now.takeOver(before);
            for (Entry returned : before.entries.values()) {
                if (now.byId(returned.id()) == null) now.givenBack(returned.id(), returned);
            }
        };
    }

    private static boolean restoreCreature(Ledger ledger, MinecraftServer server, Entry entry, @Nullable ServerPlayer author) {
        ArrivalSite place = destination(server, entry);
        Creature creature = entry.creature().orElseThrow();
        if (!TRANSITIONING.add(entry.target())) return false;
        ServerLevel level = place.level();
        Entity loaded = null;
        boolean isBack = false;
        try {
            var over = new ArrayList<ItemStack>();
            try {
                loaded = KeptBodies.make(level, creature.body(), over);
            } catch (RuntimeException failure) {
                LOGGER.warn("Could not restore erased creature {}", entry.target(), failure);
                return false;
            }
            if (!(loaded instanceof LivingEntity living) || living instanceof Player || living instanceof StandEntity
                    || !living.isAlive() || !entry.target().equals(living.getUUID())
                    || !creature.type().equals(EntityType.getKey(living.getType()))) return false;
            living.noPhysics = creature.noPhysics();
            living.moveTo(place.position(), entry.yaw(), entry.pitch());
            if (!creature.noPhysics()) {
                Vec3 landing = ReturnPlaces.landing(level, place.position(), PositionLanding.bounds(living), living.getType(), living);
                if (landing == null) return false;
                living.moveTo(landing, entry.yaw(), entry.pitch());
            }
            if (!level.addFreshEntity(living) || living.isRemoved()) return false;
            if (!entry.target().equals(living.getUUID())) {
                living.discard();
                return false;
            }
            isBack = true;
            WorldCopies.lay(level, living.position(), over);
            ReturnPlaces.wake(level, living);
            RealmService.cameHome(living);
            TwohRewindJournal.recordTouched(server, entry.target());
            ledger.remove(entry);
            OverwriteMarks.onRestored(server, entry.author(), living, author);
            return true;
        } finally {
            if (!isBack && loaded != null) KeptBodies.putAway(loaded);
            TRANSITIONING.remove(entry.target());
        }
    }

    private static boolean restoreOnline(Ledger ledger, ServerPlayer target, Entry entry, @Nullable ServerPlayer author) {
        ArrivalSite destination = destination(target.server, entry);
        if (!target.isAlive() || target.isRemoved() || !TRANSITIONING.add(entry.target())) {
            return false;
        }

        GameType priorMode = target.gameMode.getGameModeForPlayer();
        try {
            if (!setMode(target, entry.mode().orElseThrow()) || !returnTo(target, destination, entry)) {
                setMode(target, priorMode);
                return false;
            }
            RealmService.cameHome(target);
            TwohRewindJournal.recordTouched(target.server, entry.target());
            ledger.remove(entry);
            OverwriteMarks.onRestored(target.server, entry.author(), target, author);
            return true;
        } finally {
            TRANSITIONING.remove(entry.target());
        }
    }

    /** Nobody is brought into an arena that has closed, nor back into one he has already left: he goes where he had come in. */
    private static ArrivalSite destination(MinecraftServer server, Entry entry) {
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, entry.dimension()));
        ServerPlayer target = entry.player() ? server.getPlayerList().getPlayer(entry.target()) : null;
        if (level == null || level.dimension() == TwohRealm.DIMENSION
                && (!RealmService.isOpen(level, entry.position()) || target != null && target.level() != level)) {
            return RealmService.home(server, entry.exit().orElse(null));
        }
        return new ArrivalSite(level, entry.position());
    }

    private static boolean setMode(ServerPlayer player, GameType mode) {
        return player.gameMode.getGameModeForPlayer() == mode
                || player.setGameMode(mode) && player.gameMode.getGameModeForPlayer() == mode;
    }

    private static boolean returnTo(ServerPlayer player, ArrivalSite place, Entry entry) {
        ServerLevel level = place.level();
        // A player is never left in spectator for want of a landing: the saved point stays the last resort.
        Vec3 pos = Objects.requireNonNullElse(ReturnPlaces.landing(level, place.position(),
                player.getDimensions(Pose.STANDING).makeBoundingBox(Vec3.ZERO), player.getType(), player), place.position());
        if (player.serverLevel() == level) {
            return player.teleportTo(level, pos.x(), pos.y(), pos.z(), Set.of(), entry.yaw(), entry.pitch());
        }
        player.stopRiding();
        if (player.isSleeping()) {
            player.stopSleepInBed(true, true);
        }
        if (RealmArrivalChunks.offHisBlock(player, () -> player.changeDimension(new DimensionTransition(level, pos, Vec3.ZERO,
                entry.yaw(), entry.pitch(), DimensionTransition.PLACE_PORTAL_TICKET))) != player) {
            return false;
        }
        player.setYHeadRot(entry.yaw());
        return true;
    }

    static final class Ledger extends LedgerData<Entry> {
        static final String FILE = "rotp_twoh_displaced_players";
        private static final String RECORDS = "records";
        private static final Codec<List<Entry>> CODEC = Entry.CODEC.listOf();
        private static final Factory<Ledger> FACTORY = new Factory<>(Ledger::new, Ledger::load);
        private final Map<UUID, Entry> entries = new LinkedHashMap<>();

        static Ledger get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, FILE);
        }

        @Nullable
        static Ledger find(MinecraftServer server) {
            return server.overworld().getDataStorage().get(FACTORY, FILE);
        }

        @Nullable
        private Entry byId(UUID id) {
            for (Entry entry : entries.values()) {
                if (entry.id().equals(id)) return entry;
            }
            return null;
        }

        private void put(Entry entry) {
            entries.put(entry.target(), entry);
            writeSoon();
        }

        /** The being is back. The file says so before a player is saved, or he would be a spectator again after a hard stop. */
        private void remove(Entry entry) {
            if (!entries.remove(entry.target(), entry)) return;
            givenBack(entry.id(), entry);
            writeSoon();
        }

        /** The being was not taken, or the world has it already. */
        private void drop(Entry entry) {
            if (entries.remove(entry.target(), entry)) forget(entry.id());
        }

        static Ledger load(CompoundTag tag, HolderLookup.Provider registries) {
            Ledger ledger = new Ledger();
            CODEC.parse(RegistryOps.create(NbtOps.INSTANCE, registries), tag.getList(RECORDS, CompoundTag.TAG_COMPOUND))
                    .resultOrPartial(LOGGER::warn).ifPresent(entries -> {
                        for (Entry entry : entries) {
                            // Earlier saves have only the player fields, with no creature tag.
                            boolean valid = entry.player()
                                    ? entry.mode().orElse(GameType.SPECTATOR) != GameType.SPECTATOR
                                    : entry.mode().isEmpty() && !entry.pending();
                            if (valid && entry.paid() >= 0) {
                                ledger.entries.putIfAbsent(entry.target(), entry);
                            }
                        }
                    });
            ledger.loadUnsure(tag);
            return ledger;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
            var all = new LinkedHashMap<>(entries);
            // Should the server die, a player finishes his return at his next login.
            for (Entry back : heldBack()) all.putIfAbsent(back.target(), back.player() ? back.queueRestore() : back);
            tag.put(RECORDS, CODEC.encodeStart(ops, List.copyOf(all.values())).getOrThrow());
            saveUnsure(tag);
            return tag;
        }
    }
}
