package rotp.addons.rokakaka;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.api.time.event.RewindAppliedEvent;

final class RokakakaHistoryParticipant implements HistoryParticipant {
    static final ResourceLocation RETURN_TO_ZERO = ResourceLocation.fromNamespaceAndPath(
            "geraddon", "return_to_zero");
    private static final ResourceLocation MANDOM = ResourceLocation.fromNamespaceAndPath(
            "rotp_mandom", "time_rewind");
    // A whole-world rewind reports the entire level as its region. Section lookups over that span cost more than a scan.
    private static final double REGIONAL_SPAN = 4096;
    // Mandom returns a mob to where it stood seconds ago, which can lie a little outside the region it reports.
    private static final double REGIONAL_MARGIN = 64;

    private RokakakaHistoryParticipant() {}

    static void register() {
        HistoryParticipants.register(new RokakakaHistoryParticipant());
        NeoForge.EVENT_BUS.addListener(RokakakaHistoryParticipant::afterWorldRewind);
        NeoForge.EVENT_BUS.addListener(RokakakaHistoryParticipant::afterRewind);
    }

    @Override
    public ResourceLocation id() {
        return RokakakaAddon.id("rokakaka_history");
    }

    @Override
    public void afterPlayerRestored(ServerPlayer player, HistorySession session, RewindRequest request) {
        WallEyesFusionState.reconcile(player);
        RokakakaState.snapshot(player);
    }

    private static void afterWorldRewind(WorldRewindEvent.Post event) {
        // The inventory and pairing came back together. Game time and absolute deadlines keep advancing.
        Pairings.rebuild(event.getServer());
    }

    private static void afterRewind(RewindAppliedEvent event) {
        ServerLevel level = event.getLevel();
        boolean zero = RETURN_TO_ZERO.equals(event.getSource());
        if (zero || MANDOM.equals(event.getSource())) {
            reconcileSacrifices(level, event.getRewindPoint(), zero, zero ? backAtZero(event) : Set.of());
        }
        AABB region = event.getRegion();
        Set<Entity> reached = new LinkedHashSet<>();
        if (region.getXsize() > REGIONAL_SPAN || region.getZsize() > REGIONAL_SPAN) {
            Pairings.rebuild(level.getServer());
            level.getAllEntities().forEach(reached::add);
        } else {
            var inside = level.getEntitiesOfClass(LivingEntity.class, region.inflate(REGIONAL_MARGIN));
            Pairings.reconcile(level, region, inside);
            reached.addAll(inside);
            // Mandom restores players' attachments but not their attributes. Players are few.
            reached.addAll(level.players());
        }
        var empty = new RokakakaState();
        for (Entity entity : reached) {
            if (!(entity instanceof LivingEntity living)) continue;
            if (living instanceof ServerPlayer restored) {
                WallEyesFusionState.reconcile(restored);
            }
            // In-place restores can drop an attachment while leaving its transient modifiers behind.
            if (RokakakaState.peek(living) == null) StoneAttributes.apply(living, empty);
            if (living instanceof ServerPlayer || !level.getChunkSource().chunkMap.getPlayersWatching(living).isEmpty()) {
                // Trackers need the empty state too.
                RokakakaState.snapshot(living);
            } else {
                Penalties.apply(living);
            }
        }
    }

    // Whoever has logged off, or went back into another level, was restored as well: only the open session names them.
    private static Set<UUID> backAtZero(RewindAppliedEvent event) {
        ServerLevel level = event.getLevel();
        Rewinder rewinder = event.asRewinder();
        Set<UUID> back = new HashSet<>();
        for (HistorySession session : WorldHistory.sessions(level.getServer())) {
            if (session instanceof WholeWorldSession zero && RETURN_TO_ZERO.equals(zero.source())
                    && Objects.equals(zero.owner(), rewinder.user())) {
                back.addAll(zero.playersReached());
            }
        }
        back.removeIf(id -> TimeImmunities.exemptFromRewind(level, id, event.getRewindPoint(), rewinder));
        return back;
    }

    // A failed commit replays the inverse player snapshot but never posts RewindAppliedEvent.
    // Wait for that event before touching records outside the player's journal.
    private static void reconcileSacrifices(ServerLevel level, long point, boolean zero, Set<UUID> back) {
        RokakakaWorldData data = RokakakaWorldData.get(level.getServer());
        var records = data.sacrifices.entrySet().iterator();
        while (records.hasNext()) {
            var entry = records.next();
            var record = entry.getValue();
            if (!record.dimension().equals(level.dimension()) || record.fusedGameTime() <= point) {
                continue;
            }
            if (level.getEntity(record.survivor()) instanceof ServerPlayer survivor) {
                var fusion = WallEyesFusionState.get(survivor);
                if (!fusion.fused || fusion.fusedGameTime < record.fusedGameTime()) {
                    records.remove();
                    data.setDirty();
                    continue;
                }
            } else if (back.contains(record.survivor())) {
                records.remove();
                data.setDirty();
                continue;
            }
            // Whoever was not restored keeps the fusion. A second fusion also keeps the first sacrifice.
            if (zero && level.getEntity(entry.getKey()) instanceof LivingEntity victim
                    && !(victim instanceof Player) && victim.isAlive()
                    && record.type().equals(BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()))) {
                victim.discard();
            }
        }
    }
}
