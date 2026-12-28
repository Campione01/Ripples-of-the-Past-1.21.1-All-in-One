package rotp.addons.ger.client.evolution.real;

import java.util.List;
import java.util.Map;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import rotp.addons.ger.client.evolution.real.EvoModel.Part;

/**
 * Which plates Gold Experience's shell breaks into, when each comes loose, and how it falls. Lengths in blocks, times in ticks
 * of GerEvolutionTimeline. A plate's fall is worked out from the moment it came loose alone, so any tick can be asked for.
 */
public final class EvoPlates {
    /**
     * @param at    where on its part it begins to grow, -1 to 1 along each axis: his left, up, his back
     * @param loose the tick at which it lets go
     * @param push  its speed outward then, in blocks a tick
     * @param lies  a large one: it comes to lie before it goes; the others are gone while they fall
     */
    public record Plate(Part part, Vector3f at, int loose, float push, boolean lies) {}

    /**
     * First at the wound, then half of the mask with its eye, and from there outward: breast, shoulders, arms, back, legs.
     * About a dozen large hollow pieces, and what is left round them.
     */
    public static final List<Plate> TABLE = List.of(
            piece(Part.CHEST, -0.75F, 0.0F, -1, 120, 0.075F),
            piece(Part.CHEST, 0.0F, -0.2F, -1, 121, 0.065F),
            large(Part.HEAD, -0.55F, 0.0F, -1, 137, 0.03F),
            large(Part.CHEST, 0.6F, 0.35F, -1, 157, 0.035F),
            large(Part.HEAD, 0.55F, 0.0F, -1, 161, 0.035F),
            large(Part.LEFT_ARM, 1, 0.5F, 0, 160, 0.05F),
            large(Part.CHEST, 0.0F, -0.95F, -1, 164, 0.03F),
            large(Part.RIGHT_ARM, -1, 0.5F, 0, 165, 0.05F),
            piece(Part.LEFT_ARM, -1, -0.3F, 0, 167, 0.03F),
            large(Part.LEFT_FOREARM, 1, 0.1F, 0, 169, 0.04F),
            piece(Part.CHEST, -1, 0.3F, 0, 170, 0.035F),
            piece(Part.RIGHT_ARM, 1, -0.3F, 0, 171, 0.03F),
            large(Part.HEAD, 0, 1, 0.2F, 173, 0.045F),
            large(Part.RIGHT_FOREARM, -1, 0.1F, 0, 174, 0.04F),
            piece(Part.LEFT_FOREARM, -1, -0.1F, 0, 176, 0.03F),
            large(Part.WAIST, 0, 0, -1, 177, 0.035F),
            large(Part.CHEST, 0, 0.2F, 1, 180, 0.045F),
            piece(Part.RIGHT_FOREARM, 1, -0.1F, 0, 181, 0.03F),
            large(Part.LEFT_THIGH, 0.2F, 0.2F, -1, 183, 0.035F),
            large(Part.RIGHT_THIGH, -0.2F, 0.2F, -1, 186, 0.035F),
            piece(Part.WAIST, 0, 0, 1, 187, 0.035F),
            piece(Part.LEFT_THIGH, 0, 0, 1, 188, 0.03F),
            large(Part.HEAD, 0, -0.3F, 1, 190, 0.04F),
            piece(Part.RIGHT_THIGH, 0, 0, 1, 191, 0.03F),
            piece(Part.LEFT_SHIN, 0, 0.2F, -1, 192, 0.03F),
            piece(Part.RIGHT_SHIN, 0, 0.2F, -1, 194, 0.03F),
            piece(Part.LEFT_SHIN, 0, 0, 1, 196, 0.03F),
            piece(Part.RIGHT_SHIN, 0, 0, 1, 198, 0.03F));

    /** In a repeat, which has no time for more, these large ones alone fall: half of the mask, breast, his left arm. */
    private static final Map<Integer, Integer> BRIEF = Map.of(2, 121, 3, 122, 5, 123);
    /** The others go in the flash. */
    private static final float BRIEF_GONE_TICKS = 2.5F;
    /** Its picture ends right after this tick. */
    private static final float BRIEF_ENDS = 129.5F;
    private static final float BRIEF_FADE_TICKS = 4.0F;

