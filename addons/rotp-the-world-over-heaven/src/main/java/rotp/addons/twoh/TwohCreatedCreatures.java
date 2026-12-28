package rotp.addons.twoh;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import rotp.core.api.history.HistoryPreservation;

/** Counts creatures created by each author, including creatures in unloaded chunks. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class TwohCreatedCreatures extends SavedData {
    private static final String NAME = "rotp_twoh_created_creatures";
    private static final Factory<TwohCreatedCreatures> FACTORY =
            new Factory<>(TwohCreatedCreatures::new, TwohCreatedCreatures::load, null);

    private final Map<UUID, UUID> authorsByCreature = new HashMap<>();

    private TwohCreatedCreatures() {}

    /** A creature stands as created when others take the world back, so it goes on counting. */
    static void registerForHistory() {
        HistoryPreservation.keepWorldData(NAME);
    }

    static boolean atLimit(ServerPlayer author) {
        int limit = TwohConfig.value(TwohConfig.MAX_CREATED_ENTITIES_PER_AUTHOR);
        if (limit <= 0) return true;
        var server = author.serverLevel().getServer();
        int count = 0;
        for (var entry : get(server).authorsByCreature.entrySet()) {
            if (entry.getValue().equals(author.getUUID()) && countsTowardLimit(server, entry.getKey())) {
                count++;
                if (count >= limit) return true;
            }
        }
        return false;
    }

    private static boolean countsTowardLimit(MinecraftServer server, UUID id) {
        for (var level : server.getAllLevels()) {
            var entity = level.getEntity(id);
            if (entity != null) return entity.isAlive();
        }
        // An unloaded creature still occupies a slot. Only its destruction releases it.
        return true;
    }

    static void record(LivingEntity created, UUID author) {
        if (!(created.level() instanceof ServerLevel level)) return;
        TwohSoulEnergy.markCreated(created, author);
        get(level.getServer()).remember(created.getUUID(), author);
    }

    private void remember(UUID creature, UUID author) {
        if (!author.equals(authorsByCreature.put(creature, author))) {
            setDirty();
        }
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof LivingEntity creature)) return;
        TwohSoulEnergy.createdBy(creature).ifPresent(author -> {
            var server = level.getServer();
            var data = get(server);
            UUID id = creature.getUUID();
            if (author.equals(data.authorsByCreature.get(id))) return;

            // Count marked bodies restored by revive or history only after a successful join.
            server.tell(new TickTask(server.getTickCount(), () -> {
                if (creature.isAlive() && level.getEntity(id) == creature) data.remember(id, author);
            }));
        });
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof LivingEntity creature)) return;
        var reason = creature.getRemovalReason();
        if (reason == null || !reason.shouldDestroy() || TwohSoulEnergy.createdBy(creature).isEmpty()) return;
        var data = get(level.getServer());
        if (data.authorsByCreature.remove(creature.getUUID()) != null) {
            data.setDirty();
        }
    }

    private static TwohCreatedCreatures get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    private static TwohCreatedCreatures load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new TwohCreatedCreatures();
        var creatures = tag.getList("creatures", Tag.TAG_COMPOUND);
        for (int i = 0; i < creatures.size(); i++) {
            var entry = creatures.getCompound(i);
            if (entry.hasUUID("creature") && entry.hasUUID("author")) {
                data.authorsByCreature.put(entry.getUUID("creature"), entry.getUUID("author"));
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var creatures = new ListTag();
        authorsByCreature.forEach((creature, author) -> {
            var entry = new CompoundTag();
            entry.putUUID("creature", creature);
            entry.putUUID("author", author);
            creatures.add(entry);
        });
        tag.put("creatures", creatures);
        return tag;
    }
}
