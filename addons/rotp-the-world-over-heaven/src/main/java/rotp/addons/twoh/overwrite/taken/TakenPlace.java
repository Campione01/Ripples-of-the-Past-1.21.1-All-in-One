package rotp.addons.twoh.overwrite.taken;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.TakenHitLanding;

/** Where the blow found the body, and where its throw left it. */
final class TakenPlace {
    private static final int LONGEST_FLIGHT_TICKS = 100;
    /** Only the player's client says that the body left the ground: this long after the push, and later by its delay. */
    private static final int TAKE_OFF_TICKS = 4;
    private static final int LONGEST_DELAY_TICKS = 10;
    private static final int MILLISECONDS_PER_TICK = 50;
    private static final double LONGEST_STEP_BLOCKS = 3;
    private static final double LONGEST_FLIGHT_STEP_BLOCKS = 8;
    private static final double FELT_PUSH_BLOCKS_PER_TICK = 0.1;

    private final ResourceKey<Level> dimension;
    private final Vec3 from;
    @Nullable private ResourceKey<Level> thrownTo;
    private Vec3 end = Vec3.ZERO;
    private int flight;
    private int sincePush;

    TakenPlace(BodySample before) {
        dimension = before.dimension();
        from = before.position();
    }

    void push(double blocksPerTick) {
        if (blocksPerTick <= FELT_PUSH_BLOCKS_PER_TICK) return;
        flight = LONGEST_FLIGHT_TICKS;
        sincePush = 0;
    }

    /** A push past the knockback event shows as motion, a pull through space as a step no walk makes. */
    void compare(ServerPlayer player, BodySample last, BodySample now) {
        push(gained(last.motion(), now.motion()));
        boolean pulled = now.dimension() != last.dimension() || !player.isFallFlying() && !player.isPassenger()
                && now.position().distanceTo(last.position()) > LONGEST_STEP_BLOCKS;
        if (pulled) {
            thrownTo = now.dimension();
            end = now.position();
        }
    }

    /** Drag and the ground only take motion away. What is on top of that is a push. */
    private static double gained(Vec3 before, Vec3 now) {
        double speed = before.lengthSqr();
        double kept = speed == 0 ? 0 : Math.clamp(now.dot(before) / speed, 0, 1);
        return now.distanceTo(before.scale(kept));
    }

    boolean inFlight() {
        return flight > 0;
    }

    void follow(ServerPlayer player) {
        if (flight == 0) return;
        var here = player.level().dimension();
        // No throw carries that far in one tick, or through a portal: the body went on by itself.
        if (here != (thrownTo == null ? dimension : thrownTo)
                || player.position().distanceTo(thrownTo == null ? from : end) > LONGEST_FLIGHT_STEP_BLOCKS) {
            flight = 0;
            return;
        }
        thrownTo = here;
        end = player.position();
        flight--;
        int takeOff = TAKE_OFF_TICKS + Math.min(LONGEST_DELAY_TICKS, player.connection.latency() / MILLISECONDS_PER_TICK);
        if (++sincePush >= takeOff && (player.onGround() || player.isInWater() || player.isInLava() || player.onClimbable()
                || player.isPassenger() || player.isFallFlying() || player.getAbilities().flying)) {
            flight = 0;
        }
    }

    boolean thrown(TakenHitRules rules) {
        return thrownTo != null && (thrownTo != dimension || end.distanceTo(from) >= rules.shortestThrowBlocks());
    }

    /**
     * Whether the body is still about where the throw left it. Whoever has walked on since is not where they are because
     * of the blow.
     */
    boolean returns(ServerPlayer player, TakenHitRules rules) {
        if (!thrown(rules) || player.level().dimension() != thrownTo) return false;
        double reach = thrownTo != dimension ? rules.farthestReturnBlocks() : Math.min(rules.farthestReturnBlocks(), end.distanceTo(from));
        return inFlight() || player.position().distanceTo(end) <= reach;
    }

    boolean bringBack(ServerPlayer player) {
        var level = player.server.getLevel(dimension);
        return level != null && TakenHitLanding.bringBack(player, level, from);
    }
}
