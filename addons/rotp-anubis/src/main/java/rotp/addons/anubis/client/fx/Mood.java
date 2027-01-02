package rotp.addons.anubis.client.fx;

import java.util.EnumMap;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.api.WillPhase;
import rotp.addons.anubis.client.render.Grains;
import rotp.addons.anubis.client.render.SwordForm;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.grip.GripView;
import rotp.addons.anubis.strike.MoveView;

/**
 * How the spirit's sword is to whoever looks at it: how strong its will is, how far the fight has warmed it, what has just happened.
 * One for each holder and in their own time, so it stands still when they do. Render thread only.
 */
public final class Mood {
    private static final float FOLLOWS_PER_TICK = 0.15F;
    private static final int PULL_IN_TICKS = 6;
    private static final int PULL_HOLD_TICKS = 10;
    private static final int PULL_OUT_TICKS = 6;
    private static final int PULLS_APART_TICKS = 120;
    private static final int PULLS_APART_AT_FULL_WILL_TICKS = 60;
    private static final float HANGS_WITHIN_TICKS = 10;
    /** Its hold on the holder has ended by the time everybody hears that it has been put away. */
    private static final int PULLED_JUST_NOW_TICKS = 5;
    private static final float LED_WITHIN_TICKS = 6;
    private static final float SHADE_OUT_WITHIN_TICKS = 7;
    private static final float SHADE_BACK_WITHIN_TICKS = 16;
    /** For a stroke. */
    private static final float LET_GO_WITHIN_TICKS = 2;
    private static final double LED_AHEAD_BLOCKS = 16;
    private static final int SMOKES_FROM_TICKS = 2;
    private static final int SMOKE_APART_TICKS = 5;
    /** As many steps has the shade on a face; so long each takes to come, and to go again after a fit, the deepest first. */
    public static final int FACE_DARK = 3;
    private static final int FACE_DARKENS_TICKS = 2;
    private static final int[] FACE_CLEARS_TICKS = {3, 3, 4};

    /** Of every sword that lies or stands somewhere by itself. */
    public static final Mood ASLEEP = new Mood();

    @Nullable
    private final LivingEntity holder;
    private final Apparition jackal = new Apparition();
    private final Map<Moment, Integer> began = new EnumMap<>(Moment.class);
    private int now;
    private int usedAt;
    @Nullable
    private WillPhase phase;
    private int phaseSince;
    private int erosionPercent;
    private int pulledAt = -PULLED_JUST_NOW_TICKS;
    private boolean hadFit;
    private int fitEndedAt;
    private float will;
    private float willBefore;
    private float momentum;
    private float momentumBefore;
    private float sheen = SwordForm.SHINES_WHEN_CALM_SHARE;
    private float sheenBefore = SwordForm.SHINES_WHEN_CALM_SHARE;
    private float hangs;
    private float hangsBefore;
    private float led;
    private float ledBefore;
    private float shadeOut;
    private float shadeOutBefore;

    private int nextPullAt = PULLS_APART_AT_FULL_WILL_TICKS;
    private int pullBegan;
    @Nullable
    private LivingEntity pullsAt;
    @Nullable
    private LivingEntity learntFrom;
    @Nullable
    private LivingEntity brokeIn;

    Mood(LivingEntity holder) {
        this.holder = holder;
    }

    /** That of a sword nobody holds: it sleeps, and nothing ever happens to it. */
    private Mood() {
        holder = null;
    }

    @Nullable
    LivingEntity holder() {
        return holder;
    }

    void use() {
        usedAt = now;
    }

    /** Whether nobody has looked at it for a while and nothing goes on in it. */
    boolean isForgotten(int afterTicks) {
        return now - usedAt > afterTicks && phase == null && jackal.isGone();
    }

    void begin(Moment moment) {
        switch (moment) {
            case DRAWN, TAKEN_UP -> {
                began.remove(Moment.SHEATHED);
                began.remove(Moment.SHEATHED_AGAINST_ITS_WILL);
                began.remove(Moment.BROKEN);
            }
            case SHEATHED, SHEATHED_AGAINST_ITS_WILL -> {
                began.remove(Moment.DRAWN);
                began.remove(Moment.TAKEN_UP);
                // In its scabbard it sleeps.
                jackal.breakOff();
                began.remove(Moment.SMOKES);
            }
            case CROSSING -> began.remove(Moment.UNCROSSED);
            case BROKEN -> began.remove(Moment.CAUGHT);
            case MOVED_OVER -> end(Moment.CROSSING);
            case LEARNT -> learntFrom = null;
            default -> {}
        }
        began.put(moment, now);
    }

    /** The holder puts it away, whatever it wants. */
    void beginSheathing() {
        begin(now - pulledAt < PULLED_JUST_NOW_TICKS ? Moment.SHEATHED_AGAINST_ITS_WILL : Moment.SHEATHED);
    }

