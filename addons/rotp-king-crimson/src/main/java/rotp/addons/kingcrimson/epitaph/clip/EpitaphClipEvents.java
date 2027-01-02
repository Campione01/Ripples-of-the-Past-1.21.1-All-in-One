package rotp.addons.kingcrimson.epitaph.clip;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.EntityTrack;
import rotp.addons.kingcrimson.epitaph.record.EpitaphRecord;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxRoom;
import rotp.core.api.damage.LateDefences;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.power.NativeGifts;

/**
 * What a clip of the manga form can be about (revision 3, R1-R7 and R11): what is done to the one who foresees. Each
 * attack on him that the room made is one event, a HIT (an injury, his death or a harmful effect, by an attacker) or a
 * DODGE (an attack made at him that did not land). Nothing he or his Stand does, and nothing done to anybody else, is an
 * event; nor is what nobody did to him (a fall, fire). With a creature or a player under his crosshair, whatever happens
 * to that one and whatever it does are events too, and only a blow that lands on him comes before them (EpitaphClipTarget).
 */
public final class EpitaphClipEvents {
    /** The first four are done to somebody; the others only the one under the crosshair does (EpitaphClipTarget.worth). */
    public enum Kind { HIT, DEATH, AFFLICTION, DODGE, STRIKE, FALL, DEED, WALK, STIR, QUIET }

    /**
     * @param op         the op of the result (a Damage, Death or Effect), or the Attack of a dodge; null for a fall, a way or
     *                   a rest of the one under the crosshair, which are in its track alone
     * @param victim     whom the event is about: the one who foresees, or the one under his crosshair
     * @param attacker   the root whose attack it was (the user of a Stand, the shooter of an arrow)
     * @param unseen     whether the one who foresees had not seen that attacker by the attack
     * @param attackTick when the attack was made: the shot, the blast, the blow, the Stand's move
     * @param fated      whether it is a node of a running fate, which the room was told to bring about on him (no attacker
     *                   of the room did it): nothing is carried out for it, it is shown
     */
    public record ClipEvent(@Nullable RecordedOp op, int victim, int hit, int causeStart, int effectEnd, int score, boolean player,
            Kind kind, ActorKey attacker, boolean unseen, int attackTick, boolean fated) {
        public ClipEvent(RecordedOp op, int victim, int hit, int causeStart, int effectEnd, int score, boolean player,
                Kind kind, ActorKey attacker, boolean unseen, int attackTick) {
            this(op, victim, hit, causeStart, effectEnd, score, player, kind, attacker, unseen, attackTick, false);
        }

        public ClipEvent(RecordedOp op, int victim, int hit, int causeStart, int effectEnd, int score, boolean player) {
            this(op, victim, hit, causeStart, effectEnd, score, player, Kind.HIT, ActorKey.NONE, false, hit, false);
        }

        boolean containedBy(int start, int end) {
            return causeStart >= start && effectEnd < end;
        }
    }

    /** A shot that passes farther than this from him, by an attacker he saw, never came near him. */
    static final double DODGE_REACH = 4.0D;
    /** A shot that moves less than a hundredth of a block in a tick lies still: its flight is over. */
    private static final double AT_REST_SQR = 1.0E-4D;
    /** How long a Stand's move may take to land after it comes out. */
    private static final int STAND_MOVE_TICKS = 20;
    static final int UNSEEN_BONUS = 80;
    /** What any attack on him is worth before what it does: a hit and a dodge alike. */
    static final int HIT_BASE = 40;
    /**
     * What a node of fate is worth above what it does: more than anything the room's creatures can make of him (the highest
     * is about 300), for the prediction that began ahead of a fate is about that fate (the owner, 2026-12-06).
     */
    public static final int FATED_BONUS = 1000;

    private EpitaphClipEvents() {}