    /** So long before it lets go a plate begins to lift, and light comes out under it. */
    public static final int LIFT_TICKS = 16;
    /** No plate moves before the shell breaks. */
    public static final int FIRST = 120;
    /** The place is clear by then: whatever still lies there has faded. */
    public static final int GONE = 222;
    /** Requiem is larger than what he stood in: within so many ticks of the break he has driven it apart. */
    private static final int DRIVEN_TICKS = 7;
    /** The shell round him, by his own size. */
    private static final float ROUND_HIM = 1.03F;
    private static final float LIFT = 1.3F / 16.0F;
    /** A body's fall as on earth, in blocks a tick a tick. */
    private static final float GRAVITY = 0.0245F;
    private static final float SINKS_BLOCKS = 0.08F;
    private static final int SETTLE_TICKS = 6;
    private static final int LIES_TICKS = 18;
    private static final int FADE_TICKS = 12;
    /** A plate that falls into the open goes from here on, and one that is not large from there. */
    private static final int FALLS_TICKS = 34;
    private static final int PIECE_FALLS_TICKS = 7;

    /**
     * A plate from the moment it let go, in a space that stands still.
     *
     * @param from   from its part's space into that one, at that moment
     * @param ground the height it comes to lie on, or lower than it can fall
     */
    public record Flight(Matrix4f from, Vector3f middle, Vector3f normal, Vector3f speed, Vector3f axis, float turn,
            float ground) {}

    private EvoPlates() {}

    private static Plate large(Part part, float x, float y, float z, int loose, float push) {
        return new Plate(part, new Vector3f(x, y, z), loose, push, true);
    }

    private static Plate piece(Part part, float x, float y, float z, int loose, float push) {
        return new Plate(part, new Vector3f(x, y, z), loose, push, false);
    }

    /**
     * Each part's pose for the plates that hang on it: Gold Experience's own until the shell breaks; from then on they sit
     * round the one who has been inside, wherever his own clip has him.
     *
     * @param own   Gold Experience's bones in his pose, by the index in {@code model}
     * @param inner Requiem's bones in his pose at his true size, null while he is not posed
     * @return by {@link Part}
     */
    public static Matrix4f[] worn(EvoModel model, Matrix4f[] own, EvoModel under, Matrix4f[] inner, float tick) {
        Matrix4f[] out = new Matrix4f[Part.values().length];
        float x = Math.clamp((tick - FIRST) / DRIVEN_TICKS, 0.0F, 1.0F) - 1.0F;
        float driven = tick <= FIRST || inner == null ? 0.0F : 1.0F + 2.4F * x * x * x + 1.4F * x * x;
        for (Part part : Part.values()) {
            Matrix4f his = own[model.carrier(part)];
            out[part.ordinal()] = driven == 0.0F ? new Matrix4f(his)
                    : new Matrix4f(his).lerp(new Matrix4f(inner[under.carrier(part)])
                            .scale(ROUND_HIM, ROUND_HIM * under.length(part) / model.length(part), ROUND_HIM), driven);
        }
        return out;
    }

    /** The tick at which a plate lets go; {@code brief} for a repeat. */
    public static int loose(int plate, boolean brief) {
        return brief ? BRIEF.getOrDefault(plate, FIRST) : TABLE.get(plate).loose;
    }

    /** How far a plate has lifted, 0 to 1. */
    public static float lift(int plate, float tick, boolean brief) {
        int loose = loose(plate, brief);
        float since = Math.max(loose - LIFT_TICKS, FIRST - 4);
        float x = Math.clamp((tick - since) / Math.max(loose - since, 1.0F), 0.0F, 1.0F);
        return x * x * (3.0F - 2.0F * x);
    }

    /** The plate still hanging on its part: lifted off it, one edge before the other. */
    static Matrix4f hanging(Matrix4f part, EvoShell.Seat seat, int plate, float tick, boolean brief) {
        float lift = lift(plate, tick, brief);
        Vector3f hinge = hinge(seat, plate);
        float shake = lift * 0.006F * (float) Math.sin(tick * 2.3F + plate);
        return new Matrix4f(part)
                .translate(new Vector3f(seat.normal()).mul(lift * LIFT + shake))
                .translate(seat.middle()).rotate(lift * 0.13F, hinge).translate(new Vector3f(seat.middle()).negate());
    }

    private static Vector3f hinge(EvoShell.Seat seat, int plate) {
        Vector3f axis = new Vector3f(noise(plate, 1), noise(plate, 2), noise(plate, 3)).cross(seat.normal());
        return axis.lengthSquared() < 1.0E-4F ? new Vector3f(1, 0, 0) : axis.normalize();
    }

