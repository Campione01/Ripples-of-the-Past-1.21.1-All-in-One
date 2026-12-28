package rotp.addons.tusk.entity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.network.TuskRecallVisualPayload;
import rotp.addons.tusk.state.HoleControl;
import rotp.addons.tusk.state.HoleRecall;
import rotp.addons.tusk.state.TuskState;

@EventBusSubscriber(modid = TuskAddon.MOD_ID)
public final class HoleRecallTransit {
    public static final int IN_TICKS = 6;
    public static final int OUT_TICKS = 6;
    private static final Map<UUID, Transit> ACTIVE = new HashMap<>();

    private HoleRecallTransit() {}

    public static boolean busy(Entity entity) {
        return ACTIVE.containsKey(entity.getUUID());
    }

    public static void cancelPendingExternal(LivingEntity target, Predicate<UUID> protectedOwner) {
        Transit transit = ACTIVE.get(target.getUUID());
        if (transit != null && transit.target == target && !transit.committed
                && !protectedOwner.test(transit.user.getUUID())) {
            transit.send(true);
            ACTIVE.remove(target.getUUID());
        }
    }

    public static boolean begin(LivingEntity user, Entity target, NailHoleEntity hole, NailHoleEntity entry, Vec3 landing) {
        if (!(user.level() instanceof ServerLevel level) || busy(target)) {
            return false;
        }
        Transit transit = new Transit(level, user, target, hole, entry, landing);
        ACTIVE.put(target.getUUID(), transit);
        transit.send(false);
        return true;
    }

    public static void tick(MinecraftServer server) {
        for (Transit transit : List.copyOf(ACTIVE.values())) {
            if (transit.level.getServer() != server) {
                continue;
            }
            if (!transit.valid()) {
                transit.send(true);
                ACTIVE.remove(transit.target.getUUID());
                continue;
            }
            long age = transit.level.getGameTime() - transit.started;
            if (!transit.committed && age >= IN_TICKS) {
                Vec3 landing = HoleRecall.destination(transit.user, transit.target, transit.entry);
                if (landing == null) {
                    transit.send(true);
                    ACTIVE.remove(transit.target.getUUID());
                    continue;
                }
                transit.landing = landing;
                transit.send(false);
                HoleRecall.commit(transit.user, transit.target, transit.hole, landing);
                transit.committed = true;
            }
            if (age >= IN_TICKS + OUT_TICKS) {
                ACTIVE.remove(transit.target.getUUID());
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void end(ServerTickEvent.Post event) {
        tick(event.getServer());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        ACTIVE.values().removeIf(transit -> transit.level.getServer() == event.getServer());
    }

    private static final class Transit {
        private final ServerLevel level;
        private final LivingEntity user;
        private final Entity target;
        private final NailHoleEntity hole;
        private final NailHoleEntity entry;
        private final long started;
        private Vec3 landing;
        private boolean committed;

        private Transit(ServerLevel level, LivingEntity user, Entity target, NailHoleEntity hole, NailHoleEntity entry, Vec3 landing) {
            this.level = level;
            this.user = user;
            this.target = target;
            this.hole = hole;
            this.entry = entry;
            this.landing = landing;
            started = level.getGameTime();
        }

        private boolean valid() {
            TuskState state = TuskAddon.state(user);
            if (state == null || !user.isAlive() || user.isRemoved() || !target.isAlive() || target.isRemoved()
                    || user.level() != level || target.level() != level || entry.isRemoved() || hole.isRemoved()) {
                return false;
            }
            HoleControl control = state.holes();
            return control.active() && control.entryHole() == entry && HoleControl.withinRange(user, hole, control.anchor());
        }

        private void send(boolean cancel) {
            PacketDistributor.sendToPlayersInDimension(level, new TuskRecallVisualPayload(target.getId(), hole.getId(), entry.getId(),
                    cancel ? -1L : started, hole.position(), entry.position(), landing, false));
        }
    }
}