    /** The blade snaps. @param body whoever has it in hand, the holder or their Stand */
    void beginBreaking(LivingEntity body) {
        begin(Moment.BROKEN);
        begin(Moment.SMOKES);
        brokeIn = body;
    }

    void end(Moment moment) {
        Integer at = began.remove(moment);
        if (moment == Moment.CROSSING && at != null) {
            began.put(Moment.UNCROSSED, now - Gesture.skippedTicks(now - at));
        } else if (moment == Moment.BROKEN && phase == null) {
            // It has let go of them, and what is left of the blade goes home into its scabbard.
            begin(Moment.SHEATHED);
        }
    }

    void tick() {
        now++;
        GripView view = GripView.of(holder);
        WillPhase phaseNow = view == null ? null : view.phase();
        int percentNow = view == null ? 0 : view.erosionPercent();
        if (phaseNow == WillPhase.FIT && phase == WillPhase.FIT && percentNow < erosionPercent) {
            BladeSounds.struggles(holder, since(Moment.STRUGGLES, 0));
            begin(Moment.STRUGGLES);
        }
        erosionPercent = percentNow;
        if (phaseNow != phase) {
            if (phase == WillPhase.FIT) {
                hadFit = since(Moment.BROKEN, 0) < 0;
                fitEndedAt = now;
            }
            phase = phaseNow;
            phaseSince = now;
        }
        if (phase == WillPhase.PULL) {
            pulledAt = now;
        }
        if (since(Moment.LEARNT, 0) == Moment.STRIKER_KNOWN_AFTER_TICKS) {
            learntFrom = whoStruck();
            jackal.lookAt(learntFrom);
        }
        for (Moment moment : Moment.values()) {
            Integer at = began.get(moment);
            if (at != null && now - at >= moment.ticks()) {
                end(moment);
            }
        }
        if (since(Moment.SMOKES, 0) % SMOKE_APART_TICKS == SMOKES_FROM_TICKS) {
            Grains.smoke(brokeIn);
        }
        jackal.tick();
        willBefore = will;
        momentumBefore = momentum;
        sheenBefore = sheen;
        hangsBefore = hangs;
        ledBefore = led;
        shadeOutBefore = shadeOut;
        will += FOLLOWS_PER_TICK * ((view == null || phase == WillPhase.OBEYING ? 0 : view.erosionPercent() / 100F) - will);
        momentum += FOLLOWS_PER_TICK * ((view == null ? 0 : (float) view.momentum() / Grip.MAX_MOMENTUM) - momentum);
        sheen += FOLLOWS_PER_TICK * (sheenWanted() - sheen);
        hangs = Mth.approach(hangs, phase == WillPhase.REST ? 1 : 0, 1 / HANGS_WITHIN_TICKS);
        boolean after = view != null && view.isAfterSomebody();
        shadeOut = Mth.approach(shadeOut, after ? 1 : 0, 1 / (after ? SHADE_OUT_WITHIN_TICKS : SHADE_BACK_WITHIN_TICKS));
        led();
        pull();
        BladeSounds.during(this, holder);
    }

    /** Creatures and Stands are dragged along in ways of their own. */
    private void led() {
        boolean inFit = phase == WillPhase.FIT && holder instanceof Player && SwordHand.of(holder) != null;
        boolean isBusy = MoveView.of(holder, 0) != null || Gesture.of(holder, 0) != null;
        led = inFit && !isBusy ? Math.min(1, led + 1 / LED_WITHIN_TICKS)
                : Math.max(0, led - 1 / (isBusy ? LET_GO_WITHIN_TICKS : LED_WITHIN_TICKS));
    }

    private float sheenWanted() {
        if (phase == WillPhase.FIT) {
            return 1;
        }
        return phase == WillPhase.REST ? SwordForm.SHINES_IN_REST_SHARE : Mth.lerp(will, SwordForm.SHINES_WHEN_CALM_SHARE, 1);
    }

    /** Whom the sword is after now, if they are anywhere near this player. */
    @Nullable
    LivingEntity wanted() {
        GripView view = GripView.of(holder);
        return view != null && holder.level().getEntity(view.wantedId()) instanceof LivingEntity being ? being : null;
    }

    @Nullable
    private LivingEntity whoStruck() {
        DamageSource last = holder.getLastDamageSource();
        return last != null && last.getEntity() instanceof LivingEntity being && being != holder ? being : wanted();
    }

    /** Now and then the blade turns to the one it wants, and lets go again. */
    private void pull() {
        if (phase != WillPhase.PULL) {
            pullsAt = null;
            nextPullAt = now + PULLS_APART_AT_FULL_WILL_TICKS / 2;
            return;
        }
        if (now < nextPullAt) {
            return;
        }
        pullsAt = wanted();
        pullBegan = now;
        if (pullsAt != null) {
            BladeSounds.pulls(holder, will);
        }
        nextPullAt = now + (int) (Mth.lerp(will, PULLS_APART_TICKS, PULLS_APART_AT_FULL_WILL_TICKS) * (0.75F + 0.5F * holder.getRandom().nextFloat()));
    }

