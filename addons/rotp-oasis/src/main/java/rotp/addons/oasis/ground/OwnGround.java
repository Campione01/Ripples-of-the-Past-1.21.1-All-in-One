package rotp.addons.oasis.ground;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.network.HardLandPayload;
import rotp.addons.oasis.network.HeldToPayload;
import rotp.addons.oasis.network.SunkenPayload;

/**
 * The ground under the player of this client, who moves himself. The keys come in from
 * {@code client/OwnGroundInput}; the server follows with the same shapes and never stricter ones.
 */
public final class OwnGround {
    /** What the keys ask for. */
    public record Wish(float forward, float left, boolean up, boolean down) {}

    /** How fast the swimmer takes on the speed he wants. */
    private static final double SWIM_GRIP = 0.35;

    // Read for every block a body meets on this client.
    private static volatile boolean busy;
    private static HardLand land = HardLand.NONE;
    private static int climbedTicks;
    private static int outTicks;
    private static boolean swimming;
    private static Vec3 stroke = Vec3.ZERO;

    private OwnGround() {}

    /** The first question of the collision hook on a client. */
    public static boolean isBusy() {
        return busy;
    }

    public static void onSunken(Player player, SunkenPayload payload) {
        if (payload.way() == SunkenPayload.NOT_AT_ALL) {
            player.removeData(OasisAddon.SUNKEN);
            forget();
            return;
        }
        Sunken.Way way = Sunken.Way.values()[payload.way()];
        Sunken sunken = Sunken.find(player);
        if (sunken == null || sunken.way != way) {
            sunken = new Sunken(player);
            sunken.way = way;
            player.setData(OasisAddon.SUNKEN, sunken);
            climbedTicks = outTicks = 0;
        }
        sunken.land = land;
        sunken.down = payload.down();
        sunken.limit = Sunken.Depth.values()[payload.depth()];
        busy = true;
    }

    public static void onHardLand(Player player, HardLandPayload payload) {
        land = payload.laidBy().map(maker -> HardLand.allButLaidBy(player.level(), maker)).orElseGet(() -> HardLand.of(payload.cells()));
        if (Sunken.find(player) instanceof Sunken sunken) {
            sunken.land = land;
        }
    }

    public static void onHeldTo(Player player, HeldToPayload payload) {
        if (Sunken.find(player) instanceof Sunken sunken) {
            sunken.heldTo = payload.to();
            sunken.heldBlocksPerTick = payload.blocksPerTick();
        }
    }

    /** Another player object, another world, no world at all: the server tells anew what is so. */
    public static void forget() {
        busy = false;
        swimming = false;
        land = HardLand.NONE;
        climbedTicks = outTicks = 0;
    }

    /**
     * One tick before the player moves.
     *
     * @return whether the ground moved him, so that his keys must not
     */
    public static boolean move(Player player, Wish wish) {
        Sunken sunken = Sunken.find(player);
        if (sunken == null) {
            return false;
        }
        return switch (sunken.way) {
            case DIVER -> swimming = sunken.dives() && swim(player, wish);
            case WAIST -> {
                wade(sunken, wish);
                yield false;
            }
            case HELD -> {
                sunken.pull();
                yield true;
            }
        };
    }

    /** Whether the player sticks in the ground, where a jump is no jump. */
    public static boolean holdsJump(Player player) {
        return Sunken.find(player) instanceof Sunken sunken && sunken.sticks();
    }

    private static boolean swim(Player player, Wish wish) {
        double x = 0, y = 0, z = 0;
        double length = Math.hypot(wish.forward(), wish.left());
        if (length > 0) {
            double scale = OasisSpec.SWIM_BLOCKS_PER_TICK / Math.max(1, length);
            Vec3 ahead = player.getLookAngle().scale(wish.forward() * scale);
            float yaw = player.getYRot() * Mth.DEG_TO_RAD;
            x = ahead.x + Mth.cos(yaw) * wish.left() * scale;
            y = ahead.y;
            z = ahead.z + Mth.sin(yaw) * wish.left() * scale;
        }
        if (wish.up() != wish.down()) {
            y = wish.up() ? OasisSpec.SWIM_VERTICAL_BLOCKS_PER_TICK : -OasisSpec.SWIM_VERTICAL_BLOCKS_PER_TICK;
        }
        // Kept here and not read back from him: after each step the game adds gravity and the drag of air.
        Vec3 now = swimming ? stroke : player.getDeltaMovement();
        stroke = now.lerp(new Vec3(x, y, z), SWIM_GRIP);
        if (!player.level().hasChunkAt(BlockPos.containing(player.position().add(stroke)))) {
            stroke = Vec3.ZERO;
        }
        player.setDeltaMovement(stroke);
        player.resetFallDistance();
        return true;
    }

    private static void wade(Sunken sunken, Wish wish) {
        double full = sunken.limit.blocks(sunken.body);
        if (sunken.limit != Sunken.Depth.WAIST) {
            climbedTicks = outTicks = 0;
            // Out of the domain nobody climbs; he gets his head up for as long as he holds the key.
            boolean breathes = wish.up() && sunken.limit == Sunken.Depth.OVER_HEAD;
            sunken.settle(!sunken.down ? 0 : breathes
                    ? Math.max(0, sunken.body.getEyeHeight() - OasisSpec.DOMAIN_HEAD_OUT_BLOCKS) : full);
            return;
        }
        if (outTicks > 0) {
            outTicks--;
        }
        climbedTicks = wish.up() && sunken.depth() > 0 ? climbedTicks + 1 : Math.max(0, climbedTicks - 1);
        if (climbedTicks >= OasisSpec.CLIMB_TICKS) {
            climbedTicks = 0;
            outTicks = OasisSpec.CLIMBED_OUT_TICKS;
        }
        sunken.settle(sunken.down && outTicks == 0 ? full * (OasisSpec.CLIMB_TICKS - climbedTicks) / OasisSpec.CLIMB_TICKS : 0);
    }
}
