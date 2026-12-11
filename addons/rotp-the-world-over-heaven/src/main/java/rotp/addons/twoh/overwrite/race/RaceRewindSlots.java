package rotp.addons.twoh.overwrite.race;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.api.history.event.WorldRewindEvent;

/** Restores an active race type for holders returned by the core when a whole-world rewind actually displaces its native slot. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class RaceRewindSlots {
    private static final Map<MinecraftServer, Pending> REWINDS = new WeakHashMap<>();
    private record Pending(UUID session, Map<UUID, UUID> rewriteByHolder) {}

    private RaceRewindSlots() {}

    @SubscribeEvent
    public static void beforeWorldRewind(WorldRewindEvent.Pre event) {
        var server = event.getServer();
        var pending = new HashMap<UUID, UUID>();
        var archives = RaceArchives.existing(server);
        if (archives != null) {
            for (UUID id : archives.activeHolders()) {
                if (event.getRequest().untouched().contains(id)) continue;
                var target = live(server, id);
                if (target != null && !withinRewind(event, target)) continue;
                archives.view(id).rewrite().filter(row -> row.installed().isPresent()
                        && (target == null || Objects.equals(row.current(), RaceChange.current(target))))
                        .ifPresent(row -> pending.put(id, row.id()));
            }
        }
        REWINDS.put(server, new Pending(event.getSession().id(), Map.copyOf(pending)));
    }

    @SubscribeEvent
    public static void afterWorldRewind(WorldRewindEvent.Post event) {
        var server = event.getServer();
        var pending = REWINDS.get(server);
        if (pending == null || !pending.session().equals(event.getSession().id())) return;
        try {
            var archives = RaceArchives.existing(server);
            if (archives == null) return;
            pending.rewriteByHolder().forEach((holder, id) -> {
                if (event.getRequest().untouched().contains(holder)) return;
                var target = live(server, holder);
                if (target == null || !target.isAlive() || !withinRewind(event, target)) return;
                archives.view(holder).rewrite().filter(row -> row.id().equals(id))
                        .ifPresent(row -> RaceChange.resumeRewoundSlot(target, row));
            });
        } finally { REWINDS.remove(server); }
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
