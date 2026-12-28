package rotp.addons.anubis.memory;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.AnubisVoice;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.AttackMemory;
import rotp.addons.anubis.api.Cue;
import rotp.addons.anubis.api.Reaction;
import rotp.addons.anubis.api.Reaction.Answer;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.host.Hosts;
import rotp.addons.anubis.ledger.Attack;
import rotp.addons.anubis.ledger.Attack.Kind;
import rotp.addons.anubis.ledger.AttackSignature;
import rotp.addons.anubis.ledger.SpiritRecord;
import rotp.addons.anubis.memory.Encounters.Coming;
import rotp.addons.anubis.mob.MobSetup;
import rotp.addons.anubis.strike.Exertion;
import rotp.addons.anubis.strike.Guarding;
import rotp.addons.anubis.strike.SafeGround;
import rotp.core.api.creature.OwnerCombatMemory;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

/**
 * An attack the spirit has seen it never loses to again. The first time it comes in full; from then on the blade takes half of it
 * by itself, and whoever holds it on guard is not touched. A mind of the sword's own meets it without being asked, or is gone from
 * where it strikes.
 */
final class SpiritMemory implements AttackMemory {
    private static final int LESSONS = 1;
    private static final int LESSONS_OF_STRONG_ATTACKS = 2;
    private static final int GROWTH_OF_A_LESSON_POINTS = 1;

    /** What still comes through. */
    private static final float OF_A_KNOWN_ATTACK_SHARE = 0.5F;
    private static final float OF_AN_UNKNOWN_ONE_ON_GUARD_SHARE = 0.4F;
    private static final float STAMINA_FOR_A_HELD_BACK_HEALTH_POINT = 4;
    private static final float STAMINA_FOR_A_PARRIED_HEALTH_POINT = 1;

    /** Where the blade has met a blow it stays for that long, for whatever does not come as fast as a barrage. */
    private static final int A_PARRY_HOLDS_TICKS = 9;
    /** For so long the sword itself goes along with one coming of an attack. */
    private static final int ITS_OWN_PARRY_HOLDS_TICKS = 20;
    private static final int ITS_OWN_MIND_RESTS_TICKS = 15;
    /** With a sword that has no guard of ours, and a holder who does something else with it. */
    private static final int A_FOREIGN_SWORD_RESTS_TICKS = 40;

    private static final int SHOWN_AGAIN_AFTER_TICKS = 4;
    private static final double STEPS_ASIDE_BLOCKS = 1;
    private static final double STEPS_ASIDE_BLOCKS_PER_TICK = 0.5;

    /**
     * One hit, with everything the answer depends on.
     *
     * @param counts false for one right after another: of that the game takes at most what it has more than the other
     */
    private record Blow(Wielder wielder, LivingEntity struck, LivingEntity dealer, Attack attack, DamageSource source, float amount,
            boolean counts, Encounters encounters, Coming coming, int now) {
        boolean strikesTheBlade() {
            return struck == wielder.body();
        }

        /** From before them, and nothing that goes through a shield. */
        boolean canBeMet() {
            return strikesTheBlade() && !source.is(DamageTypeTags.BYPASSES_SHIELD) && DamageUtil.isShieldBlockAngle(struck, source);
        }

        /** The sword has the body, or a creature that is all its own. */
        boolean isItsOwnMind() {
            return strikesTheBlade() && AnubisServices.will().ticksSinceFit(wielder) == 0;
        }

        Reaction none() {
            return Reaction.none(amount);
        }

        Reaction weakened(float share) {
            return new Reaction(Answer.WEAKENED, amount * share);
        }
    }

    private static boolean isAsFastAsABarrage(DamageSource source) {
        return source.is(DamageTypeTags.BYPASSES_COOLDOWN);
    }

    private static boolean counts(LivingEntity struck, DamageSource source) {
        return struck.invulnerableTime <= struck.invulnerableDuration / 2 || isAsFastAsABarrage(source);
    }

    // -- Knowing ------------------------------------------------------------------------------------------------------------

    @Override
    @Nullable
    public AttackSignature sign(DamageSource source) {
        return Signatures.of(source);
    }

    @Override
    public boolean knows(SpiritRecord record, AttackSignature signature) {
        return record.attacks().timesMet(signature) >= lessonsFor(signature.attack());
    }

    private static int lessonsFor(Attack attack) {
        return Signatures.isStrong(attack) ? LESSONS_OF_STRONG_ATTACKS : LESSONS;
    }

    private void learn(Wielder wielder, AttackSignature signature, LivingEntity dealer, boolean wasKnown) {
        SpiritRecord record = wielder.record();
        record.setAttacks(record.attacks().met(signature, dealer.getName()));
        if (!wasKnown && knows(record, signature)) {
            record.setGrowth(record.growth() + GROWTH_OF_A_LESSON_POINTS);
            AnubisServices.strikes().carryOn(wielder, 1);
            AnubisServices.cues().send(wielder.body(), Cue.LEARNT);
        }
    }

