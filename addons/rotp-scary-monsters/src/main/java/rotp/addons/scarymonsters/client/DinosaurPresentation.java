package rotp.addons.scarymonsters.client;

import java.util.UUID;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import rotp.addons.scarymonsters.kind.DinosaurKind;

/**
 * What a dinosaur's client shows of the moments the server syncs (the server contracts of 2026-11-25): the seconds
 * into a clip that started at a server game tick, the emerging source's shrinking copy and the tag its entity copy
 * loads, a ridden flyer's flight; and the rules of its clip controller (CONTROLLER-SPEC, R774 ANIM pilot).
 */
final class DinosaurPresentation {
    /** The emerging source's copy shrinks to nothing over 0.3 s (design 0.6.3). */
    static final int SOURCE_SHRINK_TICKS = 6;
    static final float TICK_SECONDS = 0.05F;
    /** It walks again below this share of the speed it started running above. */
    static final float RUN_BACK = 0.85F;
    /** It moves above this share of its walk's design speed. */
    static final float MOVING_SHARE = 0.1F;
    /** An airborne flyer glides while it sinks faster than this, in blocks a tick, and flies otherwise. */
    static final float FLY_DESCENT = -0.05F;
    /** A kind without a swim clip paddles with its walk at this share of the clip's pace while it floats. */
    static final float PADDLE_RATE = 0.5F;
    /** A new swing restarts the strike once this share of the shown one has played. */
    static final float RESTART_SHARE = 0.6F;
    /** A clip fades in over 0.15 s. */
    static final float FADE_TICKS = 3.0F;
    /** The look the neck and head take, in degrees; the root turns for the rest of the yaw. */
    static final float LOOK_YAW = 35.0F;
    static final float LOOK_PITCH = 20.0F;
    static final float NECK_SHARE = 0.4F;
    static final float PITCH_SHARE = 0.5F;

    private DinosaurPresentation() {}

    /**
     * Whether a dinosaur is left undrawn: the possessed player's own mount, on that player's screen while it looks out of
     * its own eyes in first person. 1.16 seated the possessed player (a spectator) as a rider without moving the camera;
     * here the eyes sit inside the taller model, so the mount stays visible only from third person and to others.
     */
    static boolean hiddenFromRider(boolean possessed, boolean ridesIt, boolean bound, boolean ownCamera, boolean firstPerson) {
        return possessed && ridesIt && bound && ownCamera && firstPerson;
    }

    /** Seconds since a synced start, 0 for a tracker whose clock is still behind it; -1 when nothing started. */
    static float sinceSeconds(long now, float partialTick, long start) {
        if (start < 0L) return -1.0F;
        return Math.max(0.0F, now - start + partialTick) / 20.0F;
    }

    /** A ridden flyer's powered flight left, 0 to 1; -1 for a mount without powered flight (its meter's max 0). */
    static float flightFraction(int ticks, int maxTicks) {
        if (maxTicks <= 0) return -1.0F;
        return Math.min(1.0F, Math.max(0.0F, (float) ticks / maxTicks));
    }

    /** The theme cyan's hue (#22D3EE) that vanilla's jump bar is recoloured to for the channel and flight bars. */
    private static final float BAR_HUE_DEGREES = 188.0F;

    /**
     * A pixel of vanilla's jump bar (a NativeImage pixel, ABGR) in the theme cyan: only the hue changes; the pixel keeps
     * its own value and its saturation times the scale (below 1 for the duller background), so vanilla's shading stays.
     * Transparent and grey pixels stay as they are.
     */
    static int cyanBarPixel(int abgr, float saturationScale) {
        int alpha = abgr >>> 24;
        int red = abgr & 0xFF;
        int green = abgr >> 8 & 0xFF;
        int blue = abgr >> 16 & 0xFF;
        int max = Math.max(red, Math.max(green, blue));
        int min = Math.min(red, Math.min(green, blue));
        if (alpha == 0 || max == min) return abgr;
        float saturation = Math.min(1.0F, (float) (max - min) / max * saturationScale);
        // 188 degrees lies between cyan (180) and blue (240): blue is the brightest channel, red the dullest
        float past = (BAR_HUE_DEGREES - 180.0F) / 60.0F;
        int newRed = Math.round(max * (1.0F - saturation));
        int newGreen = Math.round(max * (1.0F - saturation * past));
        return alpha << 24 | max << 16 | newGreen << 8 | newRed;
    }

    /** How many of the bar's 182 GUI pixels a fraction fills, as vanilla's jump bar: (int) (fraction * 183). */
    static int barWidth(float fraction) {
        return Mth.clamp((int) (fraction * 183.0F), 0, ScaryMonstersOverlay.BAR_WIDTH);
    }

    /** A channel's share of its length, 0 to 1; 0 for none. */
    static float channelFraction(long elapsed, int total) {
        if (total <= 0) return 0.0F;
        return Mth.clamp((float) elapsed / total, 0.0F, 1.0F);
    }

    /** The emerging source copy's scale, 1 at the start down to 0; -1 once it is gone, or before any emergence. */
    static float sourceShrink(long now, float partialTick, long emergeTick) {
        if (emergeTick < 0L) return -1.0F;
        float ticks = Math.max(0.0F, now - emergeTick + partialTick);
        return ticks < SOURCE_SHRINK_TICKS ? 1.0F - ticks / SOURCE_SHRINK_TICKS : -1.0F;
    }