    /**
     * @param part   its part's pose at the tick at which it lets go, in the space that stands still
     * @param wound  the wound there: the first plates are pushed away from it
     * @param ground the height of the ground under it, lower than it can fall when there is none
     * @param brief  as in {@link #loose(int, boolean)}
     */
    public static Flight flight(Matrix4f part, EvoShell.Seat seat, int plate, Vector3f wound, float ground, boolean brief) {
        Plate own = TABLE.get(plate);
        Matrix4f from = hanging(part, seat, plate, loose(plate, brief), brief);
        Vector3f middle = from.transformPosition(seat.middle(), new Vector3f());
        Vector3f normal = from.transformDirection(seat.normal(), new Vector3f()).normalize();
        Vector3f away = new Vector3f(middle).sub(wound);
        if (away.lengthSquared() > 1.0E-4F) {
            away.normalize();
        }
        Vector3f speed = new Vector3f(normal).mul(own.push).fma(own.push * 0.35F, away);
        speed.add(noise(plate, 4) * 0.008F, 0.012F + own.push * 0.15F, noise(plate, 5) * 0.008F);
        // it topples outward, its upper edge first, and never two the same way
        Vector3f axis = new Vector3f(0, 1, 0).cross(normal).add(noise(plate, 6) * 0.5F, noise(plate, 7) * 0.5F, noise(plate, 8) * 0.5F);
        if (axis.lengthSquared() < 1.0E-3F) {
            axis.set(1, 0, 0);
        }
        return new Flight(from, middle, normal, speed, axis.normalize(), 0.055F + 0.045F * Math.abs(noise(plate, 9)) + own.push * 0.4F, ground);
    }

    /**
     * Its pose so long after it let go.
     *
     * @param left {@link #left}: as it goes it shrinks and sinks, for shell and Requiem are one solid picture
     */
    static Matrix4f falling(Flight f, float since, float left) {
        float landing = landing(f);
        float air = Math.min(since, landing);
        Vector3f at = new Vector3f(f.middle).add(f.speed.x * drag(air), f.speed.y * air - 0.5F * GRAVITY * air * air, f.speed.z * drag(air));
        Quaternionf turn = new Quaternionf().rotateAxis(f.turn * air, f.axis);
        if (since > landing) {
            float x = Math.min((since - landing) / SETTLE_TICKS, 1.0F);
            at.y += 0.05F * (float) Math.sin(Math.PI * x) * (1.0F - x);
            Vector3f normal = turn.transform(new Vector3f(f.normal));
            Quaternionf flat = new Quaternionf().rotationTo(normal, new Vector3f(0, normal.y < 0 ? -1 : 1, 0));
            turn.premul(new Quaternionf().slerp(flat, 1.0F - (1.0F - x) * (1.0F - x)));
        }
        at.y -= since > landing ? SINKS_BLOCKS * (1.0F - left) : 0.0F;
        return new Matrix4f().translation(at).rotate(turn).scale(left).translate(new Vector3f(f.middle).negate()).mul(f.from);
    }

    private static float drag(float ticks) {
        return 40.0F * (1.0F - (float) Math.exp(-ticks / 40.0F));
    }

    private static float landing(Flight f) {
        float drop = f.middle.y - f.ground - 0.05F;
        return drop <= 0.0F ? 0.0F : (f.speed.y + (float) Math.sqrt(f.speed.y * f.speed.y + 2.0F * GRAVITY * drop)) / GRAVITY;
    }

    /** What is still to be seen of it, 1 to 0. */
    static float left(int plate, Flight f, float since, boolean brief) {
        if (brief && !BRIEF.containsKey(plate)) {
            return Math.clamp(1.0F - since / BRIEF_GONE_TICKS, 0.0F, 1.0F);
        }
        if (brief) {
            return Math.clamp((BRIEF_ENDS - loose(plate, true) - since) / BRIEF_FADE_TICKS, 0.0F, 1.0F);
        }
        Plate own = TABLE.get(plate);
        float landing = landing(f);
        float from = !own.lies ? PIECE_FALLS_TICKS : landing > FALLS_TICKS ? FALLS_TICKS : landing + LIES_TICKS;
        from = Math.min(from, GONE - FADE_TICKS - own.loose);
        float x = Math.clamp((since - from) / FADE_TICKS, 0.0F, 1.0F);
        return 1.0F - x * x * (3.0F - 2.0F * x);
    }

    /** -1 to 1, always the same for the same two numbers. */
    static float noise(int plate, int what) {
        int h = plate * 374761393 + what * 668265263;
        h = (h ^ h >>> 13) * 1274126177;
        return ((h ^ h >>> 16) & 0xFFFF) / 32767.5F - 1.0F;
    }
}
