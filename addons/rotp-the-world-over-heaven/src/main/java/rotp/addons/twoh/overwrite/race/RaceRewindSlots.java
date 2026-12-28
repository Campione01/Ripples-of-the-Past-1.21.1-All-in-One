package rotp.addons.twoh.overwrite.race;

import java.nio.file.Files;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;

import org.jetbrains.annotations.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.rollback.AtomicRollbackJournal;

/**
 * Restores an active race type for holders returned by the core when a whole-world rewind actually displaces its native slot.
 * Whoever is as he was at the mark after that gets the record of that time back as well, so that it can still be undone.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class RaceRewindSlots implements HistoryParticipant {
    private static final ResourceLocation ID = TheWorldOverHeavenAddon.id("race_archives");
    private static final Map<MinecraftServer, Pending> REWINDS = new WeakHashMap<>();

    private static final class Pending {
        private final UUID session;
        private final Map<UUID, UUID> rewriteByHolder = new HashMap<>();
        /** The holders before the rewind. Whom it puts back is another object after it. */
        private final Map<UUID, LivingEntity> before = new HashMap<>();
        /** Whom it has put back. The level does not find a creature in a chunk that is not loaded. */
        private final Map<UUID, LivingEntity> returned = new HashMap<>();
        private RaceArchives marked = new RaceArchives();

        private Pending(UUID session) { this.session = session; }
    }

    private RaceRewindSlots() {}

    static void register() { HistoryParticipants.register(new RaceRewindSlots()); }

    @Override public ResourceLocation id() { return ID; }

    @Override public @Nullable CompoundTag captureAtMark(MinecraftServer server, HistorySession session) {
        var archives = RaceArchives.existing(server);
        return archives == null ? null : archives.saveActive();
    }

    @SubscribeEvent
    public static void beforeWorldRewind(WorldRewindEvent.Pre event) {
        var server = event.getServer();
        var pending = new Pending(event.getSession().id());
        var archives = RaceArchives.existing(server);
        if (archives != null) {
            for (UUID id : archives.activeHolders()) {
                if (event.getRequest().untouched().contains(id)) continue;
                var target = live(server, id);
                if (target != null) pending.before.put(id, target);
                if (target != null && !withinRewind(event, target)) continue;
                archives.view(id).rewrite().filter(row -> row.installed().isPresent()
                        && (target == null || Objects.equals(row.current(), RaceChange.current(target))))
                        .ifPresent(row -> pending.rewriteByHolder.put(id, row.id()));
            }
        }
        REWINDS.put(server, pending);
    }

    /** Comes after the event and before anything is put back. */
    @Override public @Nullable AtomicRollbackJournal.Entry prepareRestore(MinecraftServer server, HistorySession session,
            @Nullable CompoundTag marked, RewindRequest request) {
        var pending = REWINDS.get(server);
        if (marked == null || pending == null || !pending.session.equals(session.id())) return null;
        pending.marked = RaceArchives.load(marked, server.registryAccess());
        for (UUID id : pending.marked.activeHolders()) {
            var target = live(server, id);
            if (target != null) pending.before.put(id, target);
        }
        return null;
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || !(event.getEntity() instanceof LivingEntity target)) return;
        var pending = REWINDS.get(level.getServer());
        if (pending != null) pending.returned.put(target.getUUID(), target);
    }

    @SubscribeEvent
    public static void afterWorldRewind(WorldRewindEvent.Post event) {
        var server = event.getServer();
        var pending = REWINDS.get(server);
        if (pending == null || !pending.session.equals(event.getSession().id())) return;
        try {
            var archives = RaceArchives.existing(server);
            if (archives == null) return;
            var holders = new HashSet<>(archives.activeHolders());
            holders.addAll(pending.marked.activeHolders());
            holders.removeAll(event.getRequest().untouched());
            for (UUID holder : holders) {
                var found = live(server, holder);
                var target = found != null ? found : pending.returned.get(holder);
                // A player who is away gets the data of the mark as well, when he comes back. An absent creature was left alone.
                boolean putBack = target == null ? isPlayer(server, holder)
                        : !target.isRemoved() && target != pending.before.get(holder);
                if (putBack && !resume(archives, pending, holder, target)) archives.rewindTo(pending.marked, holder);
            }
        } finally { REWINDS.remove(server); }
    }

    private static boolean resume(RaceArchives archives, Pending pending, UUID holder, @Nullable LivingEntity target) {
        return target != null && target.isAlive() && archives.view(holder).rewrite()
                .filter(row -> row.id().equals(pending.rewriteByHolder.get(holder)) && RaceChange.resumeRewoundSlot(target, row))
                .isPresent();
    }

    private static boolean isPlayer(MinecraftServer server, UUID id) {
        return Files.exists(server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(id + ".dat"));
    }

    static boolean inProgress(MinecraftServer server) { return REWINDS.containsKey(server); }

    @SubscribeEvent
    public static void endTick(ServerTickEvent.Post event) {
        // The core emits Pre and Post synchronously. A failed rewind may not emit Post.
        REWINDS.remove(event.getServer());
    }

    private static boolean withinRewind(WorldRewindEvent event, LivingEntity target) {
        return target instanceof Player || event.getSession().reaches(target.level().dimension(), target.chunkPosition());
    }

    private static @Nullable LivingEntity live(MinecraftServer server, UUID id) {
        var player = server.getPlayerList().getPlayer(id);
        if (player != null) return player;
        for (var level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof LivingEntity living) return living;
        }
        return null;
    }
}