    public static List<ClipEvent> of(EpitaphRecord record, int lived, EpitaphClipScope scope, SandboxRoom room,
            IntFunction<LivingEntity> realBody) {
        Context context = new Context(record, lived, room, realBody, scope.caster());
        // null with nobody under the crosshair: then the list is what it always was, and with it every draw of the chooser
        EpitaphClipTarget aimed = EpitaphClipTarget.of(context, scope);
        List<ClipEvent> events = new ArrayList<>();
        LivingEntity caster = realBody.apply(context.caster.id());
        if (!realVictim(caster)) {
            // he could not be copied: nothing is known of what will be done to him
            return aimed == null ? List.of() : List.copyOf(aimed.with(events));
        }
        List<Attack> attacks = context.attacks();
        for (int tick = 0; tick < lived; tick++) {
            // one outcome per blow (EP3-08): his death in a tick is that tick's one outcome; else the tick's last damage
            // (R4: it leaves the health the tick left); a harmful effect is its own outcome only when no hit of its
            // giver's came with it
            RecordedOp death = null;
            RecordedOp lastHit = null;
            List<RecordedOp> effects = new ArrayList<>();
            for (RecordedOp op : record.ops(tick)) {
                if (!victim(op).equals(context.caster) || op instanceof RecordedOp.EffectRemoved
                        || op instanceof RecordedOp.Effect effect && effect.effect().getEffect().value().getCategory() != MobEffectCategory.HARMFUL) {
                    continue;
                }
                if (op instanceof RecordedOp.Death) {
                    death = death == null ? op : death;
                } else if (op instanceof RecordedOp.Damage) {
                    lastHit = op;
                } else {
                    effects.add(op);
                }
            }
            List<RecordedOp> outcome = new ArrayList<>();
            if (death != null) {
                outcome.add(death);
            } else {
                java.util.Set<Integer> struck = new java.util.HashSet<>();
                for (RecordedOp op : record.ops(tick)) {
                    if (op instanceof RecordedOp.Damage && victim(op).equals(context.caster)) {
                        struck.add(context.root(context.attackerOf(op)).id());
                    }
                }
                if (lastHit != null) {
                    outcome.add(lastHit);
                }
                for (RecordedOp effect : effects) {
                    if (struck.add(context.root(context.attackerOf(effect)).id())) {
                        outcome.add(effect);
                    }
                }
            }
            for (RecordedOp op : outcome) {
                ClipEvent event = context.result(op, tick, caster, attacks);
                if (event != null) {
                    events.add(event);
                }
            }
        }
        for (Attack attack : attacks) {
            ClipEvent dodge = context.dodge(attack, caster);
            if (dodge != null) {
                events.add(dodge);
            }
        }
        for (SandboxRoom.Fated moment : room.fated()) {
            ClipEvent fated = context.fated(moment, caster);
            if (fated != null) {
                events.add(fated);
            }
        }
        if (aimed != null) {
            events = aimed.with(events);
        }
        events.sort(java.util.Comparator.comparingInt(ClipEvent::hit));
        return List.copyOf(events);
    }

    static boolean realVictim(@Nullable LivingEntity body) {
        return body != null && body.isAlive() && !body.getType().is(FateLedger.EXEMPT);
    }

    static ActorKey victim(RecordedOp op) {
        return switch (op) {
            case RecordedOp.Damage damage -> damage.victim();
            case RecordedOp.Death death -> death.victim();
            case RecordedOp.Effect effect -> effect.victim();
            case RecordedOp.EffectRemoved removal -> removal.victim();
            default -> ActorKey.NONE;
        };
    }

    @Nullable
    static DamageSource source(RecordedOp op) {
        return switch (op) {
            case RecordedOp.Damage damage -> damage.source();
            case RecordedOp.Death death -> death.source();
            default -> null;
        };
    }

    static ActorKey attacker(RecordedOp op) {
        DamageSource source = source(op);
        if (source != null && source.getEntity() != null) {
            return ActorKey.of(source.getEntity());
        }
        if (source != null && source.getDirectEntity() != null && !op.actor().isNone()
                && !op.actor().equals(victim(op))) {
            return op.actor();
        }
        return op.actor().equals(victim(op)) ? ActorKey.NONE : op.actor();
    }

    /** One attack made at the one who foresees: the shots of a volley or the fangs of one cast are one. */
    record Attack(RecordedOp.Attack op, int tick, List<ActorKey> parts) {}

