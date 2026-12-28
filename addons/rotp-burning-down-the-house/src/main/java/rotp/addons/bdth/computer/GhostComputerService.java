package rotp.addons.bdth.computer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import javax.annotation.Nullable;

import com.mojang.datafixers.util.Either;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.entity.GhostObjectEntity;
import rotp.addons.bdth.ghost.GhostUtil;
import rotp.addons.bdth.item.GhostComputerItem;
import rotp.addons.bdth.network.BdthPayloads;
import rotp.core.api.world.DimensionNames;
import rotp.core.powersystem.standpower.StandPower;

/**
 * The ghost computer's answers. A query is answered only inside a computer session: the sender opened the computer
 * by using it, still holds it in that hand in the same dimension and can touch ghosts. Answers fit the donor's screen.
 * The structure search checks a bounded number of candidates each tick and requests only structure starts.
 */
@EventBusSubscriber(modid = BdthAddon.MOD_ID)
public final class GhostComputerService {
    public static final int MAX_QUERY_LENGTH = 64;
    public static final int MAX_LINES = 11;
    public static final double STAND_SCAN_RANGE = 128.0;
    public static final double GHOST_SCAN_RANGE = 64.0;
    public static final int GHOST_ENTRIES = 5;
    public static final int STRUCTURE_SEARCH_CHUNKS = 50;
    public static final long STRUCTURE_COOLDOWN_TICKS = 200L;
    public static final long QUERY_INTERVAL_TICKS = 4L;
    private static final int STRUCTURE_CANDIDATES_PER_TICK = 8;
    private static final ChunkStatus STRUCTURE_STATUS = ChunkStatus.STRUCTURE_STARTS;
    private static final int STRUCTURE_TICKET_LEVEL = ChunkLevel.byStatus(STRUCTURE_STATUS);
    private static final int STRUCTURE_TICKET_DISTANCE = ChunkLevel.byStatus(ChunkStatus.FULL) - STRUCTURE_TICKET_LEVEL;
    private static final TicketType<UUID> STRUCTURE_TICKET = TicketType.create("bdth_structure_search", UUID::compareTo);