    // -- Answering ----------------------------------------------------------------------------------------------------------

    @Override
    public Reaction meet(Wielder wielder, AttackSignature signature, DamageSource source, float amount) {
        return meet(wielder, wielder.body(), signature, source, amount);
    }

    /** @param struck the wielder's body, or their holder while the Stand beside them has the blade */
    Reaction meet(Wielder wielder, LivingEntity struck, AttackSignature signature, DamageSource source, float amount) {
        LivingEntity dealer = Signatures.dealer(source);
        if (amount <= 0 || dealer == null || dealer == wielder.holder() || nothingHelpsAgainst(source, wielder, struck)) {
            return Reaction.none(amount);
        }
        int now = struck.level().getServer().getTickCount();
        boolean counts = counts(struck, source);
        Encounters encounters = Encounters.of(wielder.grip());
        Coming coming = encounters.hit(signature, dealer, now, counts,
                wielder.record().attacks().timesMet(signature), lessonsFor(signature.attack()));
        if (coming.isItsFirstHit()) {
            learn(wielder, signature, dealer, coming.known);
        }
        Blow blow = new Blow(wielder, struck, dealer, signature.attack(), source, amount, counts, encounters, coming, now);
        // A body that cannot move sees it all the same.
        Reaction reaction = ModStatusEffects.isStunned(wielder.body()) ? blow.none() : answer(blow);
        // What does nothing to them anyway has not been weakened by the blade.
        if (reaction.answer() != Answer.NONE && (counts || reaction.answer() != Answer.WEAKENED)) {
            show(blow, reaction.answer());
        }
        return reaction;
    }

    private static boolean nothingHelpsAgainst(DamageSource source, Wielder wielder, LivingEntity struck) {
        return DefencePiercing.piercesGuard(source) || DefencePiercing.piercesMitigation(source)
                || HitAnswerExemptions.isExempt(struck, source)
                || Grips.timeStandsStillFor(struck) || Grips.timeStandsStillFor(wielder.holder());
    }

    private static Reaction answer(Blow blow) {
        Answer still = blow.coming().stillTurnedAside(blow.now());
        if (still != null) {
            return new Reaction(still, 0);
        }
        return blow.isItsOwnMind() ? asTheSwordWants(blow) : asTheyHoldIt(blow);
    }

    private static Reaction asTheSwordWants(Blow blow) {
        if (!blow.coming().known) {
            return blow.none();
        }
        // A creature that stands open after its strokes shows it, and whoever strikes then has earned it.
        if (!blow.encounters().isReady(blow.now()) || MobSetup.standsOpen(blow.wielder().body())) {
            return blow.weakened(OF_A_KNOWN_ATTACK_SHARE);
        }
        blow.encounters().restUntil(blow.now() + ITS_OWN_MIND_RESTS_TICKS);
        // No blade holds back a blast; whoever has seen one coming is not there any more.
        boolean meetsIt = blow.canBeMet() && blow.attack().kind() != Kind.BLAST;
        return turnAside(blow, meetsIt ? Answer.PARRIED : Answer.DODGED, ITS_OWN_PARRY_HOLDS_TICKS);
    }

    private static Reaction asTheyHoldIt(Blow blow) {
        boolean known = blow.coming().known;
        Reaction asItLies = known ? blow.weakened(OF_A_KNOWN_ATTACK_SHARE) : blow.none();
        if (!blow.canBeMet()) {
            return asItLies;
        }
        Stance stance = Stance.of(blow.wielder());
        boolean met = stance == Stance.STRIKES_OUT || known && switch (stance) {
            case ON_GUARD, ON_A_GUARD_OF_THEIR_OWN, STRIKES_OUT -> true;
            case BARRAGES -> Signatures.isBarrage(blow.attack());
            case HELD -> false;
        };
        if (met) {
            return canGive(blow, blow.amount() * STAMINA_FOR_A_PARRIED_HEALTH_POINT)
                    ? turnAside(blow, Answer.PARRIED, isAsFastAsABarrage(blow.source()) ? 0 : A_PARRY_HOLDS_TICKS) : asItLies;
        }
        if (stance == Stance.ON_GUARD) {
            float heldBack = blow.amount() * (1 - OF_AN_UNKNOWN_ONE_ON_GUARD_SHARE);
            if (!canGive(blow, heldBack * STAMINA_FOR_A_HELD_BACK_HEALTH_POINT)) {
                return asItLies;
            }
            carryOn(blow);
            return blow.weakened(OF_AN_UNKNOWN_ONE_ON_GUARD_SHARE);
        }
        return known && goesToMeetItByItself(blow) ? turnAside(blow, Answer.PARRIED, ITS_OWN_PARRY_HOLDS_TICKS) : asItLies;
    }