    static final class Context {
        final EpitaphRecord record;
        final int lived;
        final SandboxRoom room;
        final IntFunction<LivingEntity> realBody;
        final ActorKey caster;
        /** By root: the tick the caster's phantom first saw it. */
        final Map<Integer, Integer> noticed = new HashMap<>();
        /** By attacker (as a blow names it): the ticks of its blows, on anybody. */
        final Map<Integer, List<Integer>> blows = new HashMap<>();
        /** By child: the tick it was spawned. */
        final Map<Integer, Integer> spawned = new HashMap<>();
        /** Attacks that landed: by the attack entity, or by the attacker and tick of a blast. */
        final java.util.Set<Attack> landed = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

        Context(EpitaphRecord record, int lived, SandboxRoom room, IntFunction<LivingEntity> realBody, int caster) {
            this.record = record;
            this.lived = lived;
            this.room = room;
            this.realBody = realBody;
            this.caster = new ActorKey(caster);
            for (int tick = 0; tick <= Math.min(lived, record.foresight()); tick++) {
                for (RecordedOp op : record.ops(tick)) {
                    if (op instanceof RecordedOp.Noticed seen && seen.actor().equals(this.caster)) {
                        noticed.putIfAbsent(seen.entity().id(), tick);
                        var phantom = room.info(seen.entity());
                        if (phantom != null && phantom.entity instanceof rotp.core.powersystem.standpower.entity.StandEntity) {
                            // a Stand is seen as its user's: its root
                            noticed.putIfAbsent(root(seen.entity()).id(), tick);
                        }
                    } else if (op instanceof RecordedOp.Damage || op instanceof RecordedOp.Death) {
                        blows.computeIfAbsent(blowBy(op).id(), id -> new ArrayList<>()).add(tick);
                    } else if (op instanceof RecordedOp.Spawn spawn) {
                        spawned.putIfAbsent(spawn.child().id(), tick);
                    }
                }
            }
        }

        // The attacker a blow names, a child mapped to whoever made it.
        ActorKey blowBy(RecordedOp op) {
            ActorKey attacker = attacker(op);
            DamageSource source = source(op);
            EntityTrack track = record.track(ActorKey.of(source == null ? null : source.getDirectEntity()));
            if (track != null && track.isChild() && !track.owner().isNone()) {
                attacker = track.owner();
            }
            return attacker;
        }

        // The root a phantom belongs to: itself, the user of a Stand, the maker of a child.
        ActorKey root(ActorKey key) {
            if (key.isNone()) {
                return key;
            }
            var phantom = room.info(key);
            if (phantom != null) {
                return phantom.owner.isNone() ? key : phantom.owner;
            }
            EntityTrack track = record.track(key);
            return track != null && !track.owner().isNone() ? track.owner() : key;
        }

        boolean mine(ActorKey attacker) {
            return attacker.isNone() || root(attacker).equals(caster) || attacker.equals(caster);
        }

        boolean unseen(ActorKey attacker, int tick) {
            Integer seen = noticed.get(root(attacker).id());
            return seen == null || seen > tick;
        }

        // whose attack an outcome is: the maker of a shot, the user of a Stand, the giver of an effect
        ActorKey attackerOf(RecordedOp op) {
            if (op instanceof RecordedOp.Effect effect) {
                EntityTrack track = record.track(effect.actor());
                return track != null && track.isChild() && !track.owner().isNone() ? track.owner() : effect.actor();
            }
            return blowBy(op);
        }

        List<Attack> attacks() {
            Map<String, Attack> grouped = new java.util.LinkedHashMap<>();
            java.util.Set<ActorKey> shots = new java.util.HashSet<>();
            for (int tick = 0; tick < lived; tick++) {
                for (RecordedOp op : record.ops(tick)) {
                    if (op instanceof RecordedOp.Attack attack && attack.aimedAt().equals(caster) && !mine(attack.attacker())) {
                        if (attack.kind() == RecordedOp.AttackKind.EXPLOSION && !attack.attack().isNone() && shots.contains(attack.attack())) {
                            // the blast of a shot already noted is part of that shot's attempt: one shot, one outcome (R3-01)
                            continue;
                        }
                        if (attack.kind() == RecordedOp.AttackKind.PROJECTILE && !attack.attack().isNone()) {
                            shots.add(attack.attack());
                        }
                        int at = tick;
                        String key = at + ":" + attack.attacker().id() + ":" + attack.kind() + ":" + attack.slot()
                                + (attack.kind() == RecordedOp.AttackKind.STAND ? ":" + attack.attack().id() : "");
                        Attack made = grouped.computeIfAbsent(key, k -> new Attack(attack, at, new ArrayList<>()));
                        if (!attack.attack().isNone()) {
                            made.parts().add(attack.attack());
                        }
                    }
                }
            }
            return new ArrayList<>(grouped.values());
        }

