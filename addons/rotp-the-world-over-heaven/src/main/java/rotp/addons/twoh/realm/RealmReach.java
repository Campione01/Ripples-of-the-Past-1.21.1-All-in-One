package rotp.addons.twoh.realm;

import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohRealm;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The home field's unbound range (DESIGN-overwrite-v2 L111, G6-D12): in its user's own realm The World Over Heaven
 * aims and strikes across the whole arena. The core decides every Stand's crosshair pick, its strike reach, how far
 * it may move from its user and how much a strike past its reach weakens from StandEntityPunchAbility.userAimReach;
 * RealmHomeReachMixin widens that one value here and nowhere else. The server judges by its own realm state
 * (RealmHomeField.unboundRange), the client by the SESSION its server sent.
 */
public final class RealmReach {
    /** Kept between a ray's end and the first chunk the level has not loaded. */
    private static final double CHUNK_EDGE = 0.01;

    /** The client's own realm with unbound range on, from HeavenRealmState; null when there is none (and on a server). */
    public static volatile Supplier<ClientArena> clientArena = () -> null;

    public record ClientArena(int casterId, double centreX, double centreZ, double radius) {
        boolean inside(double x, double z) {
            double dx = x - centreX;
            double dz = z - centreZ;
            return dx * dx + dz * dz <= radius * radius;
        }
    }

    private RealmReach() {}

    /** StandEntityPunchAbility.userAimReach: {@code reach} everywhere but in the user's own realm. */
    public static double userAimReach(@Nullable LivingEntity user, @Nullable StandEntity stand, double reach) {
        if (user == null || stand == null || stand.getUser() != user
                || !TheWorldOverHeavenAddon.STAND_ID.equals(stand.getStandType())) {
            return reach;
        }
        Level level = stand.level();
        if (!level.isClientSide()) {
            if (!(user instanceof ServerPlayer caster) || !RealmHomeField.unboundRange(stand)) {
                return reach;
            }
            return TwohRealm.ownArena(caster)
                    .map(arena -> Math.max(reach, aimReach(user, arena.centre().x, arena.centre().z, arena.radius())))
                    .orElse(reach);
        }
        ClientArena arena = clientArena.get();
        if (arena == null || arena.casterId() != user.getId() || !level.dimension().equals(TwohRealm.DIMENSION)
                || !arena.inside(stand.getX(), stand.getZ())) {
            return reach;
        }
        return Math.max(reach, aimReach(user, arena.centreX(), arena.centreZ(), arena.radius()));
    }

    /**
     * How far the user's aim reaches in the arena: along his look to where it leaves the arena's column, and never into
     * a chunk his level has not loaded. Every ray cast with this reach reads the blocks on its way, and a server reads a
     * chunk it has not loaded by loading it on its own thread (12-03 live: 1.4 s for a 394-block ray past the arena).
     */
    public static double aimReach(Entity user, double centreX, double centreZ, double radius) {
        Level level = user.level();
        Vec3 eye = user.getEyePosition();
        Vec3 look = user.getLookAngle();
        return loadedReach(level, eye, look, columnExit(eye, look, centreX, centreZ, radius, arenaReach(radius, level)));
    }

    /** Corner to corner of the arena and its whole height: the longest way a look can stay in the arena's column. */
    static double arenaReach(double radius, Level level) {
        return Math.hypot(2 * radius, level.getHeight());
    }

    /** Along {@code look} (a unit vector) from {@code eye}, where the ray leaves the arena's column; at most {@code max}. */
    static double columnExit(Vec3 eye, Vec3 look, double centreX, double centreZ, double radius, double max) {
        double a = look.x * look.x + look.z * look.z;
        if (a < 1.0E-12) {
            return max;
        }
        double ox = eye.x - centreX;
        double oz = eye.z - centreZ;
        double b = ox * look.x + oz * look.z;
        double c = ox * ox + oz * oz - radius * radius;
        double disc = b * b - a * c;
        if (disc <= 0) {
            return 0;
        }
        return Mth.clamp((-b + Math.sqrt(disc)) / a, 0, max);
    }

    /** Along {@code look} from {@code eye}, as far as the chunks the level has loaded go; at most {@code max}. */
    static double loadedReach(Level level, Vec3 eye, Vec3 look, double max) {
        int cx = Mth.floor(eye.x) >> 4;
        int cz = Mth.floor(eye.z) >> 4;
        if (!loaded(level, cx, cz)) {
            return 0;
        }
        double horizontal = Math.sqrt(look.x * look.x + look.z * look.z);
        if (horizontal < 1.0E-12) {
            return max;
        }
        int stepX = look.x > 0 ? 1 : look.x < 0 ? -1 : 0;
        int stepZ = look.z > 0 ? 1 : look.z < 0 ? -1 : 0;
        double nextX = stepX == 0 ? Double.POSITIVE_INFINITY : ((stepX > 0 ? cx + 1 : cx) * 16.0 - eye.x) / look.x;
        double nextZ = stepZ == 0 ? Double.POSITIVE_INFINITY : ((stepZ > 0 ? cz + 1 : cz) * 16.0 - eye.z) / look.z;
        double deltaX = stepX == 0 ? Double.POSITIVE_INFINITY : 16.0 / Math.abs(look.x);
        double deltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : 16.0 / Math.abs(look.z);
        while (true) {
            double t;
            if (nextX < nextZ) {
                t = nextX;
                cx += stepX;
                nextX += deltaX;
            } else {
                t = nextZ;
                cz += stepZ;
                nextZ += deltaZ;
            }
            if (t >= max) {
                return max;
            }
            if (!loaded(level, cx, cz)) {
                return Math.max(0, t - CHUNK_EDGE / horizontal);
            }
        }
    }

    // getChunkNow neither loads a chunk nor waits for one (the server's checks its own thread and the holder only)
    private static boolean loaded(Level level, int chunkX, int chunkZ) {
        return level.getChunkSource().getChunkNow(chunkX, chunkZ) != null;
    }
}