    /** The 1.16 structure names the donor's command took, to the 1.21 structures they became. */
    private static final Map<String, Either<ResourceKey<Structure>, TagKey<Structure>>> STRUCTURES = new LinkedHashMap<>();
    static {
        key("bastion_remnant", "bastion_remnant");
        key("buried_treasure", "buried_treasure");
        key("desert_pyramid", "desert_pyramid");
        key("endcity", "end_city");
        key("fortress", "fortress");
        key("igloo", "igloo");
        key("jungle_pyramid", "jungle_pyramid");
        key("mansion", "mansion");
        tag("mineshaft", "mineshaft");
        key("monument", "monument");
        key("nether_fossil", "nether_fossil");
        tag("ocean_ruin", "ocean_ruin");
        key("pillager_outpost", "pillager_outpost");
        tag("ruined_portal", "ruined_portal");
        tag("shipwreck", "shipwreck");
        key("stronghold", "stronghold");
        key("swamp_hut", "swamp_hut");
        tag("village", "village");
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final Map<UUID, Long> LAST_STRUCTURE_SEARCH = new HashMap<>();
    private static final LinkedHashMap<UUID, StructureSearch> STRUCTURE_SEARCHES = new LinkedHashMap<>();

    private GhostComputerService() {}

    private static void key(String name, String path) {
        STRUCTURES.put(name, Either.left(ResourceKey.create(Registries.STRUCTURE, ResourceLocation.withDefaultNamespace(path))));
    }

    private static void tag(String name, String path) {
        STRUCTURES.put(name, Either.right(TagKey.create(Registries.STRUCTURE, ResourceLocation.withDefaultNamespace(path))));
    }

    public static void openSession(ServerPlayer player, InteractionHand hand) {
        cancelStructureSearch(player.getUUID());
        SESSIONS.put(player.getUUID(), new Session(hand, player.level().dimension(), Long.MIN_VALUE));
    }

    public static void endSession(UUID player) {
        SESSIONS.remove(player);
        LAST_STRUCTURE_SEARCH.remove(player);
        cancelStructureSearch(player);
    }

    public static void clear() {
        SESSIONS.clear();
        LAST_STRUCTURE_SEARCH.clear();
        STRUCTURE_SEARCHES.values().forEach(StructureSearch::releaseChunk);
        STRUCTURE_SEARCHES.clear();
    }

    /** Whether the sender is at a computer he may use now. */
    public static boolean hasLiveSession(ServerPlayer player) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null) {
            return false;
        }
        boolean live = player.isAlive() && !player.isSpectator() && GhostUtil.canTouchGhosts(player)
                && player.level().dimension() == session.dimension
                && player.getItemInHand(session.hand).getItem() instanceof GhostComputerItem;
        if (!live) {
            SESSIONS.remove(player.getUUID());
            cancelStructureSearch(player.getUUID());
        }
        return live;
    }

    /** Handles one query from the network; returns false when it was refused without an answer. */
    public static boolean handleQuery(ServerPlayer player, String rawQuery) {
        if (rawQuery.length() > MAX_QUERY_LENGTH || !hasLiveSession(player)) {
            return false;
        }
        Session session = SESSIONS.get(player.getUUID());
        long now = player.level().getGameTime();
        if (session.lastQuery != Long.MIN_VALUE && now - session.lastQuery < QUERY_INTERVAL_TICKS) {
            sendResult(player, List.of(Component.translatable("computer.burningdownthehouse.too_fast")));
            return true;
        }
        SESSIONS.put(player.getUUID(), new Session(session.hand, session.dimension, now));
        sendResult(player, answer(player, rawQuery));
        return true;
    }

    private static void sendResult(ServerPlayer player, List<Component> lines) {
        PacketDistributor.sendToPlayer(player, new BdthPayloads.ComputerResult(lines));
    }

    public static List<Component> answer(ServerPlayer player, String rawQuery) {
        String query = rawQuery.trim().toLowerCase(Locale.ROOT);
        String[] parts = query.split("\\s+", 2);
        String argument = parts.length > 1 ? parts[1] : "";
        List<Component> lines = new ArrayList<>();
        switch (parts[0]) {
            case "help" -> lines.add(Component.translatable("computer.burningdownthehouse.help"));
            case "players" -> listPlayers(player, lines);
            case "stand" -> standOf(player, argument, lines);
            case "ghosts" -> nearbyGhosts(player, lines);
            case "structure" -> findStructure(player, argument, lines);
            case "time" -> lines.add(Component.translatable("computer.burningdownthehouse.time", player.level().getDayTime() % 24000L));
            default -> lines.add(Component.translatable("computer.burningdownthehouse.unknown", rawQuery.trim())
                    .withStyle(ChatFormatting.RED));
        }
        return lines.size() > MAX_LINES ? new ArrayList<>(lines.subList(0, MAX_LINES)) : lines;
    }

    private static void listPlayers(ServerPlayer asker, List<Component> lines) {
        for (ServerPlayer other : asker.server.getPlayerList().getPlayers()) {
            if (lines.size() >= MAX_LINES) break;
            lines.add(playerLine(other.getGameProfile().getName(), other.level().dimension().location()));
        }
    }

    /** A player and the dimension he is in, by its name. */
    public static Component playerLine(String player, ResourceLocation dimension) {
        return Component.literal(player + " - ").append(DimensionNames.withMod(dimension));
    }

    private static void standOf(ServerPlayer asker, String name, List<Component> lines) {
        ServerPlayer target = asker.server.getPlayerList().getPlayerByName(name);
        if (target == null || target.level() != asker.level() || target.distanceToSqr(asker) > STAND_SCAN_RANGE * STAND_SCAN_RANGE) {
            lines.add(Component.translatable("computer.burningdownthehouse.no_player"));
            return;
        }
        StandPower power = StandPower.get(target);
        if (power == null) {
            return;
        }
        if (power.hasPower()) {
            lines.add(Component.translatable("computer.burningdownthehouse.stand", target.getName(), power.getPowerType().name.get()));
        }
        else {
            lines.add(Component.translatable("computer.burningdownthehouse.no_stand", target.getName()));
        }
    }

    private static void nearbyGhosts(ServerPlayer asker, List<Component> lines) {
        List<GhostObjectEntity> ghosts = asker.level().getEntitiesOfClass(GhostObjectEntity.class,
                asker.getBoundingBox().inflate(GHOST_SCAN_RANGE));
        if (ghosts.isEmpty()) {
            lines.add(Component.translatable("computer.burningdownthehouse.no_ghosts"));
            return;
        }
        ghosts.sort((a, b) -> Double.compare(a.distanceToSqr(asker), b.distanceToSqr(asker)));
        for (GhostObjectEntity ghost : ghosts.subList(0, Math.min(GHOST_ENTRIES, ghosts.size()))) {
            BlockPos pos = ghost.blockPosition();
            lines.add(Component.translatable("computer.burningdownthehouse.ghost_entry", ghost.getStack().getDisplayName(),
                    pos.getX(), pos.getY(), pos.getZ()));
        }
    }

    private static void findStructure(ServerPlayer asker, String name, List<Component> lines) {
        Either<ResourceKey<Structure>, TagKey<Structure>> wanted = STRUCTURES.get(name);
        ServerLevel level = asker.serverLevel();
        HolderSet<Structure> structures = wanted != null ? resolve(level, wanted) : null;
        if (structures == null) {
            lines.add(Component.translatable("computer.burningdownthehouse.structure_unknown", String.join(", ", STRUCTURES.keySet())));
            return;
        }
        if (GhostUtil.isInGhostRoom(asker)) {
            lines.add(Component.translatable("computer.burningdownthehouse.structure_ghost_room"));
            return;
        }
        UUID playerId = asker.getUUID();
        StructureSearch pending = STRUCTURE_SEARCHES.get(playerId);
        if (pending != null) {
            lines.add(searching(pending.name));
            return;
        }
        long now = level.getGameTime();
        Long last = LAST_STRUCTURE_SEARCH.get(playerId);
        if (last != null && now - last < STRUCTURE_COOLDOWN_TICKS) {
            lines.add(Component.translatable("computer.burningdownthehouse.busy"));
            return;
        }
        ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
        Map<StructurePlacement, List<Structure>> placements = new LinkedHashMap<>();
        for (Holder<Structure> holder : structures) {
            for (StructurePlacement placement : state.getPlacementsForStructure(holder)) {
                if (placement instanceof ConcentricRingsStructurePlacement || placement instanceof RandomSpreadStructurePlacement) {
                    placements.computeIfAbsent(placement, ignored -> new ArrayList<>()).add(holder.value());
                }
            }
        }
        LAST_STRUCTURE_SEARCH.put(playerId, now);
        if (placements.isEmpty()) {
            lines.add(Component.translatable("computer.burningdownthehouse.structure_none", name));
            return;
        }
        STRUCTURE_SEARCHES.put(playerId, new StructureSearch(asker, level, state, name, placements));
        lines.add(searching(name));
    }

    private static Component searching(String name) {
        return Component.translatable("computer.burningdownthehouse.structure_searching",
                Component.translatable("computer.burningdownthehouse.structure." + name));
    }

    @SubscribeEvent
    public static void tickStructureSearches(ServerTickEvent.Post event) {
        for (StructureSearch search : List.copyOf(STRUCTURE_SEARCHES.values())) {
            if (search.level.getServer() != event.getServer()) {
                continue;
            }
            ServerPlayer player = search.player;
            if (event.getServer().getPlayerList().getPlayer(player.getUUID()) != player || player.hasDisconnected()
                    || player.level() != search.level || !hasLiveSession(player)) {
                cancelStructureSearch(player.getUUID());
            }
        }
        var next = STRUCTURE_SEARCHES.firstEntry();
        if (next != null && next.getValue().level.getServer() == event.getServer()) {
            StructureSearch search = next.getValue();
            Component result = search.advance();
            if (result == null) {
                STRUCTURE_SEARCHES.putLast(next.getKey(), search);
            }
            else {
                cancelStructureSearch(next.getKey());
                sendResult(search.player, List.of(result));
            }
        }
    }

    @SubscribeEvent
    public static void stopStructureSearches(ServerStoppingEvent event) {
        for (StructureSearch search : List.copyOf(STRUCTURE_SEARCHES.values())) {
            if (search.level.getServer() == event.getServer()) {
                cancelStructureSearch(search.player.getUUID());
            }
        }
    }

    private static void cancelStructureSearch(UUID playerId) {
        StructureSearch search = STRUCTURE_SEARCHES.remove(playerId);
        if (search != null) {
            search.releaseChunk();
        }
    }

    @Nullable
    private static HolderSet<Structure> resolve(Level level, Either<ResourceKey<Structure>, TagKey<Structure>> wanted) {
        Registry<Structure> registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        Optional<HolderSet<Structure>> set = wanted.map(
                key -> registry.getHolder(key).<HolderSet<Structure>>map(holder -> HolderSet.direct(holder)),
                tag -> registry.getTag(tag).<HolderSet<Structure>>map(named -> named));
        return set.orElse(null);
    }

    private record Session(InteractionHand hand, ResourceKey<Level> dimension, long lastQuery) {}

    private record Candidate(ChunkPos chunk, StructurePlacement placement, List<Structure> structures, BlockPos locatePos) {
        Candidate(ChunkPos chunk, StructurePlacement placement, List<Structure> structures) {
            this(chunk, placement, structures, placement.getLocatePos(chunk));
        }
    }

    private static final class StructureSearch {
        private final ServerPlayer player;
        private final ServerLevel level;
        private final ChunkGeneratorStructureState state;
        private final String name;
        private final BlockPos origin;
        private final ChunkPos originChunk;
        private final Map<StructurePlacement, List<Structure>> placements;
        private final boolean hasSpreadPlacement;
        private Iterator<Candidate> candidates = Collections.emptyIterator();
        private int ring = -1;
        @Nullable private Candidate pendingChunk;
        @Nullable private CompletableFuture<ChunkResult<ChunkAccess>> pendingLoad;
        @Nullable private BlockPos concentricResult;

        StructureSearch(ServerPlayer player, ServerLevel level, ChunkGeneratorStructureState state, String name,
                Map<StructurePlacement, List<Structure>> placements) {
            this.player = player;
            this.level = level;
            this.state = state;
            this.name = name;
            this.origin = player.blockPosition();
            this.originChunk = new ChunkPos(origin);
            this.placements = placements;
            this.hasSpreadPlacement = placements.keySet().stream().anyMatch(RandomSpreadStructurePlacement.class::isInstance);
        }

        @Nullable
        Component advance() {
            var chunks = level.getChunkSource();
            for (int checked = 0; checked < STRUCTURE_CANDIDATES_PER_TICK; ++checked) {
                Candidate candidate = pendingChunk;
                if (candidate == null) {
                    if (!candidates.hasNext()) {
                        if (ring >= 0 && (!hasSpreadPlacement || ring > STRUCTURE_SEARCH_CHUNKS)) {
                            return result(concentricResult);
                        }
                        candidates = candidatesAtRing(ring++).iterator();
                        continue;
                    }
                    candidate = candidates.next();
                }
                ChunkHolder holder = chunks.chunkMap.getVisibleChunkIfPresent(candidate.chunk().toLong());
                ChunkAccess chunk = holder != null ? holder.getChunkIfPresent(STRUCTURE_STATUS) : null;
                if (chunk == null) {
                    if (pendingChunk == null) {
                        if (!candidate.placement().isStructureChunk(state, candidate.chunk().x, candidate.chunk().z)) {
                            continue;
                        }
                        pendingChunk = candidate;
                        chunks.addRegionTicket(STRUCTURE_TICKET, candidate.chunk(), STRUCTURE_TICKET_DISTANCE, player.getUUID());
                        return null;
                    }
                    if (pendingLoad == null && holder != null && holder.getTicketLevel() <= STRUCTURE_TICKET_LEVEL) {
                        // The native holder schedules this stage; later ticks only poll completed chunk data.
                        pendingLoad = holder.scheduleChunkGenerationTask(STRUCTURE_STATUS, chunks.chunkMap);
                    }
                    var loaded = pendingLoad != null ? pendingLoad.getNow(null) : null;
                    if (loaded == null) {
                        return null;
                    }
                    chunk = loaded.orElse(null);
                    if (chunk == null) {
                        return Component.translatable("computer.burningdownthehouse.structure_search_unavailable");
                    }
                }
                releaseChunk();
                for (Structure structure : candidate.structures()) {
                    StructureStart start = chunk.getStartForStructure(structure);
                    if (start != null && start.isValid()) {
                        BlockPos found = candidate.placement().getLocatePos(start.getChunkPos());
                        if (candidate.placement() instanceof ConcentricRingsStructurePlacement) {
                            concentricResult = found;
                            candidates = Collections.emptyIterator();
                            break;
                        }
                        return result(concentricResult == null || origin.distSqr(found) < origin.distSqr(concentricResult)
                                ? found : concentricResult);
                    }
                }
            }
            return null;
        }

        private List<Candidate> candidatesAtRing(int radius) {
            List<Candidate> next = new ArrayList<>();
            for (var entry : placements.entrySet()) {
                if (radius < 0 && entry.getKey() instanceof ConcentricRingsStructurePlacement placement) {
                    List<ChunkPos> positions = state.getRingPositionsFor(placement);
                    if (positions != null) {
                        for (ChunkPos pos : positions) {
                            next.add(new Candidate(pos, placement, entry.getValue()));
                        }
                    }
                }
                else if (radius >= 0 && entry.getKey() instanceof RandomSpreadStructurePlacement placement) {
                    for (int x = -radius; x <= radius; ++x) {
                        addSpreadCandidate(next, placement, entry.getValue(), x, -radius);
                        if (radius != 0) {
                            addSpreadCandidate(next, placement, entry.getValue(), x, radius);
                        }
                    }
                    for (int z = -radius + 1; z < radius; ++z) {
                        addSpreadCandidate(next, placement, entry.getValue(), -radius, z);
                        addSpreadCandidate(next, placement, entry.getValue(), radius, z);
                    }
                }
            }
            next.sort(Comparator.comparingDouble(candidate -> origin.distSqr(candidate.locatePos())));
            return next;
        }

        private void addSpreadCandidate(List<Candidate> next, RandomSpreadStructurePlacement placement,
                List<Structure> structures, int x, int z) {
            ChunkPos pos = placement.getPotentialStructureChunk(state.getLevelSeed(),
                    originChunk.x + x * placement.spacing(), originChunk.z + z * placement.spacing());
            next.add(new Candidate(pos, placement, structures));
        }

        private Component result(@Nullable BlockPos found) {
            return found != null
                    ? Component.translatable("computer.burningdownthehouse.structure_found", name, found.getX(), found.getZ())
                    : Component.translatable("computer.burningdownthehouse.structure_none", name);
        }

        private void releaseChunk() {
            if (pendingChunk != null) {
                level.getChunkSource().removeRegionTicket(STRUCTURE_TICKET, pendingChunk.chunk(), STRUCTURE_TICKET_DISTANCE, player.getUUID());
                pendingChunk = null;
                pendingLoad = null;
            }
        }
    }
}