        // A result on him, by an attacker: a hit, his death, or a harmful effect.
        @Nullable
        ClipEvent result(RecordedOp op, int tick, LivingEntity caster, List<Attack> attacks) {
            ActorKey attacker = attackerOf(op);
            if (mine(attacker) || attacker.equals(victim(op))) {
                return null;
            }
            DamageSource source = source(op);
            ActorKey direct = ActorKey.of(source == null ? null : source.getDirectEntity());
            if (op instanceof RecordedOp.Effect effect) {
                direct = effect.actor();
            }
            // what it landed of an attack noted as it was made
            int attackTick = tick;
            for (Attack attack : attacks) {
                if (attack.tick() <= tick && carries(attack, tick, attacker, direct, source)) {
                    landed.add(attack);
                    attackTick = attack.tick();
                }
            }
            Window window = window(op, tick, attacker, direct);
            Kind kind = op instanceof RecordedOp.Death ? Kind.DEATH : op instanceof RecordedOp.Effect ? Kind.AFFLICTION : Kind.HIT;
            boolean unseen = unseen(attacker, attackTick);
            boolean projectile = source != null && source.is(DamageTypeTags.IS_PROJECTILE);
            int score = base(op, kind, caster) + bonuses(attacker, unseen, window.action, projectile);
            return new ClipEvent(op, caster.getId(), tick, window.start, window.end, score, true, kind, root(attacker), unseen,
                    Math.min(attackTick, tick));
        }

        // What a node of fate did to him in the room: his death, his hurt, an effect put on him. Nobody of the room made it.
        @Nullable
        ClipEvent fated(SandboxRoom.Fated moment, LivingEntity caster) {
            RecordedOp op = moment.op();
            int tick = moment.tick();
            if (tick >= lived || !victim(op).equals(this.caster)) {
                return null;
            }
            Kind kind = op instanceof RecordedOp.Death ? Kind.DEATH : op instanceof RecordedOp.Effect ? Kind.AFFLICTION : Kind.HIT;
            Window window = window(op, tick, ActorKey.NONE, ActorKey.NONE);
            return new ClipEvent(op, caster.getId(), tick, window.start, window.end, FATED_BONUS + base(op, kind, caster), true,
                    kind, ActorKey.NONE, false, tick, true);
        }

