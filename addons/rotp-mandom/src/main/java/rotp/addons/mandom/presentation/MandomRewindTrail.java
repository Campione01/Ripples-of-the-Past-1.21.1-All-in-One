package rotp.addons.mandom.presentation;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.powersystem.standpower.StandPower;

import rotp.addons.mandom.MandomAddon;
import rotp.addons.mandom.MandomRollbackGate;
import rotp.addons.mandom.network.RewindEffectPayload;
import rotp.addons.mandom.network.RewindTracePayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The server side of the rewind presentation: where each Mandom player stood over the last seconds (a transient,
 * preallocated ring per player, never saved or used by the rewind itself), and the trace sent to everyone tracking
 * the user once a rewind has committed. Mobs have no ring; their trace is the origin and the landing.
 */
@EventBusSubscriber(modid = MandomAddon.MOD_ID)
public final class MandomRewindTrail {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final int CAPACITY = MandomRollbackGate.REWIND_TICKS + 40;
    private static final Map<UUID, Ring> RINGS = new HashMap<>();

    private MandomRewindTrail() {}

    /** Called once, after a rewind of {@code user} from {@code origin} has committed. Never throws. */
    public static void sendTrace(ServerLevel level, LivingEntity user, Vec3 origin) {
        try {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(user, trace(user, origin));
        }
        catch (RuntimeException exception) {
            LOGGER.error("Mandom rewind committed, but its trace payload failed", exception);
        }
    }

    static RewindTracePayload trace(LivingEntity user, Vec3 origin) {
        Ring ring = RINGS.get(user.getUUID());
        int span = MandomRollbackGate.REWIND_TICKS;
        float[] path;
        if (ring != null && ring.level == user.level()) {
            int newest = ring.count == 0 ? 0 : RewindPath.ringIndex(ring.next, 1, CAPACITY);
            float originYaw = ring.count == 0 ? user.yBodyRot : ring.yaws[newest];
            path = RewindPath.resample(ring.xs, ring.ys, ring.zs, ring.yaws, newest, ring.count, CAPACITY, span,
                    origin.x, origin.y, origin.z, originYaw,
                    user.getX(), user.getY(), user.getZ(), user.yBodyRot, RewindPath.TRACE_POINTS);
            // The path just taken back must not be shown again by the next rewind.
            ring.clear(user.level());
        }
        else {
            path = RewindPath.resample(null, null, null, null, 0, 0, CAPACITY, span,
                    origin.x, origin.y, origin.z, user.yBodyRot,
                    user.getX(), user.getY(), user.getZ(), user.yBodyRot, 2);
        }
        return new RewindTracePayload(
                user.getId(), route(user), span, user.getX(), user.getY(), user.getZ(), path);
    }

    /** The skin route, as the rewind's own tint picks it. */
    static int route(LivingEntity user) {
        StandPower power = StandPower.get(user);
        String skin = power != null
                ? power.getStandInstance()
                        .flatMap(instance -> instance.getSelectedSkin())
                        .map(ResourceLocation::getPath)
                        .orElse("")
                : "";
        return switch (skin) {
            case "acid" -> RewindEffectPayload.ACID_ROUTE;
            case "gray" -> RewindEffectPayload.GRAY_ROUTE;
            case "purple" -> RewindEffectPayload.PURPLE_ROUTE;
            default -> RewindEffectPayload.DEFAULT_ROUTE;
        };
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        UUID id = player.getUUID();
        Ring ring = RINGS.get(id);
        if (!MandomAddon.isMandomUser(player)) {
            if (ring != null) {
                RINGS.remove(id);
            }
            return;
        }
        if (ring == null) {
            ring = new Ring();
            RINGS.put(id, ring);
        }
        if (ring.level != player.level()) {
            ring.clear(player.level());
        }
        ring.record(player.getX(), player.getY(), player.getZ(), player.yBodyRot);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        RINGS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        Ring ring = RINGS.get(event.getEntity().getUUID());
        if (ring != null) {
            ring.clear(event.getEntity().level());
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        Ring ring = RINGS.get(event.getEntity().getUUID());
        if (ring != null) {
            ring.clear(event.getEntity().level());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        RINGS.clear();
    }

    static int trackedPlayers() {
        return RINGS.size();
    }

    private static final class Ring {
        final double[] xs = new double[CAPACITY];
        final double[] ys = new double[CAPACITY];
        final double[] zs = new double[CAPACITY];
        final float[] yaws = new float[CAPACITY];
        Level level;
        int next;
        int count;

        void record(double x, double y, double z, float yaw) {
            xs[next] = x;
            ys[next] = y;
            zs[next] = z;
            yaws[next] = yaw;
            next = (next + 1) % CAPACITY;
            count = Math.min(count + 1, CAPACITY);
        }

        void clear(Level now) {
            level = now;
            next = 0;
            count = 0;
        }
    }
}