    /** A time within a loop of this length (0 to the length); the time itself for a clip without length. */
    static float wrap(float seconds, float length) {
        if (!(length > 0.0F)) return seconds;
        float wrapped = seconds % length;
        return wrapped < 0.0F ? wrapped + length : wrapped;
    }

    /**
     * The walk or run clip time one tick adds (CONTROLLER-SPEC 3): the distance travelled over the loop's design speed,
     * so the feet stay planted at any speed, but never more than max_rate times the loop's own pace.
     */
    static float gaitIncrement(float stepUnits, DinosaurGaits.Loop loop) {
        return Math.min(stepUnits / loop.designSpeed(), loop.maxRate() * TICK_SECONDS);
    }

    /** The clip time of the loop it switches to (walk and run): the same place in the stride. */
    static float carryPhase(float seconds, float fromLength, float toLength) {
        return wrap(seconds, fromLength) / fromLength * toLength;
    }

    /** Whether it runs at this smoothed speed: above the threshold it starts, below 0.85 of it it walks again. */
    static boolean runs(boolean running, float speed, float runAbove) {
        return running ? speed >= RUN_BACK * runAbove : speed > runAbove;
    }

    static boolean moving(float speed, DinosaurGaits.Loop walk) {
        return speed > MOVING_SHARE * walk.designSpeed();
    }

    /**
     * The swing whose strike it shows, given the latest one (-1: none) and how long the shown one's clip is: a new swing
     * restarts the strike only once 60 % of the shown one has played. Every client applies it to the same server ticks.
     */
    static long shownSwing(long shown, long latest, float shownSeconds) {
        if (latest < 0L || latest == shown) return shown;
        if (shown < 0L || latest < shown) return latest;
        // in whole ticks: 60 % of a 0.75 s clip is 9 ticks, which float arithmetic puts a hair above 9
        return latest - shown >= Math.round(RESTART_SHARE * shownSeconds * 20.0F) ? latest : shown;
    }

    /**
     * Whether this swing shows the bite (else the strike), by the kind's weights: a pick from the dinosaur and the swing's
     * synced tick alone, so every client, one that joined late too, shows the same clip for the same swing.
     */
    static boolean bites(UUID dinosaur, long swing, DinosaurKind.Melee melee) {
        if (melee.bite() == 0) return false;
        if (melee.attack() == 0) return true;
        long mixed = dinosaur.getMostSignificantBits() * 31L + dinosaur.getLeastSignificantBits()
                + swing * 0x9E3779B97F4A7C15L;
        mixed = (mixed ^ mixed >>> 30) * 0xBF58476D1CE4E5B9L;
        mixed = (mixed ^ mixed >>> 27) * 0x94D049BB133111EBL;
        mixed ^= mixed >>> 31;
        return Math.floorMod(mixed, (long) melee.bite() + melee.attack()) < melee.bite();
    }

    /** The look the model takes, in degrees: the head's yaw from the body's, the short way round. */
    static float lookYaw(float bodyYaw, float headYaw) {
        return Mth.wrapDegrees(headYaw - bodyYaw);
    }

    /** The full form's body is the player's box times this (DinosaurFormMorph). */
    static final float FORM_SIZE = 1.7F;

    /**
     * The third-person camera behind a player in the dinosaur form, before the game shortens it at blocks: as far back
     * as the form is larger, so the tail stays in front of it. The front view is left as it is.
     */
    static float formCameraDistance(float distance, boolean dinosaurForm, boolean flipped) {
        return dinosaurForm && !flipped ? distance * FORM_SIZE : distance;
    }

    /** The weight of the clip fading in, this many ticks after the change: 0 at it, 1 after 0.15 s. */
    static float fadeWeight(float elapsedTicks) {
        return Mth.clamp(elapsedTicks / FADE_TICKS, 0.0F, 1.0F);
    }

    /**
     * Where the look goes, in degrees (CONTROLLER-SPEC 7): up to 35 of the yaw to the neck (0.4) and head (0.6; all of it
     * on a rig without a neck), the rest to the root; half the pitch, up to 20, to the head.
     *
     * @return the neck's yaw, the head's yaw, the root's yaw and the head's pitch
     */
    static float[] look(float yaw, float pitch, boolean neck) {
        float turn = Mth.clamp(yaw, -LOOK_YAW, LOOK_YAW);
        float neckYaw = neck ? NECK_SHARE * turn : 0.0F;
        return new float[] {neckYaw, turn - neckYaw, yaw - turn, Mth.clamp(pitch * PITCH_SHARE, -LOOK_PITCH, LOOK_PITCH)};
    }

    /**
     * The tag a client copy of an emerging source entity loads: its synced look, keeping the block a hanging entity
     * hangs by (TileX/Y/Z) and its facing; a look without them falls back on the block of its centre and its yaw.
     */
    static CompoundTag sourceEntityTag(CompoundTag look) {
        CompoundTag tag = look.copy();
        ListTag pos = tag.getList("Pos", Tag.TAG_DOUBLE);
        if (pos.size() == 3) {
            String[] keys = {"TileX", "TileY", "TileZ"};
            for (int axis = 0; axis < keys.length; axis++) {
                if (!tag.contains(keys[axis])) tag.putInt(keys[axis], Mth.floor(pos.getDouble(axis)));
            }
        }
        ListTag rotation = tag.getList("Rotation", Tag.TAG_FLOAT);
        if (!tag.contains("facing") && rotation.size() == 2) {
            tag.putByte("facing", (byte) Direction.fromYRot(rotation.getFloat(0)).get2DDataValue());
        }
        return tag;
    }
}