        // An attack made at him that nothing of landed: one dodge.
        @Nullable
        ClipEvent dodge(Attack attack, LivingEntity caster) {
            RecordedOp.Attack op = attack.op();
            if (landed.contains(attack) || landedLater(attack)) {
                return null;
            }
            int hit = attack.tick();
            boolean far = false;
            if (op.kind() == RecordedOp.AttackKind.STAND && performEnd(attack) >= lived - 1) {
                // the move is still under way at the horizon: what it comes to is not known (EP3-09)
                return null;
            }
            if (op.kind() == RecordedOp.AttackKind.PROJECTILE || op.kind() == RecordedOp.AttackKind.AREA) {
                if (stillUnderWay(attack)) {
                    return null;
                }
                Pass pass = closestPass(attack);
                if (pass == null) {
                    return null;
                }
                hit = pass.tick;
                far = pass.distance > DODGE_REACH;
            }
            int end = hit + (op.kind() == RecordedOp.AttackKind.EXPLOSION ? EpitaphClip.DEATH_AFTER_TICKS : EpitaphClip.AFTER_TICKS);
            if (end >= lived) {
                return null;
            }
            boolean unseen = unseen(op.attacker(), attack.tick());
            if (far && !unseen) {
                return null;
            }
            int start;
            boolean action = false;
            if (op.kind() == RecordedOp.AttackKind.PROJECTILE) {
                start = attack.tick() - Math.min(op.draw(), EpitaphClip.WIND_UP_TICKS);
            } else {
                Window window = window(op, attack.tick(), op.attacker(), op.kind() == RecordedOp.AttackKind.STAND ? op.attack() : op.attacker());
                start = window.start;
                action = window.action;
            }
            start = Math.max(0, Math.max(start, end - EpitaphClip.MAX_TICKS + 1));
            // a dodge is worth the hit it would have been (the coordinator, stop 31: neither wins by kind)
            float wouldBe = wouldBe(attack, hit, caster);
            int score = (wouldBe > 0.0F ? hitBase(wouldBe, healthBefore(hit, caster) - wouldBe, caster)
                    : HIT_BASE + (op.kind() == RecordedOp.AttackKind.EXPLOSION || op.kind() == RecordedOp.AttackKind.AREA ? 15 : 0))
                    + bonuses(op.attacker(), unseen, action, op.kind() == RecordedOp.AttackKind.PROJECTILE);
            return new ClipEvent(op, caster.getId(), hit, start, end, score, true, Kind.DODGE, root(op.attacker()), unseen,
                    attack.tick());
        }

        // A Stand's move lands a little after it comes out: a blow on him by that Stand then is its landing.
        private boolean landedLater(Attack attack) {
            if (attack.op().kind() != RecordedOp.AttackKind.STAND) {
                return false;
            }
            for (int tick = attack.tick(); tick <= Math.min(lived - 1, performEnd(attack)); tick++) {
                for (RecordedOp op : record.ops(tick)) {
                    DamageSource source = source(op);
                    if (victim(op).equals(caster) && source != null && attack.op().attack().equals(ActorKey.of(source.getDirectEntity()))) {
                        return true;
                    }
                }
            }
            return false;
        }

        record Pass(int tick, double distance) {}

        // whether this outcome is what that attack came to: a shot or a cast by its own entity, a blast of the attacker's
        // in its tick, a Stand's move within its PERFORM phase. A blow that missed is noted only because it missed.
        private boolean carries(Attack attack, int tick, ActorKey attacker, ActorKey direct, @Nullable DamageSource source) {
            RecordedOp.Attack op = attack.op();
            return switch (op.kind()) {
                case PROJECTILE, AREA -> !direct.isNone() && (attack.parts().contains(direct) || op.attack().equals(direct));
                case EXPLOSION -> op.attacker().equals(attacker) && source != null && source.is(DamageTypeTags.IS_EXPLOSION)
                        && tick - attack.tick() <= 1;
                case STAND -> !direct.isNone() && op.attack().equals(direct) && tick <= performEnd(attack);
                case MELEE -> false;
            };
        }

        // the last tick of a Stand's move's PERFORM phase, as its track has it; lived for one still performing
        private int performEnd(Attack attack) {
            EntityTrack stand = record.track(attack.op().attack());
            int slot = attack.op().slot();
            if (stand == null || slot < 0) {
                return attack.tick() + STAND_MOVE_TICKS;
            }
            int tick = attack.tick();
            while (tick + 1 < lived) {
                var mark = stand.mark(tick + 1, slot);
                if (mark == null || mark.phase() != rotp.core.powersystem.entityaction.ActionPhase.PERFORM) {
                    return tick;
                }
                tick++;
            }
            return lived;
        }

