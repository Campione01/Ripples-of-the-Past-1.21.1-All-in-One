package rotp.addons.rokakaka;

import java.util.Locale;

import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Display rules shared by the client presentation and its game tests. No client classes. */
public final class Presentation {
    private Presentation() {}

    /**
     * Whether a contact cue from the eater source replaces the one shown (from shown, -1 for none). Partners see each
     * other's sessions; the local player's own session wins, and a clear ends only the session it belongs to.
     */
    static boolean acceptsContact(int local, int shown, int source, boolean clearing) {
        if (shown == local && source != local) return false;
        return !clearing || source == shown;
    }

    /**
     * The server clears the local eater's own contact when his use ends, however long a slowed use lasts. A partner's
     * cue shows for 80 ticks.
     */
    static boolean contactFresh(boolean own, long age) {
        return age >= 0 && (own || age < 80);
    }

    /** Zone order of RokakakaState: the texture, icon and text names. */
    static final String[] ZONES = {"left_arm", "right_arm", "left_leg", "right_leg", "head_face", "torso_lungs",
            "heart_vitals"};

    public enum HeartFill { EMPTY, HALF, FULL }

    /** The vanilla state of health heart number heart (0 is the first), so stone follows full and half hearts. */
    public static HeartFill fill(int heart, int health) {
        int points = heart * 2;
        if (points >= health) return HeartFill.EMPTY;
        return points + 1 == health ? HeartFill.HALF : HeartFill.FULL;
    }

    /** What the stone heart draws over one health heart. */
    public enum HeartMark { NONE, RIM, RIM_MOVING, STONE_FULL, STONE_HALF }

    /**
     * The heart zone over the vanilla hearts (GAMEPLAY-SUGGESTIONS 2.3 and 5.3): stage 1 is a stone rim that shows
     * dark cracks every other 5 ticks while moving costs health, stage 2 turns the filled part to stone and keeps the
     * rim on emptied hearts.
     */
    public static HeartMark heartMark(int stage, boolean moving, long tick, HeartFill fill) {
        if (stage <= 0) return HeartMark.NONE;
        if (stage == 1) return moving && tick / 5 % 2 == 0 ? HeartMark.RIM_MOVING : HeartMark.RIM;
        return switch (fill) {
            case FULL -> HeartMark.STONE_FULL;
            case HALF -> HeartMark.STONE_HALF;
            case EMPTY -> HeartMark.RIM;
        };
    }

    /** A fusion adds 4 health, the 11th and 12th hearts; they flash right after it. */
    public static boolean fusionHeart(int heart, int healthHearts) {
        return (heart == 10 || heart == 11) && heart < healthHearts;
    }

    /** The CLIENT splitIrisCosmetic setting over the synced fusion flag (HANDOFF: Josuke's split iris). */
    static boolean splitIris(boolean fused, boolean setting) {
        return fused && setting;
    }

    /** The split iris of one living entity as its own client sees it: only players fuse. */
    static boolean splitIris(LivingEntity entity, boolean setting) {
        var fusion = entity.getExistingDataOrNull(RokakakaState.FUSION);
        return splitIris(fusion != null && fusion.fused, setting);
    }

    /** The crosshair strip's dot is green while the server holds a partner in contact, grey when blocked. */
    static boolean contactLocked(ExchangeFeedback.Lock lock) {
        return lock == ExchangeFeedback.Lock.TRANSFER || lock == ExchangeFeedback.Lock.FUSION;
    }

    /** The Wall Eyes countdown text, tenths of a second, never shown as 0.0 while time is left. */
    static String pairingSeconds(int ticks) {
        return String.format(Locale.ROOT, "%.1f", Math.ceil(Math.max(0, ticks) / 2.0) / 10.0);
    }

    /** The stage a non-player model shows: its worst zone, and at least stage 1 while it has rock disease. */
    static int severity(RokakakaState state) {
        int severity = state.rockDiseaseStage > 0 ? 1 : 0;
        for (int zone = 0; zone < 7; zone++) severity = Math.max(severity, state.effective(zone));
        return severity;
    }

    static boolean anyStone(RokakakaState state) {
        if (state.neuroPetrification > 0) return true;
        for (int zone = 0; zone < 7; zone++) if (state.effective(zone) > 0) return true;
        return false;
    }

    /** Whether the status overview has anything to tell of this body: stone, rock disease or a fusion. */
    static boolean anyStatus(LivingEntity entity) {
        var state = RokakakaState.peek(entity);
        var fusion = entity.getExistingDataOrNull(RokakakaState.FUSION);
        return state != null && (anyStone(state) || state.diseaseStage() > 0) || fusion != null && fusion.fused;
    }

    static int armZone(HumanoidArm arm) {
        return arm == HumanoidArm.LEFT ? 0 : 1;
    }

    static int mainArmZone(LivingEntity entity) {
        return armZone(entity.getMainArm());
    }

    /** The two hearts a fusion adds flash three times right after it (GAMEPLAY-SUGGESTIONS 2.2). */
    static boolean fusionHeartLit(long ticksSinceFusion) {
        return ticksSinceFusion >= 0 && ticksSinceFusion < 30 && ticksSinceFusion % 12 < 5;
    }

    /** Seen from inside, a player's own flakes start no higher than this share of his body: his waist. */
    static final double OWN_FLAKE_TOP = 0.5;
    /** Seen from inside, no own flake starts nearer the camera than this, in blocks. */
    static final double OWN_FLAKE_CLEARANCE = 0.75;

    /**
     * Where a flake off a body starts. Wanted is its spot by the stone, spread included. The local player in first
     * person sees his flakes from inside his head, where a flake of half a block hides the view: there it starts at
     * the same x and z between his feet and his waist (lift 0 to 1), or not at all (null) when that is within
     * OWN_FLAKE_CLEARANCE of the camera. Everyone else sees it where it was wanted.
     */
    static Vec3 flakeStart(Vec3 wanted, boolean seenFromInside, double feetY, double height, double lift, Vec3 camera) {
        if (!seenFromInside) return wanted;
        Vec3 start = new Vec3(wanted.x, feetY + height * OWN_FLAKE_TOP * lift, wanted.z);
        return start.distanceToSqr(camera) < OWN_FLAKE_CLEARANCE * OWN_FLAKE_CLEARANCE ? null : start;
    }
}
