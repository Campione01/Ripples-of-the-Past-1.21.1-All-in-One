package rotp.addons.anubis.client.fx;

import javax.annotation.Nullable;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The jackal beside whoever has its sword: which of its few scenes it plays now, and where it looks. It shows itself seldom, so that
 * it means something when it does. One for each holder, in their own time. Render thread only.
 */
public final class Apparition {
    /**
     * What it was in the middle of when the scene of now began.
     *
     * @param ticks how far it had got
     */
    public record Cut(JackalScene scene, int ticks) {}

    /** Between two of its appearances for things that happen often. */
    private static final int RESTS_TICKS = 400;
    private static final int COMES_AFTER_STROKES = 5;
    private static final int COMES_AFTER_STROKES_UP_TO_MORE = 3;
    private static final int BREAKS_OFF_TICKS = 4;
    private static final int LONG_AGO = Integer.MIN_VALUE / 2;

    /** So far that one sees its muzzle from the side, and no farther than its cloth lets it. */
    private static final float TURNS_AT_LEAST_DEGREES = 24;
    private static final float TURNS_AT_MOST_DEGREES = 30;
    private static final float LOOKS_UP_AT_MOST_DEGREES = 15;
    private static final float LOOKS_AHEAD_DEGREES = 2;
    private static final float FOLLOWS_DEGREES_PER_TICK = 8;

    @Nullable
    private JackalScene scene;
    @Nullable
    private Cut cut;
    private int now;
    private int beganAt;
    private int cutAt;
    private int lastBeganAt = LONG_AGO;
    private int brokenOffAt = LONG_AGO;
    private int strokesLeft = COMES_AFTER_STROKES;

    @Nullable
    private LivingEntity bearer;
    @Nullable
    private LivingEntity looksAt;
    @Nullable
    private InteractionHand from;
    private int side = 1;
    private float turn;
    private float turnBefore;
    private float down;
    private float downBefore;

    /** Whether it has not been seen for so long that a thing that happens often may bring it again. */
    boolean isRested() {
        return now - lastBeganAt >= RESTS_TICKS;
    }

    /** One more stroke of the blade. Whether that is one of the few that bring it. */
    boolean comesWithStroke(RandomSource random) {
        if (--strokesLeft > 0) {
            return false;
        }
        strokesLeft = COMES_AFTER_STROKES + random.nextInt(COMES_AFTER_STROKES_UP_TO_MORE + 1);
        return isRested();
    }

    /**
     * It shows itself, unless it plays something that weighs more.
     *
     * @param bearer who has the blade in hand
     * @param looksAt whom it turns its head to; null for nobody
     */
    void begin(JackalScene next, LivingEntity bearer, @Nullable LivingEntity looksAt) {
        int ticks = now - beganAt;
        if (scene != null && next.ordinal() < scene.ordinal() && ticks < scene.leavesAt()) {
            return;
        }
        boolean isThere = scene != null && brokenOffAt == LONG_AGO && scene.standsBehind() && next.standsBehind()
                && ticks >= scene.comesTicks() && ticks < scene.leavesAt();
        cut = isThere ? new Cut(scene, ticks) : null;
        cutAt = now;
        beganAt = isThere ? now - next.comesTicks() : now;
        lastBeganAt = now;
        brokenOffAt = LONG_AGO;
        scene = next;
        this.bearer = bearer;
        this.looksAt = looksAt;
        from = SwordHand.of(bearer);
        if (!isThere) {
            look(true);
        }
    }

    /** It goes at once, wherever it is in its scene. */
    void breakOff() {
        if (scene != null && brokenOffAt == LONG_AGO) {
            brokenOffAt = now;
        }
    }

    /** It has only just begun, and now one knows whom it turns its head to; nothing for null. */
    void lookAt(@Nullable LivingEntity being) {
        if (scene != null && being != null) {
            looksAt = being;
            if (cut == null) {
                look(true);
            }
        }
    }

    void tick() {
        now++;
        if (scene == null) {
            return;
        }
        if (now - beganAt >= scene.ticks() || brokenOffAt != LONG_AGO && now - brokenOffAt >= BREAKS_OFF_TICKS) {
            scene = null;
            bearer = null;
            looksAt = null;
        } else {
            look(false);
        }
    }

    private void look(boolean fromTheBeginning) {
        turnBefore = turn;
        downBefore = down;
        float turnWanted = side * TURNS_AT_LEAST_DEGREES;
        float downWanted = LOOKS_AHEAD_DEGREES;
        if (looksAt != null && !looksAt.isRemoved()) {
            Vec3 there = looksAt.getEyePosition().subtract(bearer.getEyePosition());
            turnWanted = Mth.wrapDegrees((float) Mth.atan2(there.z, there.x) * Mth.RAD_TO_DEG - 90 - bearer.yBodyRot);
            downWanted = (float) -Mth.atan2(there.y, there.horizontalDistance()) * Mth.RAD_TO_DEG;
        }
        if (fromTheBeginning) {
            side = looksAt == null ? SwordHand.side(bearer, from) : turnWanted < 0 ? -1 : 1;
            turn = turnBefore = looksAt == null ? side * TURNS_AT_LEAST_DEGREES : turnWanted;
            down = downBefore = downWanted;
        } else {
            turn = Mth.approachDegrees(turn, turnWanted, FOLLOWS_DEGREES_PER_TICK);
            down = Mth.approach(down, downWanted, FOLLOWS_DEGREES_PER_TICK);
        }
    }

    public boolean isGone() {
        return scene == null;
    }

    // -- What the painters ask ---------------------------------------------------------------------------------------------------

    /** Null while there is nothing to be seen of it. */
    @Nullable
    public JackalScene scene() {
        return scene;
    }

    public float ticks(float partialTick) {
        return now - beganAt + partialTick;
    }

    /** What it was doing when this began, if it was there already; then it need not come. */
    @Nullable
    public Cut cut() {
        return cut;
    }

    public float sinceCut(float partialTick) {
        return now - cutAt + partialTick;
    }

    /** The hand of the sword it came out of. */
    @Nullable
    public InteractionHand from() {
        return from;
    }

    /** 1 as long as nothing has broken it off, then down to 0. */
    public float stays(float partialTick) {
        return brokenOffAt == LONG_AGO ? 1 : Math.max(0, 1 - (now - brokenOffAt + partialTick) / BREAKS_OFF_TICKS);
    }

    /** Where the one it looks at stands, in degrees to the right of the way its bearer's body faces. */
    public float turn(float partialTick) {
        return Mth.rotLerp(partialTick, turnBefore, turn);
    }

    /** How far the head turns on its neck, to the right. It keeps to one side, whatever runs round it. */
    public float headTurn(float partialTick) {
        return side * Mth.clamp(side * Mth.wrapDegrees(turn(partialTick)), TURNS_AT_LEAST_DEGREES, TURNS_AT_MOST_DEGREES);
    }

    /** How far the head looks down, in degrees. @param look of the figure that is seen */
    public float headDown(SpiritLook look, float partialTick) {
        return Mth.clamp(Mth.lerp(partialTick, downBefore, down), -LOOKS_UP_AT_MOST_DEGREES, look.looksDownAtMostDegrees());
    }
}