        // what has not come to anything yet at the horizon: a shot still flying at him, a cast still lingering
        private boolean stillUnderWay(Attack attack) {
            EntityTrack mine = record.track(caster);
            List<ActorKey> parts = attack.parts().isEmpty() ? List.of(attack.op().attack()) : attack.parts();
            for (ActorKey part : parts) {
                EntityTrack shot = record.track(part);
                if (shot == null || shot.lastTick() < lived - 1
                        || shot.end() != EntityTrack.End.OPEN && shot.end() != EntityTrack.End.FORESIGHT) {
                    continue;
                }
                if (attack.op().kind() == RecordedOp.AttackKind.AREA) {
                    return true;
                }
                int last = shot.lastTick();
                // an arrow that stuck in the ground or has flown past him is there at the horizon too, and done
                if (attack.op().kind() == RecordedOp.AttackKind.PROJECTILE && flightEnd(shot, shot.firstTick()) < last) {
                    continue;
                }
                if (mine != null && mine.has(last) && mine.has(last - 1) && last > shot.firstTick()
                        && toBody(shot.frame(last).position(), mine.frame(last).position())
                                < toBody(shot.frame(last - 1).position(), mine.frame(last - 1).position()) - 1.0E-3D) {
                    return true;
                }
            }
            return false;
        }

        // Where a shot or a cast passed nearest him: its track against his, tick by tick; a shot's only while it flies.
        @Nullable
        private Pass closestPass(Attack attack) {
            EntityTrack mine = record.track(caster);
            Pass best = null;
            List<ActorKey> parts = attack.parts().isEmpty() ? List.of(attack.op().attack()) : attack.parts();
            for (ActorKey part : parts) {
                EntityTrack shot = record.track(part);
                if (shot == null || mine == null) {
                    continue;
                }
                int from = Math.max(attack.tick(), shot.firstTick());
                int last = Math.min(attack.op().kind() == RecordedOp.AttackKind.PROJECTILE ? flightEnd(shot, from) : shot.lastTick(),
                        lived - 1);
                for (int tick = from; tick <= last; tick++) {
                    if (!mine.has(tick)) {
                        continue;
                    }
                    double distance = toBody(shot.frame(tick).position(), mine.frame(tick).position());
                    if (best == null || distance < best.distance) {
                        best = new Pass(tick, distance);
                    }
                }
            }
            return best;
        }

        // The last tick a shot flew from this one on: the tick before it lay still (stuck in a block, landed), else the end of
        // its track. An arrow lying where it fell that he walks by later is no pass of it (pass 4e: that walk-by was taken for
        // the dodge's moment, 20 to 40 ticks after the arrow had missed him).
        private static int flightEnd(EntityTrack shot, int from) {
            for (int tick = from + 1; tick <= shot.lastTick(); tick++) {
                if (shot.has(tick) && shot.has(tick - 1)
                        && shot.frame(tick).position().distanceToSqr(shot.frame(tick - 1).position()) < AT_REST_SQR) {
                    return tick - 1;
                }
            }
            return shot.lastTick();
        }

        // How far a point is from a player standing at this place: from the line of his body, feet to eyes.
        private static double toBody(Vec3 point, Vec3 feet) {
            double y = Math.max(feet.y, Math.min(feet.y + 1.8D, point.y));
            double dx = point.x - feet.x;
            double dz = point.z - feet.z;
            double flat = Math.max(0.0D, Math.sqrt(dx * dx + dz * dz) - 0.3D);
            return Math.sqrt(flat * flat + (point.y - y) * (point.y - y));
        }

        record Window(int start, int end, boolean action) {}

        // R4: a blow's cause is its own swing: its wind-up, and its attacker's move or cues since that attacker's last
        // blow; a child's own shot reaches back to its release.
        Window window(RecordedOp op, int tick, ActorKey attacker, ActorKey direct) {
            int first = tick - (attacker.isNone() ? 5 : EpitaphClip.WIND_UP_TICKS);
            int lastBlow = -1;
            for (int at : blows.getOrDefault(attacker.id(), List.of())) {
                if (at < tick && at > lastBlow) {
                    lastBlow = at;
                }
            }
            int floor = Math.max(Math.max(0, tick - EpitaphClip.CAUSE_LOOKBACK_TICKS), lastBlow + 1);
            EntityTrack track = record.track(direct);
            if (track != null && track.isChild()) {
                Integer born = spawned.get(direct.id());
                first = Math.min(first, (born != null ? born : track.firstTick()) - EpitaphClip.WIND_UP_TICKS);
            }
            int chain = tick;
            boolean action = false;
            for (int at = tick; at >= floor && !attacker.isNone(); at--) {
                boolean cue = false;
                for (RecordedOp earlier : record.ops(at)) {
                    boolean theirs = earlier.actor().equals(attacker) || earlier.actor().equals(direct);
                    if (theirs && earlier instanceof RecordedOp.Action move && move.state() != null && move.state().hasAction()) {
                        first = Math.min(first, at);
                        action = true;
                    } else if (theirs && (earlier instanceof RecordedOp.Sound || earlier instanceof RecordedOp.Particles)) {
                        cue = true;
                    }
                }
                if (cue && chain - at <= EpitaphClip.CHAIN_GAP_TICKS) {
                    chain = at;
                    first = Math.min(first, chain);
                }
            }
            int end = tick + (op instanceof RecordedOp.Death ? EpitaphClip.DEATH_AFTER_TICKS : EpitaphClip.AFTER_TICKS);
            first = Math.max(0, Math.max(first, end - EpitaphClip.MAX_TICKS + 1));
            return new Window(first, end, action);
        }

