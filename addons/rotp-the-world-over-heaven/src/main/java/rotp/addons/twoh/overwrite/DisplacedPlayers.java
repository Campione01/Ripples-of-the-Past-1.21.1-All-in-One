package rotp.addons.twoh.overwrite;

import rotp.addons.twoh.StandProof;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Server-owned player erasure and its exact return point. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class DisplacedPlayers {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<LivingEntity> TRANSITIONING = Collections.newSetFromMap(new IdentityHashMap<>());
    private static Consumer<ServerPlayer> sync = player -> {};

    public record Row(UUID id, UUID targetId, String targetName, ResourceLocation dimension, Vec3 position,
                      long paidSouls, long createdGameTime) {}

    private record Entry(UUID id, UUID author, UUID target, String name, ResourceLocation dimension, Vec3 position,
                         float yaw, float pitch, GameType mode, long paid, long createdAt, boolean pending) {
        private static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Entry::id),
                UUIDUtil.CODEC.fieldOf("author").forGetter(Entry::author),
                UUIDUtil.CODEC.fieldOf("target").forGetter(Entry::target),
                Codec.STRING.fieldOf("name").forGetter(Entry::name),
                ResourceLocation.CODEC.fieldOf("dimension").forGetter(Entry::dimension),
                Vec3.CODEC.fieldOf("position").forGetter(Entry::position),
                Codec.FLOAT.fieldOf("yaw").forGetter(Entry::yaw),
                Codec.FLOAT.fieldOf("pitch").forGetter(Entry::pitch),
                GameType.CODEC.fieldOf("mode").forGetter(Entry::mode),
                Codec.LONG.fieldOf("paid").forGetter(Entry::paid),
                Codec.LONG.fieldOf("created_at").forGetter(Entry::createdAt),
                Codec.BOOL.optionalFieldOf("pending", false).forGetter(Entry::pending)
        ).apply(instance, Entry::new));

        Row row() {
            return new Row(id, target, name, dimension, position, paid, createdAt);
        }

        Entry queueRestore() {
            return new Entry(id, author, target, name, dimension, position, yaw, pitch, mode, paid, createdAt, true);
        }
    }

    private DisplacedPlayers() {}

    public static void setSync(Consumer<ServerPlayer> listener) {
        sync = Objects.requireNonNull(listener);
    }

    /** Other operation policy and the caster's payment are checked by the caller. */
    public static boolean canErase(ServerPlayer author, LivingEntity target) {
        if (!TwohConfig.enabled() || author == target || !author.isAlive() || author.isSpectator()
                || author.level() != target.level() || !target.isAlive() || target.isRemoved() || target.isSpectator()
                || target instanceof StandEntity || TRANSITIONING.contains(target)
                || target.getSelfAndPassengers().skip(1).anyMatch(Player.class::isInstance)) {
            return false;
        }
        if (target instanceof ServerPlayer player) {
            Ledger ledger = Ledger.find(player.server);
            return TwohConfig.allowPlayerErase() && (ledger == null || !ledger.entries.containsKey(player.getUUID()));
        }
        return !(target instanceof Player) && !hasProtectedCargo(target);
    }

    public static boolean hasProtectedCargo(LivingEntity target) {
        return !(target instanceof Player) && StandProof.carriesProtected(target);
    }

    public static boolean erase(ServerPlayer author, LivingEntity target, long paidSouls) {
        if (paidSouls < 0 || !canErase(author, target) || !TRANSITIONING.add(target)) {
            return false;
        }

        try {
            if (!(target instanceof ServerPlayer player)) {
                target.ejectPassengers();
                if (target.isVehicle()) {
                    return false;
                }
                target.discard();
                return target.isRemoved();
            }

            var entry = new Entry(UUID.randomUUID(), author.getUUID(), player.getUUID(),
                    player.getGameProfile().getName(), player.level().dimension().location(), player.position(),
                    player.getYRot(), player.getXRot(), player.gameMode.getGameModeForPlayer(), paidSouls,
                    player.server.overworld().getGameTime(), false);
            if (!setMode(player, GameType.SPECTATOR)) {
                setMode(player, entry.mode());
                return false;
            }
            Ledger.get(player.server).put(entry);
            return true;
        } finally {
            TRANSITIONING.remove(target);
        }
    }

    public static List<Row> rows(ServerPlayer author) {
        Ledger ledger = Ledger.find(author.server);
        return ledger == null ? List.of() : ledger.entries.values().stream()
                .filter(entry -> !entry.pending() && entry.author().equals(author.getUUID()))
                .map(Entry::row).toList();
    }

    public static boolean canRestore(ServerPlayer author, UUID id) {
        return restorable(author, Ledger.find(author.server), id) != null;
    }

    public static boolean restore(ServerPlayer author, UUID id) {
        MinecraftServer server = author.server;
        Ledger ledger = Ledger.find(server);
        Entry entry = restorable(author, ledger, id);
        if (entry == null) {
            return false;
        }
        ServerPlayer target = server.getPlayerList().getPlayer(entry.target());
        if (target == null) {
            ledger.put(entry.queueRestore());
            return true;
        }
        return restoreOnline(ledger, target, entry);
    }

    @Nullable
    /** Confirms that this spectator is still displaced by an active TWOH erasure. */
    public static boolean hasActiveErasure(ServerPlayer player) {
        Ledger ledger = Ledger.find(player.server);
        Entry entry = ledger == null ? null : ledger.entries.get(player.getUUID());
        return entry != null && !entry.pending() && player.isSpectator() && player.isAlive()
                && !player.isRemoved() && destination(player.server, entry) != null;
    }

    /** Return to Zero can restore its own caster from their erasure without a soul transaction. */
    public static java.util.Optional<UUID> restoreAfterZeroing(ServerPlayer player) {
        if (!hasActiveErasure(player)) {
            return java.util.Optional.empty();
        }
        Ledger ledger = Ledger.find(player.server);
        Entry entry = ledger.entries.get(player.getUUID());
        if (!restoreOnline(ledger, player, entry)) {
            return java.util.Optional.empty();
        }
        syncAuthor(player.server, entry);
        return java.util.Optional.of(entry.author());
    }

    private static Entry restorable(ServerPlayer author, @Nullable Ledger ledger, UUID id) {
        if (ledger == null) {
            return null;
        }
        for (Entry entry : ledger.entries.values()) {
            if (!entry.pending() && entry.id().equals(id) && entry.author().equals(author.getUUID())
                    && destination(author.server, entry) != null) {
                ServerPlayer target = author.server.getPlayerList().getPlayer(entry.target());
                if (target == null || target.isAlive() && target.isSpectator() && !TRANSITIONING.contains(target)) {
                    return entry;
                }
            }
        }
        return null;
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Ledger ledger = Ledger.find(player.server);
        Entry entry = ledger == null ? null : ledger.entries.get(player.getUUID());
        if (entry == null) {
            return;
        }
        if ((entry.pending() || expired(entry, player.server.overworld().getGameTime(),
                TwohConfig.playerStateAutoEndSeconds())) && restoreOnline(ledger, player, entry)) {
            if (!entry.pending()) {
                syncAuthor(player.server, entry);
            }
        } else if (!player.isSpectator() && TRANSITIONING.add(player)) {
            try {
                setMode(player, GameType.SPECTATOR);
            } finally {
                TRANSITIONING.remove(player);
            }
        }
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
        var due = ledger.entries.values().stream().filter(entry -> !entry.pending() && expired(entry, now, seconds))
                .toList();
        for (Entry entry : due) {
            ServerPlayer target = server.getPlayerList().getPlayer(entry.target());
            if (target == null) {
                ledger.put(entry.queueRestore());
                syncAuthor(server, entry);
            } else if (target.isSpectator() && restoreOnline(ledger, target, entry)) {
                syncAuthor(server, entry);
            }
        }
    }

    private static boolean expired(Entry entry, long now, int seconds) {
        return seconds > 0 && now - entry.createdAt() >= 20L * seconds;
    }

    private static void clearDeparted(ServerPlayer player) {
        if (player.isSpectator() || TRANSITIONING.contains(player)) {
            return;
        }
        Ledger ledger = Ledger.find(player.server);
        Entry entry = ledger == null ? null : ledger.entries.get(player.getUUID());
        if (entry != null) {
            ledger.remove(entry);
            syncAuthor(player.server, entry);
        }
    }

    private static void syncAuthor(MinecraftServer server, Entry entry) {
        ServerPlayer author = server.getPlayerList().getPlayer(entry.author());
        if (author != null) {
            sync.accept(author);
        }
    }

    private static boolean restoreOnline(Ledger ledger, ServerPlayer target, Entry entry) {
        ServerLevel destination = destination(target.server, entry);
        if (destination == null || !target.isAlive() || target.isRemoved() || !TRANSITIONING.add(target)) {
            return false;
        }

        GameType priorMode = target.gameMode.getGameModeForPlayer();
        try {
            if (!setMode(target, entry.mode()) || !returnTo(target, destination, entry)) {
                setMode(target, priorMode);
                return false;
            }
            ledger.remove(entry);
            return true;
        } finally {
            TRANSITIONING.remove(target);
        }
    }

    @Nullable
    private static ServerLevel destination(MinecraftServer server, Entry entry) {
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, entry.dimension()));
    }

    private static boolean setMode(ServerPlayer player, GameType mode) {
        return player.gameMode.getGameModeForPlayer() == mode
                || player.setGameMode(mode) && player.gameMode.getGameModeForPlayer() == mode;
    }

    private static boolean returnTo(ServerPlayer player, ServerLevel level, Entry entry) {
        Vec3 pos = entry.position();
        if (player.serverLevel() == level) {
            return player.teleportTo(level, pos.x(), pos.y(), pos.z(), Set.of(), entry.yaw(), entry.pitch());
        }
        player.stopRiding();
        if (player.isSleeping()) {
            player.stopSleepInBed(true, true);
        }
        if (player.changeDimension(new DimensionTransition(level, pos, Vec3.ZERO, entry.yaw(), entry.pitch(),
                DimensionTransition.PLACE_PORTAL_TICKET)) != player) {
            return false;
        }
        player.setYHeadRot(entry.yaw());
        return true;
    }

    static final class Ledger extends SavedData {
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

        private void put(Entry entry) {
            entries.put(entry.target(), entry);
            setDirty();
        }

        private void remove(Entry entry) {
            if (entries.remove(entry.target(), entry)) {
                setDirty();
            }
        }

        static Ledger load(CompoundTag tag, HolderLookup.Provider registries) {
            Ledger ledger = new Ledger();
            CODEC.parse(NbtOps.INSTANCE, tag.getList(RECORDS, CompoundTag.TAG_COMPOUND))
                    .resultOrPartial(LOGGER::warn).ifPresent(entries -> {
                        for (Entry entry : entries) {
                            if (entry.mode() != GameType.SPECTATOR && entry.paid() >= 0) {
                                ledger.entries.putIfAbsent(entry.target(), entry);
                            }
                        }
                    });
            return ledger;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.put(RECORDS, CODEC.encodeStart(NbtOps.INSTANCE, List.copyOf(entries.values())).getOrThrow());
            return tag;
        }
    }
}