    // -- What the painters ask ---------------------------------------------------------------------------------------------------

    /** Null as long as no sword has a hold on them: it sleeps. */
    @Nullable
    public WillPhase phase() {
        return phase;
    }

    public float phaseTicks(float partialTick) {
        return now - phaseSince + partialTick;
    }

    public Apparition jackal() {
        return jackal;
    }

    /** For everything that goes on without end. */
    public float ticks(float partialTick) {
        return now + partialTick;
    }

    /** How long ago this has happened, or -1 when nothing of it is to be seen any more. */
    public float since(Moment moment, float partialTick) {
        Integer at = began.get(moment);
        return at == null ? -1 : now - at + partialTick;
    }

    /** How far the shade of a fit lies on the holder's face, 0 to {@link #FACE_DARK}. When the blade breaks it is gone at once. */
    public int faceDarkness(float partialTick) {
        if (since(Moment.BROKEN, partialTick) >= 0) {
            return 0;
        }
        if (phase == WillPhase.FIT) {
            return Math.min(FACE_DARK, 1 + (int) (phaseTicks(partialTick) / FACE_DARKENS_TICKS));
        }
        float left = hadFit ? now - fitEndedAt + partialTick : Float.MAX_VALUE;
        for (int i = 0; i < FACE_DARK; i++) {
            left -= FACE_CLEARS_TICKS[i];
            if (left < 0) {
                return FACE_DARK - i;
            }
        }
        return 0;
    }

    /** 0 to 1. */
    public float will(float partialTick) {
        return Mth.lerp(partialTick, willBefore, will);
    }

    /** 0 to 1. */
    public float momentum(float partialTick) {
        return Mth.lerp(partialTick, momentumBefore, momentum);
    }

    /** How far up the back its light goes, as a share of the blade. */
    public float sheen(float partialTick) {
        return Mth.lerp(partialTick, sheenBefore, sheen);
    }

    /** How far the point sinks while it rests after a fit, 0 to 1. */
    public float hangs(float partialTick) {
        float share = Mth.lerp(partialTick, hangsBefore, hangs);
        return share * share * (3 - 2 * share);
    }

    /** How far the second blade has come out from behind a sword that is not its own, 0 to 1: all the way while it is after somebody. */
    public float shadeOut(float partialTick) {
        float share = Mth.lerp(partialTick, shadeOutBefore, shadeOut);
        return share * share * (3 - 2 * share);
    }

    /** How far the arm of a player is stretched out after the blade, 0 to 1: in a fit, while it makes no stroke. */
    public float led(float partialTick) {
        float share = Mth.lerp(partialTick, ledBefore, led);
        return share * share * (3 - 2 * share);
    }

    /** Where the blade leads them: to the one it wants, or straight ahead. */
    public Vec3 ledTo(float partialTick) {
        Vec3 wanted = heartOf(wanted());
        return wanted == null ? holder.getEyePosition(partialTick)
                .add(Vec3.directionFromRotation(0, holder.getViewYRot(partialTick)).scale(LED_AHEAD_BLOCKS)) : wanted;
    }

    /** How long ago it began to pull at somebody, or -1 when it does not. */
    public float sincePull(float partialTick) {
        return pullsAt == null ? -1 : now - pullBegan + partialTick;
    }

    /** How hard it pulls now: 0 not at all, 1 as far as it can, a little more in the jerk with which it begins. */
    public float pull(float partialTick) {
        float ticks = sincePull(partialTick);
        if (ticks < 0) {
            return 0;
        }
        if (ticks < PULL_IN_TICKS) {
            float share = ticks / PULL_IN_TICKS;
            return share * share * (3 - 2 * share) + 0.35F * Mth.sin(share * Mth.PI);
        }
        float out = ticks - PULL_IN_TICKS - PULL_HOLD_TICKS;
        return out <= 0 ? 1 : out >= PULL_OUT_TICKS ? 0 : 0.5F + 0.5F * Mth.cos(out / PULL_OUT_TICKS * Mth.PI);
    }

    /** Where the one it pulls at stands; null when it does not pull. */
    @Nullable
    public Vec3 pullsTo() {
        return heartOf(pullsAt);
    }

    /** Where the one stands whose blow it has just learnt; null when nobody knows. */
    @Nullable
    public Vec3 learntFrom() {
        return heartOf(learntFrom);
    }

    /** By their own partial tick: only one of the holder and them may stand in stopped time. */
    @Nullable
    private static Vec3 heartOf(@Nullable LivingEntity being) {
        return being == null || being.isRemoved() ? null
                : being.getPosition(FxTime.partialOf(being)).add(0, being.getBbHeight() * 0.6, 0);
    }
}