        private static int base(RecordedOp op, Kind kind, LivingEntity caster) {
            return switch (kind) {
                case DEATH -> 160;
                case HIT -> {
                    RecordedOp.Damage damage = (RecordedOp.Damage) op;
                    yield hitBase(damage.lost(), damage.healthAfter(), caster);
                }
                case AFFLICTION -> ((RecordedOp.Effect) op).effect().getEffect().equals(KingCrimsonAddon.BLEEDING) ? 24 : 20;
                default -> HIT_BASE;
            };
        }

        // what a blow that takes this much from him (health and absorption) is worth, leaving him this much health
        static int hitBase(float amount, float healthAfter, LivingEntity caster) {
            return HIT_BASE + Math.min(40, (int) (2 * amount)) + (amount >= 8 ? 15 : 0)
                    + (healthAfter <= caster.getMaxHealth() * 0.3F ? 15 : 0);
        }

        // His health just before a tick of the room: after the last blow on him before it, else as he is.
        private float healthBefore(int tick, LivingEntity body) {
            for (int at = Math.min(tick, lived) - 1; at >= 0; at--) {
                List<RecordedOp> ops = record.ops(at);
                for (int i = ops.size() - 1; i >= 0; i--) {
                    if (ops.get(i) instanceof RecordedOp.Damage damage && damage.victim().equals(this.caster)) {
                        return damage.healthAfter();
                    }
                }
            }
            return body.getHealth();
        }

        /**
         * What an attack that missed would have taken from him: the most that attacker took from him in the room by an
         * attack of the same form; else, for an arrow, what it deals at the speed it passed him, and for a blow, the
         * attacker's attack damage, scaled as a creature's blow on a player is, through his armour, Resistance and
         * enchantments; 0 when it cannot be told.
         */
        private float wouldBe(Attack attack, int passTick, LivingEntity him) {
            RecordedOp.Attack op = attack.op();
            ActorKey by = root(op.attacker());
            float most = 0.0F;
            for (int tick = 0; tick < lived; tick++) {
                for (RecordedOp landed : record.ops(tick)) {
                    if (landed instanceof RecordedOp.Damage damage && damage.victim().equals(caster)
                            && root(blowBy(damage)).equals(by) && formOf(damage, op) == op.kind()) {
                        most = Math.max(most, damage.lost());
                    }
                }
            }
            if (most > 0.0F) {
                return most;
            }
            Entity attacker = body(by);
            return switch (op.kind()) {
                case PROJECTILE -> {
                    var phantom = room.info(op.attack());
                    EntityTrack shot = record.track(op.attack());
                    if (phantom == null || !(phantom.entity instanceof net.minecraft.world.entity.projectile.AbstractArrow arrow)
                            || shot == null || !shot.has(passTick)) {
                        yield 0.0F;
                    }
                    // AbstractArrow.onHitEntity
                    float dealt = net.minecraft.util.Mth.ceil(net.minecraft.util.Mth.clamp(
                            shot.frame(passTick).motion().length() * arrow.getBaseDamage(), 0.0D, 2.147483647E9D));
                    yield taken(him, room.level().damageSources().arrow(arrow, attacker), byCreature(attacker, dealt));
                }
                case MELEE -> attacker instanceof LivingEntity living && living.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
                        ? taken(him, living instanceof net.minecraft.world.entity.player.Player player
                                ? room.level().damageSources().playerAttack(player) : room.level().damageSources().mobAttack(living),
                                byCreature(attacker, (float) living.getAttributeValue(Attributes.ATTACK_DAMAGE)))
                        : 0.0F;
                default -> 0.0F;
            };
        }

