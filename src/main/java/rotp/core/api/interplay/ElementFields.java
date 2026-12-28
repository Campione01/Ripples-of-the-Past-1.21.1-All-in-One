package rotp.core.api.interplay;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;

/** A level attachment. Refreshing a stationary field changes its deadline without reindexing it. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class ElementFields {
    private record Key(UUID source, Element element) {}
    private static final class Entry {
        ElementField field;
        long until;
        Entry(ElementField field, long until) { this.field = field; this.until = until; }
    }
    // A radius can come from a config without an upper bound: a wider field is checked directly, never indexed.
    private static final long MAX_INDEXED_CHUNKS = 1024;
    private final Map<Key, Entry> active = new HashMap<>();
    private final Long2ObjectOpenHashMap<Map<Key, Entry>> chunks = new Long2ObjectOpenHashMap<>();
    private final Map<Key, Entry> wide = new LinkedHashMap<>();
    List<ElementField> moisture = List.of();

    void put(UUID source, ElementField field, long until) {
        Key key = new Key(source, field.element());
        Entry old = active.get(key);
        if (old != null && old.field.equals(field)) {
            old.until = until;
            return;
        }
        if (old != null) index(key, old, false);
        Entry next = new Entry(field, until);
        active.put(key, next);
        index(key, next, true);
    }

    void clear(UUID source, Element element) {
        Key key = new Key(source, element);
        Entry old = active.remove(key);
        if (old != null) index(key, old, false);
    }

    private void index(Key key, Entry entry, boolean add) {
        Vec3 c = entry.field.center();
        double r = entry.field.radius();
        // In doubles: past the int range, Mth.floor wraps and a huge square would become one far chunk.
        double width = Math.max(0, Math.floor((c.x + r) / 16) - Math.floor((c.x - r) / 16) + 1);
        double depth = Math.max(0, Math.floor((c.z + r) / 16) - Math.floor((c.z - r) / 16) + 1);
        if (width * depth > MAX_INDEXED_CHUNKS) {
            if (add) wide.put(key, entry);
            else wide.remove(key);
            return;
        }
        int x0 = SectionPos.blockToSectionCoord(c.x - r), z0 = SectionPos.blockToSectionCoord(c.z - r);
        int x1 = SectionPos.blockToSectionCoord(c.x + r), z1 = SectionPos.blockToSectionCoord(c.z + r);
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                long chunk = ChunkPos.asLong(x, z);
                if (add) chunks.computeIfAbsent(chunk, ignored -> new LinkedHashMap<>()).put(key, entry);
                else {
                    var bucket = chunks.get(chunk);
                    bucket.remove(key);
                    if (bucket.isEmpty()) chunks.remove(chunk);
                }
            }
        }
    }

    boolean contains(Level level, double x, double y, double z, Element element) {
        if (level.isClientSide() && element == Element.WATER) {
            for (ElementField field : moisture) if (field.contains(x, y, z)) return true;
            return false;
        }
        var bucket = chunks.get(ChunkPos.asLong(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z)));
        if (bucket != null) {
            for (Entry entry : bucket.values()) {
                if (holds(entry, level, x, y, z, element)) return true;
            }
        }
        for (Entry entry : wide.values()) {
            if (holds(entry, level, x, y, z, element)) return true;
        }
        return false;
    }

    private static boolean holds(Entry entry, Level level, double x, double y, double z, Element element) {
        return entry.field.element() == element && entry.until > level.getGameTime() && entry.field.contains(x, y, z);
    }

    private static boolean reaches(ElementField field, ChunkPos chunk) {
        Vec3 c = field.center();
        double r = field.radius();
        return Math.floor((c.x - r) / 16) <= chunk.x && chunk.x <= Math.floor((c.x + r) / 16)
                && Math.floor((c.z - r) / 16) <= chunk.z && chunk.z <= Math.floor((c.z + r) / 16);
    }

    @SubscribeEvent
    public static void afterTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.hasData(ModDataAttachmentTypes.ELEMENT_FIELDS.get())) return;
        var fields = level.getData(ModDataAttachmentTypes.ELEMENT_FIELDS.get());
        fields.active.entrySet().removeIf(item -> {
            if (level.getGameTime() < item.getValue().until) return false;
            fields.index(item.getKey(), item.getValue(), false);
            return true;
        });
        for (ServerPlayer player : level.players()) fields.updateMoisture(player);
    }

    // A portal or a respawn gives the client a level without rain, which this server may never tick for the player.
    @SubscribeEvent
    public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        resetMoisture(event.getEntity());
    }

    @SubscribeEvent
    public static void respawned(PlayerEvent.PlayerRespawnEvent event) {
        resetMoisture(event.getEntity());
    }

    private static void resetMoisture(Player entity) {
        if (entity instanceof ServerPlayer player && player.connection != null) {
            var dry = new MoisturePayload(player.level().dimension(), List.of());
            player.setData(ModDataAttachmentTypes.LOCAL_MOISTURE.get(), dry);
            PacketDistributor.sendToPlayer(player, dry);
        }
    }

    // Only send geometry changes to players inside the affected chunks. Timers remain authoritative here.
    private void updateMoisture(ServerPlayer player) {
        ChunkPos here = player.chunkPosition();
        var nearby = chunks.get(here.toLong());
        List<ElementField> now = Stream.concat(nearby == null ? Stream.empty() : nearby.values().stream(),
                        wide.values().stream().filter(entry -> reaches(entry.field, here)))
                .map(entry -> entry.field).filter(field -> field.element() == Element.WATER).toList();
        var previous = player.getExistingData(ModDataAttachmentTypes.LOCAL_MOISTURE.get()).orElse(null);
        if (now.isEmpty() && previous == null) return;
        var next = new MoisturePayload(player.level().dimension(), now);
        if (!next.equals(previous)) {
            player.setData(ModDataAttachmentTypes.LOCAL_MOISTURE.get(), next);
            PacketDistributor.sendToPlayer(player, next);
        }
    }
}
