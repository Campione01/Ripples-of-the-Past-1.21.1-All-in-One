package rotp.addons.kingcrimson.epitaph.clip;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Quaterniond;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipEvents.ClipEvent;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipEvents.Kind;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.EntityTrack;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.record.TrackFrame;

/**
 * What a clip of the manga form can be about for the sake of the creature or the player under the crosshair, foe or not
 * (decided 2026-12-30): whatever happens to that one and whatever it does, down to a second in which it only stands. None
 * of it is fixed (EpitaphSession.fixes): it is shown.
 */
final class EpitaphClipTarget {
    /**
     * With somebody under the crosshair the events stand on three steps, each this much higher than the one below, more than
     * anything is worth by itself (the highest is about 300, EpitaphClipEvents). At the top a blow that takes something from the
     * one who foresees, or kills him: nothing else comes before the one he points at (decided 2026-12-31). Then that one, by
     * the table (worth). At the bottom all else that is done to him, worth what it always is: a miss, a dodge, an effect
     * alone, of anybody but the one he points at. There too, under all of it, is what that one does out of the picture: the
     * clip is seen from the eye of his own foreseen self, whose look is not turned for its sake, and would be empty.
     */
    private static final int STEP = 500;
    /** Its ordinary movement is looked at in pieces of this length, each an event of its own: the shortest clip. */
    private static final int PIECE_TICKS = EpitaphClip.MIN_TICKS;
    /** It walks when it goes this far in a piece, and stirs when it turns its head this far. */
    private static final double WALK_BLOCKS = 1.0D;
    private static final float STIR_DEGREES = 20.0F;
    /** More than this in one tick is no step but a leap from place to place (an enderman, an ender pearl). */
    private static final double LEAP_BLOCKS = 4.0D;
    /** A drop this deep is a fall, when it goes this fast at its end: no jump, no step down, no climb down a ladder. */
    private static final double FALL_BLOCKS = 2.0D;
    private static final double FALL_SPEED = 0.4D;

    private final EpitaphClipEvents.Context context;
    private final ActorKey target;
    private final EntityTrack track;
    private final LivingEntity body;
    private final EpitaphClipScope scope;
    /** The last tick of its future: of the room, or of its own track if that ended before. */
    private final int last;
    private final Map<Integer, Boolean> onScreen = new HashMap<>();
    private final List<ClipEvent> events = new ArrayList<>();

    private EpitaphClipTarget(EpitaphClipEvents.Context context, EntityTrack track, LivingEntity body, EpitaphClipScope scope) {
        this.context = context;
        this.target = track.key();
        this.track = track;
        this.body = body;
        this.scope = scope;
        this.last = Math.min(track.lastTick(), context.lived - 1);
    }

    /** The one table of what its events are worth among themselves. */
    static int worth(Kind kind) {
        return switch (kind) {
            // the end of it: nothing comes after
            case DEATH -> 10;
            // done to it, by the caster's foreseen self as by anybody: what its end comes from
            case HIT -> 9;
            // its own attack on the caster that takes nothing from him: it is fixed for him, so before one that is only shown
            case DODGE -> 8;
            // its own attack on somebody else
            case STRIKE -> 7;
            // it goes over an edge and is somewhere else afterwards, hurt or not
            case FALL -> 6;
            // somebody puts an effect on it: to be seen by little more than its particles
            case AFFLICTION -> 5;
            // it changes something: a block, an egg, a seat, or its own place at one leap
            case DEED -> 4;
            // it goes its way
            case WALK -> 3;
            // it stands and looks about
            case STIR -> 2;
            // it does nothing, and that is its future too
            case QUIET -> 1;
        };
    }

    /**
     * The one under the crosshair in this record; null for nobody there, and for one that is dead or out of the loaded world
     * by now, for then nothing of its future will come.
     */
    @Nullable
    static EpitaphClipTarget of(EpitaphClipEvents.Context context, EpitaphClipScope scope) {
        ActorKey target = scope.target();
        EntityTrack track = target.isNone() ? null : context.record.track(target);
        LivingEntity body = track == null ? null : context.realBody.apply(target.id());
        return body == null || !body.isAlive() ? null : new EpitaphClipTarget(context, track, body, scope);
    }

    /** Its events with those of the caster, each on its step. */
    List<ClipEvent> with(List<ClipEvent> his) {
        fromTheRecord();
        fromTheTrack();
        for (ClipEvent event : his) {
            if (takesFromHim(event)) {
                events.add(scored(event, 2 * STEP + event.score()));
            } else if (event.attacker().equals(target) && isOnScreen(event.hit())) {
                events.add(scored(event, STEP + worth(Kind.DODGE)));
            } else {
                events.add(event);
            }
        }
        return events;
    }

    private static boolean takesFromHim(ClipEvent event) {
        return event.kind() == Kind.DEATH || event.op() instanceof RecordedOp.Damage damage && damage.lost() > 0.0F;
    }