        private static float taken(LivingEntity him, DamageSource source, float amount) {
            return LateDefences.past(him, source, throughDefences(him, source, amount));
        }

        // What a blow of this amount takes from him through his armour, his Resistance and his enchantments: the reductions
        // of LivingEntity, without the wear of his armour and the statistics they also make.
        static float throughDefences(LivingEntity body, DamageSource source, float amount) {
            if (amount <= 0.0F || body.isInvulnerableTo(source)) {
                return 0.0F;
            }
            if (!source.is(DamageTypeTags.BYPASSES_ARMOR)) {
                amount = CombatRules.getDamageAfterAbsorb(body, amount, source, body.getArmorValue(),
                        (float) body.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
            }
            if (source.is(DamageTypeTags.BYPASSES_EFFECTS)) {
                return amount;
            }
            int resistance = NativeGifts.resistanceLevel(body);
            if (resistance > 0 && !source.is(DamageTypeTags.BYPASSES_RESISTANCE)) {
                amount = Math.max(amount * (25 - resistance * 5) / 25.0F, 0.0F);
            }
            if (amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_ENCHANTMENTS) || !(body.level() instanceof ServerLevel level)) {
                return Math.max(0.0F, amount);
            }
            float protection = EnchantmentHelper.getDamageProtection(level, body, source);
            return protection > 0.0F ? CombatRules.getDamageAfterMagicAbsorb(amount, protection) : amount;
        }

        @Nullable
        private Entity body(ActorKey key) {
            var phantom = room.info(key);
            return phantom != null ? phantom.entity : realBody.apply(key.id());
        }

        // The form of attack a landed blow was: a blast, a shot, a Stand's move, the attacker's own blow, or a cast.
        private RecordedOp.AttackKind formOf(RecordedOp.Damage damage, RecordedOp.Attack like) {
            DamageSource source = damage.source();
            Entity direct = source.getDirectEntity();
            if (source.is(DamageTypeTags.IS_EXPLOSION)) {
                return RecordedOp.AttackKind.EXPLOSION;
            }
            if (source.is(DamageTypeTags.IS_PROJECTILE)) {
                return RecordedOp.AttackKind.PROJECTILE;
            }
            if (direct instanceof rotp.core.powersystem.standpower.entity.StandEntity
                    || like.kind() == RecordedOp.AttackKind.STAND && like.attack().equals(ActorKey.of(direct))) {
                return RecordedOp.AttackKind.STAND;
            }
            return direct == null || direct == source.getEntity() ? RecordedOp.AttackKind.MELEE : RecordedOp.AttackKind.AREA;
        }

        // A creature's blow or shot on a player is scaled by the difficulty (Player.hurt); a player's is not.
        private float byCreature(@Nullable Entity attacker, float amount) {
            if (!(attacker instanceof LivingEntity) || attacker instanceof net.minecraft.world.entity.player.Player) {
                return amount;
            }
            return switch (room.level().getDifficulty()) {
                case PEACEFUL -> 0.0F;
                case EASY -> Math.min(amount / 2.0F + 1.0F, amount);
                case NORMAL -> amount;
                case HARD -> amount * 3.0F / 2.0F;
            };
        }

        private int bonuses(ActorKey attacker, boolean unseen, boolean action, boolean projectile) {
            var phantom = room.info(root(attacker));
            Entity entity = phantom != null ? phantom.entity : realBody.apply(root(attacker).id());
            return (unseen ? UNSEEN_BONUS : 0)
                    + (entity != null && entity.getType().is(Tags.EntityTypes.BOSSES) ? 25 : 0)
                    + (action ? 10 : 0) + (projectile ? 10 : 0);
        }
    }
}
