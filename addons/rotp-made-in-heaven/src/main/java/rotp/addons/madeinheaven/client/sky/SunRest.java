package rotp.addons.madeinheaven.client.sky;

/**
 * Where a shader pack's own sun stands while the day races (PFB-17). A pack lights the whole world by one sun a frame, so once the days
 * run together it has to stand still: it does not jump there but runs out, slowing down over its last half to one and a half turns, and
 * starts off again the same way until it has caught up with the racing one. Turns are the sky's (SkyCycle.turns), 0 at noon.
 */
public final class SunRest {
    /** A pack's sun that runs out or starts off does so from or up to a speed in this range, in turns a second. */
    static final double LEAST_SPEED = 0.5D;
    static final double MOST_SPEED = 2.5D;
    private static final double SHORTEST_WAY = 0.5D;
    /** How quickly what is left between the two suns goes once the pack's has caught up, in seconds. */
    private static final double CLOSES_WITHIN_SECONDS = 0.2D;

    private enum Stage { RACING, SETTLING, RESTING, LEAVING }

    private Stage stage = Stage.RACING;
    private double from;
    private double way;
    private double lasts;
    private double passed;
    private double rest;
    private double behind;

    /** Forgets everything. @param restTurn where it rests from the start, or NaN when it races */
    public void reset(double restTurn) {
        stage = Double.isNaN(restTurn) ? Stage.RACING : Stage.RESTING;
        rest = restTurn;
        behind = 0.0D;
    }

    /**
     * One frame on.
     *
     * @param racing where the real sun is
     * @param speed of the real sun, in turns a second
     * @param rests whether the days run together
     * @param restTurn where it would come to rest now
     * @return where the pack's sun is, 0 to 1
     */
    public double step(double racing, double speed, boolean rests, double restTurn, double seconds) {
        double pace = Math.max(LEAST_SPEED, Math.min(MOST_SPEED, speed));
        if (stage == Stage.RACING && rests) {
            from = racing + behind;
            rest = restTurn;
            begin(Stage.SETTLING, rest - from, pace, seconds);
        }
        else if (stage == Stage.RESTING && !rests) {
            from = rest;
            // it takes twice as long for its way as the racing sun, which is twice as far on by then
            begin(Stage.LEAVING, rest - racing, pace, seconds);
        }
        double shown;
        switch (stage) {
            case SETTLING -> {
                passed += seconds;
                double left = 1.0D - share();
                shown = from + way * (1.0D - left * left);
                if (left <= 0.0D) {
                    stage = Stage.RESTING;
                }
            }
            case RESTING -> shown = rest;
            case LEAVING -> {
                passed += seconds;
                double share = share();
                shown = from + way * share * share;
                if (share >= 1.0D) {
                    stage = Stage.RACING;
                    behind = shown - racing - Math.rint(shown - racing);
                }
            }
            default -> {
                behind *= Math.exp(-Math.max(0.0D, seconds) / CLOSES_WITHIN_SECONDS);
                shown = racing + behind;
            }
        }
        return shown - Math.floor(shown);
    }

    /** How far the pack's sun stands apart from the racing one, 0 to 1: that much its own disc has to go. */
    public float standing() {
        return switch (stage) {
            case RACING -> 0.0F;
            case SETTLING -> AccelerationSkyRules.smooth((float) share());
            case RESTING -> 1.0F;
            case LEAVING -> 1.0F - AccelerationSkyRules.smooth((float) share());
        };
    }

    // from where it is in this very frame: what this frame adds to the time passed is taken off beforehand
    private void begin(Stage next, double turns, double pace, double seconds) {
        stage = next;
        way = turns - Math.floor(turns);
        if (way < SHORTEST_WAY) {
            way += 1.0D;
        }
        lasts = 2.0D * way / pace;
        passed = -seconds;
    }

    private double share() {
        return Math.min(1.0D, passed / lasts);
    }
}