    private static ClipEvent scored(ClipEvent event, int score) {
        return new ClipEvent(event.op(), event.victim(), event.hit(), event.causeStart(), event.effectEnd(), score, event.player(),
                event.kind(), event.attacker(), event.unseen(), event.attackTick(), event.fated());
    }

    // One event of a kind for a tick at the most: what is done to it (its death, else the tick's last blow, else an effect),
    // what it does to others, and what else it changes.
    private void fromTheRecord() {
        for (int tick = 0; tick <= last; tick++) {
            RecordedOp done = null;
            RecordedOp strike = null;
            RecordedOp deed = null;
            for (RecordedOp op : context.record.ops(tick)) {
                if (op instanceof RecordedOp.EffectRemoved) {
                    continue;
                }
                ActorKey victim = EpitaphClipEvents.victim(op);
                if (victim.equals(target) && !(op instanceof RecordedOp.Effect && byIt(context.attackerOf(op)))) {
                    done = outranks(op, done) ? op : done;
                } else if (strikes(op, victim)) {
                    strike = outranks(op, strike) ? op : strike;
                } else if (deed == null && changes(op)) {
                    deed = op;
                }
            }
            if (done != null) {
                ActorKey attacker = context.attackerOf(done);
                var window = context.window(done, tick, attacker, directOf(done));
                Kind kind = done instanceof RecordedOp.Death ? Kind.DEATH : done instanceof RecordedOp.Effect ? Kind.AFFLICTION : Kind.HIT;
                int start = byFall(done) ? Math.min(window.start(), fallTo(tick, window.end())) : window.start();
                add(kind, done, tick, start, window.end(), context.root(attacker));
            }
            if (strike != null) {
                var window = context.window(strike, tick, strike instanceof RecordedOp.Spawn || strike instanceof RecordedOp.Explode
                        ? target : context.attackerOf(strike), directOf(strike));
                add(Kind.STRIKE, strike, tick, window.start(), window.end(), target);
            }
            if (deed != null) {
                moment(Kind.DEED, deed, tick);
            }
        }
    }

    // a death before a blow before an effect; of two of a kind the later one
    private static boolean outranks(RecordedOp op, @Nullable RecordedOp than) {
        return than == null || rank(op) >= rank(than);
    }

    private static int rank(RecordedOp op) {
        return op instanceof RecordedOp.Death ? 2 : op instanceof RecordedOp.Damage ? 1 : 0;
    }

    private boolean byIt(ActorKey doer) {
        return !doer.isNone() && context.root(doer).equals(target);
    }

    // An attack of its own on anybody but the caster: a blow that landed, a harmful effect it gave, a shot, a blast.
    private boolean strikes(RecordedOp op, ActorKey victim) {
        return switch (op) {
            case RecordedOp.Damage damage -> byIt(context.attackerOf(op)) && onAnother(victim);
            case RecordedOp.Death death -> byIt(context.attackerOf(op)) && onAnother(victim);
            case RecordedOp.Effect effect -> byIt(context.attackerOf(op)) && onAnother(victim)
                    && effect.effect().getEffect().value().getCategory() == MobEffectCategory.HARMFUL;
            case RecordedOp.Spawn spawn -> byIt(spawn.actor()) && isShot(spawn.child());
            case RecordedOp.Explode blast -> byIt(blast.actor()) || byIt(blast.origin());
            default -> false;
        };
    }

    private boolean onAnother(ActorKey victim) {
        ActorKey struck = context.root(victim);
        return !struck.equals(target) && !struck.equals(context.caster);
    }

    private boolean isShot(ActorKey child) {
        var phantom = context.room.info(child);
        return phantom != null && phantom.entity instanceof Projectile;
    }

    // What it changes about itself or the world, beside its attacks.
    private boolean changes(RecordedOp op) {
        return switch (op) {
            case RecordedOp.SetBlock block -> byIt(op.actor());
            case RecordedOp.DestroyBlock block -> byIt(op.actor());
            case RecordedOp.Spawn spawn -> byIt(op.actor());
            case RecordedOp.StandSummon stand -> byIt(op.actor());
            case RecordedOp.ItemMoves moves -> byIt(op.actor());
            case RecordedOp.Action action -> byIt(op.actor()) && action.state() != null && action.state().hasAction();
            case RecordedOp.Effect effect -> byIt(context.attackerOf(op));
            // of its own only: its arrow is gone from the room when it hits
            case RecordedOp.Mount mount -> op.actor().equals(target);
            case RecordedOp.Remove gone -> op.actor().equals(target);
            default -> false;
        };
    }

    private static ActorKey directOf(RecordedOp op) {
        if (op instanceof RecordedOp.Spawn spawn) {
            return spawn.child();
        }
        if (op instanceof RecordedOp.Effect effect) {
            return effect.actor();
        }
        DamageSource source = EpitaphClipEvents.source(op);
        return ActorKey.of(source == null ? null : source.getDirectEntity());
    }

    private static boolean byFall(RecordedOp op) {
        DamageSource source = EpitaphClipEvents.source(op);
        return source != null && source.is(DamageTypeTags.IS_FALL);
    }

