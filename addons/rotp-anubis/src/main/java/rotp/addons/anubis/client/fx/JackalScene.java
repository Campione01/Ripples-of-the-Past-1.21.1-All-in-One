package rotp.addons.anubis.client.fx;

import java.util.List;

/**
 * The few scenes the spirit plays when it shows itself, and when what happens in them. All times in ticks from the beginning of the
 * scene. One that stands farther down goes before one that stands above it.
 */
public enum JackalScene {
    /** In a sword that is not its own there is less of it: a shade that does not move. */
    SHADE(0, 8, 8, new Part("learnt", 0, 0)),
    /** Something goes the way it likes. */
    LOOKS_ON(8, 18, 28, new Part("appear", 0, 0), new Part("idle", 8, 0)),
    LEARNS(8, 18, 28, new Part("appear", 0, 0), new Part("learnt", 8, 0), new Part("idle", 20, 0)),
    /** Out of one sword and into the other that is crossed with it. */
    GOES_OVER(0, 20, 30, new Part("pass_over", 0, 0)),
    /** A fit begins. */
    TAKES(0, 24, 34, new Part("fit", 0, 0), new Part("idle", 24, 0)),
    /** It obeys from now on: it bows its head and goes home into the sword. */
    BOWS(4, 34, 44, new Part("appear", 0, 0), new Part("tamed", 4, 4), new Part("sink", 34, 0)),
    /** The blade breaks. */
    TORN(0, 7, 7, new Part("torn", 0, 0));

    /**
     * A clip in a scene.
     *
     * @param from when it begins
     * @param blendTicks how long it needs to take over from the clip before it
     */
    public record Part(String clip, int from, int blendTicks) {}

    private final int comesTicks;
    private final int leavesAt;
    private final int ticks;
    private final List<Part> parts;

    /**
     * @param comesTicks how long it only comes; whoever sees it already need not see that again
     * @param leavesAt when it begins to go
     */
    JackalScene(int comesTicks, int leavesAt, int ticks, Part... parts) {
        this.comesTicks = comesTicks;
        this.leavesAt = leavesAt;
        this.ticks = ticks;
        this.parts = List.of(parts);
    }

    public int comesTicks() {
        return comesTicks;
    }

    public int leavesAt() {
        return leavesAt;
    }

    /** Until nothing is left of it. */
    public int ticks() {
        return ticks;
    }

    /** In the order in which they come. */
    public List<Part> parts() {
        return parts;
    }

    /** Whether it stands behind its holder in it, so that another such scene can go on from there. */
    boolean standsBehind() {
        return this != SHADE && this != GOES_OVER;
    }
}