    /** A sword without a guard of ours: whatever it is doing, the spirit takes it there now and then. */
    private static boolean goesToMeetItByItself(Blow blow) {
        Wielder wielder = blow.wielder();
        if (wielder.lent() || Hosts.kindOf(wielder.sword()).hasScabbard() || !blow.encounters().isReady(blow.now())
                || !canGive(blow, blow.amount() * STAMINA_FOR_A_PARRIED_HEALTH_POINT)) {
            return false;
        }
        blow.encounters().restUntil(blow.now() + A_FOREIGN_SWORD_RESTS_TICKS);
        return true;
    }

    /** Takes from the holder what it costs them. When they have not got it, their guard goes down instead. */
    private static boolean canGive(Blow blow, float staminaPoints) {
        if (!blow.counts()) {
            return true;
        }
        LivingEntity holder = blow.wielder().holder();
        if (!Exertion.canPay(holder, staminaPoints)) {
            Guarding.breakDown(blow.wielder());
            return false;
        }
        Exertion.pay(holder, staminaPoints);
        return true;
    }

    // -- What follows from it ----------------------------------------------------------------------------------------------

    /** What else comes with a blow turned aside comes once for each coming of the attack, however many hits that has. */
    private static Reaction turnAside(Blow blow, Answer how, int holdsTicks) {
        blow.coming().turnAside(how, blow.now() + holdsTicks);
        if (carryOn(blow)) {
            if (how == Answer.DODGED) {
                stepAside(blow);
            } else if (blow.attack().kind() != Kind.BLAST) {
                Openings.make(blow.wielder(), blow.dealer(), blow.source());
            }
        }
        return new Reaction(how, 0);
    }

    /** @return whether this was the first time in this coming of the attack */
    private static boolean carryOn(Blow blow) {
        boolean first = blow.coming().carriesOnNow();
        if (first) {
            AnubisServices.strikes().carryOn(blow.wielder(), 1);
        }
        return first;
    }

    private static void show(Blow blow, Answer answer) {
        Wielder wielder = blow.wielder();
        if (answer == Answer.WEAKENED) {
            blow.encounters().weakened(blow.struck(), blow.now());
        } else {
            rememberWhoItWas(blow);
        }
        if (blow.coming().isShownAgain(answer, blow.now(), SHOWN_AGAIN_AFTER_TICKS)) {
            AnubisServices.cues().send(wielder.body(), cueOf(answer), whereItIsMet(blow));
        }
        if (blow.coming().isItsFirstReturn && blow.encounters().speaksNow()) {
            AnubisServices.cues().speak(wielder.holder(), AnubisVoice.SEEN_BEFORE.text());
        }
    }

    /** As with a blow that a shield stops. Of one turned aside the game and the core hear nothing by themselves. */
    private static void rememberWhoItWas(Blow blow) {
        LivingEntity struck = blow.struck();
        if (blow.source().getEntity() instanceof LivingEntity striker && !blow.source().is(DamageTypeTags.NO_ANGER)) {
            struck.setLastHurtByMob(striker);
        }
        long gameTime = struck.level().getGameTime();
        OwnerCombatMemory.recordAttack(blow.wielder().holder().getUUID(), blow.dealer().getUUID(), struck.getUUID(), gameTime);
        OwnerCombatMemory.markFight(blow.dealer().getUUID(), struck.getUUID(), gameTime);
    }

    private static Cue cueOf(Answer answer) {
        return switch (answer) {
            case WEAKENED -> Cue.WEAKENED;
            case PARRIED -> Cue.PARRIED;
            case DODGED -> Cue.DODGED;
            case NONE -> throw new IllegalArgumentException("There is nothing to show");
        };
    }

    /** An arm's length before their chest, on the side it comes from. */
    private static Vec3 whereItIsMet(Blow blow) {
        LivingEntity struck = blow.struck();
        Vec3 chest = struck.position().add(0, struck.getBbHeight() * 0.65, 0);
        Vec3 from = blow.source().getSourcePosition();
        return from == null ? chest : chest.add(from.subtract(chest).multiply(1, 0, 1).normalize().scale(struck.getBbWidth() / 2 + 0.4));
    }

    private static void stepAside(Blow blow) {
        LivingEntity body = blow.struck();
        Vec3 from = blow.source().getSourcePosition();
        if (body instanceof StandEntity || body.isPassenger() || from == null) {
            return;
        }
        Vec3 way = from.subtract(body.position());
        Vec3 left = new Vec3(way.z, 0, -way.x).normalize();
        Vec3 first = body.getRandom().nextBoolean() ? left : left.reverse();
        for (Vec3 side : List.of(first, first.reverse())) {
            if (SafeGround.carries(body, side.scale(STEPS_ASIDE_BLOCKS))) {
                body.setDeltaMovement(body.getDeltaMovement().multiply(0, 1, 0).add(side.scale(STEPS_ASIDE_BLOCKS_PER_TICK)));
                body.hurtMarked = true;
                return;
            }
        }
    }
}