    // What nobody noted, for it is only in where it was: its falls, its leaps, and its ordinary movement, piece by piece.
    private void fromTheTrack() {
        if (!fliesOrSwims()) {
            for (int tick = track.firstTick() + 1; tick <= last; tick++) {
                int landed = dropEnd(tick);
                if (landed >= tick) {
                    if (falls(tick, landed)) {
                        int start = Math.max(0, tick - EpitaphClip.WIND_UP_TICKS);
                        add(Kind.FALL, null, tick, start, Math.min(Math.min(landed + EpitaphClip.AFTER_TICKS, last),
                                start + EpitaphClip.MAX_TICKS - 1), ActorKey.NONE);
                    }
                    tick = landed;
                }
            }
        }
        for (int from = track.firstTick(); from + PIECE_TICKS - 1 <= last; from += PIECE_TICKS) {
            double way = 0.0D;
            float turned = 0.0F;
            for (int tick = from + 1; tick < from + PIECE_TICKS; tick++) {
                double step = step(tick);
                way += step <= LEAP_BLOCKS ? step : 0.0D;
                turned = Math.max(turned, Mth.degreesDifferenceAbs(track.frame(from).yHeadRot(), track.frame(tick).yHeadRot()));
            }
            Kind kind = way >= WALK_BLOCKS ? Kind.WALK : turned >= STIR_DEGREES ? Kind.STIR : Kind.QUIET;
            add(kind, null, from + PIECE_TICKS / 2, from, from + PIECE_TICKS - 1, ActorKey.NONE);
        }
        for (int tick = track.firstTick() + 1; tick <= last; tick++) {
            if (step(tick) > LEAP_BLOCKS) {
                moment(Kind.DEED, null, tick);
            }
        }
    }

    private double step(int tick) {
        return track.frame(tick).position().distanceTo(track.frame(tick - 1).position());
    }

    private boolean fliesOrSwims() {
        return body instanceof FlyingMob || body instanceof FlyingAnimal || body instanceof WaterAnimal || body.isNoGravity();
    }

    // The last tick of the drop this tick is in, one tick lower than the other; the tick before it when it is in none.
    private int dropEnd(int tick) {
        int end = tick - 1;
        while (end + 1 <= last && track.frame(end + 1).y() < track.frame(end).y() - 1.0E-3D) {
            end++;
        }
        return end;
    }

    // from its first tick lower than the edge to its last
    private boolean falls(int from, int to) {
        double fastest = 0.0D;
        for (int tick = from; tick <= to; tick++) {
            fastest = Math.max(fastest, track.frame(tick - 1).y() - track.frame(tick).y());
        }
        return track.frame(from - 1).y() - track.frame(to).y() >= FALL_BLOCKS && fastest >= FALL_SPEED;
    }

    // Where a clip of what a fall did to it begins: as it goes over the edge, if the longest clip reaches back so far.
    private int fallTo(int tick, int end) {
        int from = Math.min(tick, last);
        while (from > track.firstTick() && track.frame(from).y() >= track.frame(from - 1).y() - 1.0E-3D && tick - from < 2) {
            from--;
        }
        while (from > track.firstTick() && track.frame(from).y() < track.frame(from - 1).y() - 1.0E-3D) {
            from--;
        }
        return Math.max(0, Math.max(from - EpitaphClip.AFTER_TICKS, end - EpitaphClip.MAX_TICKS + 1));
    }

    // something of one moment, with half a second before it and after it
    private void moment(Kind kind, @Nullable RecordedOp op, int tick) {
        add(kind, op, tick, Math.max(0, tick - EpitaphClip.WIND_UP_TICKS), Math.min(tick + EpitaphClip.WIND_UP_TICKS - 1, last),
                ActorKey.NONE);
    }

    private void add(Kind kind, @Nullable RecordedOp op, int tick, int start, int end, ActorKey attacker) {
        int score = worth(kind) + (isOnScreen(tick) ? STEP : 0);
        events.add(new ClipEvent(op, target.id(), tick, start, end, score, body instanceof Player, kind, attacker, false, tick));
    }

    // Whether the eye of the clip, that of the caster's phantom, has it before it at this tick, with no blocks between. Asked
    // once a tick of its future.
    private boolean isOnScreen(int tick) {
        return tick <= last && onScreen.computeIfAbsent(tick, this::look);
    }

    private boolean look(int tick) {
        Vec3 at = track.frame(tick).position();
        AABB box = body.getBoundingBox().move(at.subtract(body.position()));
        ServerPlayer user = scope.user();
        EntityTrack his = context.record.track(context.caster);
        Vec3 eye = user.getEyePosition();
        Quaterniond view = EpitaphClipView.orientation(user.getYRot(), user.getXRot());
        if (his != null) {
            TrackFrame then = his.frame(tick);
            eye = then.position().add(0.0D, user.getEyeHeight(), 0.0D);
            view = EpitaphClipView.orientation(then.yHeadRot(), then.xRot());
        }
        return EpitaphClipView.onScreen(context.room.level(), eye, view, box);
    }
}
