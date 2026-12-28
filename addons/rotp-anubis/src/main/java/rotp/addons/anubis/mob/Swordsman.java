package rotp.addons.anubis.mob;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.Cue;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.flight.FlyingBlade;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.HeldFast;
import rotp.addons.anubis.grip.Wielders;
import rotp.addons.anubis.strike.Stroke;
import rotp.core.api.control.ControlledMobBehaviorLeases;
import rotp.core.api.creature.ControlBand;
import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.Directive;
import rotp.core.api.creature.LookDirective;
import rotp.core.api.creature.MobControl;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.TargetDirective;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.standpower.StandUtil;

/**
 * How a creature fights whose arm the sword has: it comes fast, lifts the blade so that everybody can see the stroke coming, strikes,
 * and then stands open for a moment. The longer the fight carries it, the more strokes follow one another and the shorter it stands
 * open. Alone it cuts the air. One for each hold the sword has on a creature, in the creature's own ticks: whatever slows or stops
 * those slows or stops it. Server thread only.
 */
final class Swordsman {
    private static final double SEES_BLOCKS = 16;
    /** Whoever has struck it, and whom it is after already, it does not lose so soon. */
    private static final double FOLLOWS_BLOCKS = 32;
    private static final int FOLLOWS_UNSEEN_TICKS = 100;
    private static final int LOOKS_EVERY_TICKS = 10;
    /** Somebody else has to be nearer than this share of the way to the one it is after before it turns to them. */
    private static final double TURNS_AWAY_SHARE = 0.7;
    /** Something else decides whom this creature is after: so long it tries, and then rests. */
    private static final int HELD_BACK_TICKS = 20;
    private static final int RESTS_WHEN_HELD_BACK_TICKS = 100;
    private static final int SHOWS_JACKAL_EVERY_TICKS = 400;
    private static final TargetingConditions SEES = TargetingConditions.forCombat().range(SEES_BLOCKS);

    /** As the game measures a creature's speed: a little faster than a player walks, and slower than one who runs. */
    private static final double PACE = 0.33;
    private static final double LEAST_OWN_SPEED = 0.05;

    /** So near, as a share of what the blade reaches, it lifts its arm. */
    private static final double LIFTS_AT_REACH_SHARE = 0.75;
    static final int LIFTED_TICKS = 10;
    /** It strikes when the blade will reach them with the next step. */
    private static final double STEPS_INTO_IT_BLOCKS = 0.5;
    private static final int MOST_SLASHES = 3;
    private static final int MOMENTUM_FOR_ONE_MORE = 4;

    private static final int OPEN_TICKS = 30;
    private static final int OPEN_AT_FULL_MOMENTUM_TICKS = 14;
    private static final double GIVES_WAY_WITHIN_BLOCKS = 5;
    private static final float BACKWARDS = -0.5F;
    private static final float SIDEWAYS = 0.4F;
    private static final float TURNS_DEGREES_PER_TICK = 30;

    private static final double DASHES_FROM_BLOCKS = 4.5;
    private static final double DASHES_WITHIN_BLOCKS = 8.5;
    private static final double DASHES_UP_OR_DOWN_BLOCKS = 1.5;
    private static final double FACES_COSINE = 0.95;
    private static final double THROWS_FROM_BLOCKS = 5;
    private static final double THROWS_WITHIN_BLOCKS = 12;

    /** Up to somebody whom no way leads to. */
    private static final double LEAPS_HIGHER_THAN_BLOCKS = 1.5;
    private static final double LEAPS_AT_MOST_BLOCKS = 4.5;
    private static final double LEAPS_WITHIN_BLOCKS = 6;
    private static final int LEAPS_AFTER_PATHS = 3;
    private static final int LEAP_REST_TICKS = 60;
    private static final double LEAPS_ABOVE_THE_EDGE_BLOCKS = 0.7;
    private static final double GLIDES_BLOCKS_PER_TICK = 0.35;
    private static final double LEAST_LEAP_BLOCKS_PER_TICK = 0.42;
    private static final double LEAST_GRAVITY_BLOCKS_PER_TICK = 0.01;
    private static final double AIR_KEEPS_SHARE = 0.98;

    private static final int CUTS_THE_AIR_AFTER_TICKS = 40;
    private static final int CUTS_THE_AIR_SPREAD_TICKS = 41;

    private static final ResourceLocation KEY = AnubisAddon.id("swordsman");

    private enum Plan {
        COME(null),
        LIFT(Stance.LIFTED),
        STRIKE(null),
        STAND_OPEN(Stance.OPEN);

        @Nullable
        private final Stance stance;

        Plan(@Nullable Stance stance) {
            this.stance = stance;
        }
    }

    /** @param stopsBlocks between the middles of both; it starts anew from {@code startsBlocks} */
    private enum Gait {
        FAST(1, 1.8, 2.4),
        /** With the arm up. */
        STALKING(0.6, 1.8, 2.4),
        /** The legs are free for a step back. */
        STANDING(1, 8, 12);

        private final double share;
        private final double stopsBlocks;
        private final double startsBlocks;

        Gait(double share, double stopsBlocks, double startsBlocks) {
            this.share = share;
            this.stopsBlocks = stopsBlocks;
            this.startsBlocks = startsBlocks;
        }
    }

    private static final Map<Mob, Swordsman> FIGHTING = new IdentityHashMap<>();

    private final Mob mob;
    private final Grip grip;
    @Nullable
    private final TakenVillager villager;
    /** What was in its hand at the last look. */
    private ItemStack sword = ItemStack.EMPTY;

    @Nullable
    private LivingEntity target;
    private int unseenTicks;
    private int heldBackTicks;
    private int looksInTicks;
    private long jackalSeenAtGameTime = -SHOWS_JACKAL_EVERY_TICKS;

    private Plan plan = Plan.COME;
    private int planTicks;
    private int slashesLeft;
    private boolean hasStruck;
    private int pauseTicks;
    private float sideways;
    private boolean leaping;
    private int leapRestTicks;
    private int cutsTheAirInTicks = CUTS_THE_AIR_AFTER_TICKS;

    @Nullable
    private ControlHandle aim;
    @Nullable
    private ControlHandle way;
    @Nullable
    private ControlHandle look;
    /** What {@link #way} and {@link #look} say now: to say the same again would make it look for its way anew. */
    @Nullable
    private Entity goesFor;
    @Nullable
    private Gait gait;

    private Swordsman(Mob mob, Grip grip) {
        this.mob = mob;
        this.grip = grip;
        villager = mob instanceof Villager taken ? new TakenVillager((ServerLevel) mob.level(), taken) : null;
    }

    // -- For as long as the sword has it ----------------------------------------------------------------------------------

    /** The sword has taken it; nothing for one that fights already. */
    static void begin(Mob mob) {
        Grip grip = Grips.of(mob);
        Swordsman fighting = FIGHTING.get(mob);
        if (grip == null || fighting != null && fighting.grip == grip) {
            return;
        }
        if (fighting != null) {
            fighting.end();
        }
        FIGHTING.put(mob, new Swordsman(mob, grip));
    }

    static void tick(Mob mob) {
        Swordsman fighting = FIGHTING.get(mob);
        if (fighting != null) {
            fighting.tick();
        }
    }

    /** Between two ticks: whatever has ended the hold on a creature, it is its own again. */
    static void endWhereItIsGone() {
        for (Iterator<Swordsman> all = FIGHTING.values().iterator(); all.hasNext();) {
            Swordsman fighting = all.next();
            if (fighting.mob.isRemoved() || Grips.of(fighting.mob) != fighting.grip) {
                all.remove();
                fighting.end();
            }
        }
    }

    static void forgetAll() {
        FIGHTING.clear();
    }

    private void end() {
        lose();
        if (villager != null) {
            villager.end();
        }
        if (!mob.isRemoved()) {
            mob.setAggressive(false);
            mob.setData(MobSetup.LET_GO, mob.level().getGameTime());
            if (!DesertCarrier.isUnmet(mob)) {
                Carriers.letSteelFall(mob, sword);
            }
        }
    }

    private void tick() {
        Wielder wielder = Wielders.of(mob);
        if (wielder != null) {
            sword = wielder.sword();
        }
        // A stun switches the creature's own mind off, too.
        boolean stunned = ModStatusEffects.isStunned(mob);
        if (wielder == null || wielder.grip() != grip || mob.isNoAi() && !stunned || Grips.timeStandsStillFor(mob) || HeldFast.is(mob)) {
            return;
        }
        if (villager != null) {
            villager.tick();
        }
        // In a peaceful world the sword has no hold on creatures; one nobody has met goes with it, and takes it along.
        if (stunned && villager != null || mob.level().getDifficulty() == Difficulty.PEACEFUL && !DesertCarrier.isUnmet(mob)) {
            Carriers.letFall(mob);
            return;
        }
        if (stunned) {
            turnTo(Plan.COME);
            return;
        }
        if (!mob.isAggressive()) {
            mob.setAggressive(true);
        }
        pauseTicks = Math.max(pauseTicks - 1, 0);
        leapRestTicks = Math.max(leapRestTicks - 1, 0);
        watch();
        if (target == null) {
            cutTheAir(wielder);
        } else {
            quietItsOwnBlows();
            fight(wielder, bodyToGoFor());
        }
    }

    // -- Whom it is after -------------------------------------------------------------------------------------------------

    private void watch() {
        if (target != null && !keeps(target)) {
            lose();
        }
        if (--looksInTicks <= 0) {
            looksInTicks = LOOKS_EVERY_TICKS;
            LivingEntity other = lookAround();
            if (other != null && other != target
                    && (target == null || mob.distanceTo(other) < mob.distanceTo(target) * TURNS_AWAY_SHARE)) {
                goAfter(other);
            }
        }
        heldBackTicks = target == null || mob.getTarget() == target ? 0 : heldBackTicks + 1;
        if (heldBackTicks > HELD_BACK_TICKS) {
            lose();
            looksInTicks = RESTS_WHEN_HELD_BACK_TICKS;
        }
    }

    /** Whoever has struck it, else the nearest player, else whom it would be after by itself; a villager never is. */
    @Nullable
    private LivingEntity lookAround() {
        if (ControlledMobBehaviorLeases.isPeaceful(mob)) {
            return null;
        }
        LivingEntity foe = whoIsBehind(mob.getLastHurtByMob());
        if (foe != null) {
            return foe;
        }
        Player near = mob.level().getNearestPlayer(SEES, mob);
        return near != null || villager != null ? near : whoIsBehind(mob.getTarget());
    }

    /** The one whose Stand it is, or the being itself; null when it cannot be after them. */
    @Nullable
    private LivingEntity whoIsBehind(@Nullable LivingEntity being) {
        LivingEntity who = being == null ? null : StandUtil.getStandUser(being);
        return who != null && who != mob && isWithinItsReach(who) && (sees(who) || sees(being)) ? who : null;
    }

    private boolean isWithinItsReach(LivingEntity who) {
        return who.isAlive() && who.level() == mob.level() && mob.canAttack(who) && mob.closerThan(who, FOLLOWS_BLOCKS);
    }

    private boolean keeps(LivingEntity who) {
        unseenTicks = sees(who) || standOf(who) != null ? 0 : unseenTicks + 1;
        return isWithinItsReach(who) && unseenTicks <= FOLLOWS_UNSEEN_TICKS && !ControlledMobBehaviorLeases.isPeaceful(mob);
    }

    private boolean sees(LivingEntity being) {
        return mob.getSensing().hasLineOfSight(being);
    }

    /** Their Stand, when it can be seen. */
    @Nullable
    private LivingEntity standOf(LivingEntity who) {
        LivingEntity stand = StandUtil.getSummonedStand(who);
        return stand != null && stand.isAlive() && stand.level() == mob.level() && sees(stand) ? stand : null;
    }

    /** Themself, or their Stand as long as only that is to be seen. */
    private LivingEntity bodyToGoFor() {
        LivingEntity stand = sees(target) ? null : standOf(target);
        return stand == null ? target : stand;
    }

    private void goAfter(LivingEntity who) {
        target = who;
        unseenTicks = 0;
        turnTo(Plan.COME);
        aim = ask(aim, TargetDirective.of(who));
        long now = mob.level().getGameTime();
        if (who instanceof Player && now - jackalSeenAtGameTime >= SHOWS_JACKAL_EVERY_TICKS) {
            jackalSeenAtGameTime = now;
            AnubisServices.cues().send(mob, Cue.SPIRIT);
        }
    }

    /** It is after nobody; nothing when it is not. */
    private void lose() {
        target = null;
        for (ControlHandle handle : new ControlHandle[] {aim, way, look}) {
            if (handle != null) {
                handle.release();
            }
        }
        aim = null;
        way = null;
        look = null;
        turnTo(Plan.COME);
    }

    private ControlHandle ask(@Nullable ControlHandle handle, Directive directive) {
        if (handle == null || !handle.isLive()) {
            return MobControl.request(mob, directive.slot(), ControlBand.LEASE, directive, KEY);
        }
        handle.update(directive);
        return handle;
    }

    /**
     * A piglin's brain strikes by itself besides, and gives up whoever wears gold. Their own memories keep both down for the next few
     * ticks, and there is nothing to undo afterwards.
     */
    private void quietItsOwnBlows() {
        Brain<?> brain = mob.getBrain();
        if (brain.checkMemory(MemoryModuleType.ATTACK_COOLING_DOWN, MemoryStatus.REGISTERED)) {
            brain.setMemoryWithExpiry(MemoryModuleType.ATTACK_COOLING_DOWN, true, LOOKS_EVERY_TICKS);
        }
        if (brain.checkMemory(MemoryModuleType.ANGRY_AT, MemoryStatus.REGISTERED)) {
            brain.setMemoryWithExpiry(MemoryModuleType.ANGRY_AT, target.getUUID(), LOOKS_EVERY_TICKS);
        }
    }

    // -- The fight --------------------------------------------------------------------------------------------------------

    private void turnTo(Plan next) {
        plan = next;
        planTicks = 0;
        show(next.stance);
    }

    private void show(@Nullable Stance stance) {
        if (stance == MobSetup.stanceOf(mob)) {
            return;
        }
        if (stance == null) {
            mob.removeData(MobSetup.STANCE);
        } else {
            mob.setData(MobSetup.STANCE, stance);
        }
    }

    private void fight(Wielder wielder, LivingEntity body) {
        planTicks++;
        if (leaping) {
            glideTo(body);
        }
        switch (plan) {
            case COME -> come(wielder, body);
            case LIFT -> {
                go(body, Gait.STALKING);
                if (planTicks >= LIFTED_TICKS && !throwsItselfAt(wielder, body)) {
                    slashesLeft = Math.min(1 + grip.momentum() / MOMENTUM_FOR_ONE_MORE, MOST_SLASHES);
                    hasStruck = false;
                    turnTo(Plan.STRIKE);
                    strikeOn(wielder, body);
                }
            }
            case STRIKE -> strikeOn(wielder, body);
            case STAND_OPEN -> standOpen(body);
        }
    }

    private void come(Wielder wielder, LivingEntity body) {
        go(body, Gait.FAST);
        if (MobStrokes.isRunning(wielder)) {
            return;
        }
        double gap = MobStrokes.gapBlocks(mob, body);
        double reach = MobStrokes.reachBlocks(wielder);
        boolean seen = unseenTicks == 0;
        if ((!seen || body.isBlocking()) && gap <= reach + Stroke.PHASING.shape().extraReachBlocks()
                && strike(wielder, HolderAct.PHASING)) {
            slashesLeft = 0;
            turnTo(Plan.STRIKE);
        } else if (seen && gap <= reach * LIFTS_AT_REACH_SHARE || couldThrowAt(body)) {
            turnTo(Plan.LIFT);
        } else if (seen && canDashAt(wielder, body) && strike(wielder, HolderAct.DRAW_SLASH)) {
            slashesLeft = 0;
            turnTo(Plan.STRIKE);
        } else if (mustLeapAt(body)) {
            leapAt(body);
        }
    }

    /** With only the broken-off point in its hand it does not run up to them, unless a shield would stop what it throws. */
    private boolean couldThrowAt(LivingEntity body) {
        return grip.part() == SwordPart.POINT && sees(body) && !body.isBlocking() && !mob.closerThan(body, THROWS_FROM_BLOCKS)
                && mob.closerThan(body, THROWS_WITHIN_BLOCKS);
    }

    /** @return whether the blade has gone out of its hand, and with that the hold on it is over */
    private boolean throwsItselfAt(Wielder wielder, LivingEntity body) {
        if (!couldThrowAt(body) || !Grips.throwPoint(mob, wielder.hand(), FlyingBlade.wayTo(mob, body), target)) {
            return false;
        }
        mob.swing(wielder.hand(), true);
        return true;
    }

    /** The strokes that are left, one after the other, as long as the blade reaches them. Then it stands open, if it has struck. */
    private void strikeOn(Wielder wielder, LivingEntity body) {
        go(body, Gait.FAST);
        if (MobStrokes.isRunning(wielder) || pauseTicks > 0) {
            return;
        }
        if (slashesLeft > 0 && MobStrokes.gapBlocks(mob, body) <= MobStrokes.reachBlocks(wielder) + STEPS_INTO_IT_BLOCKS
                && strike(wielder, HolderAct.SLASH)) {
            slashesLeft--;
            pauseTicks = MobStrokes.pauseAfterBlowTicks(wielder);
            return;
        }
        if (hasStruck) {
            sideways = mob.getRandom().nextBoolean() ? SIDEWAYS : -SIDEWAYS;
        }
        turnTo(hasStruck ? Plan.STAND_OPEN : Plan.COME);
    }

    private boolean strike(Wielder wielder, HolderAct act) {
        if (!MobStrokes.start(wielder, act, Swordsman::wants).done()) {
            return false;
        }
        hasStruck = true;
        if (target instanceof Player) {
            // Whatever comes of the stroke, they have met.
            DesertCarrier.met(mob);
        }
        return true;
    }

    private static boolean wants(Wielder wielder, Entity being) {
        return being instanceof LivingEntity living && !AnubisServices.will().spares(wielder, living);
    }

    /** It does not strike now, and gives way a little. */
    private void standOpen(LivingEntity body) {
        go(body, Gait.STANDING);
        mob.lookAt(body, TURNS_DEGREES_PER_TICK, TURNS_DEGREES_PER_TICK);
        if (mob.closerThan(body, GIVES_WAY_WITHIN_BLOCKS)) {
            mob.getMoveControl().strafe(BACKWARDS, sideways);
        }
        if (planTicks >= Mth.lerpInt((float) grip.momentum() / Grip.MAX_MOMENTUM, OPEN_TICKS, OPEN_AT_FULL_MOMENTUM_TICKS)) {
            turnTo(Plan.COME);
        }
    }

    private void cutTheAir(Wielder wielder) {
        if (MobStrokes.isRunning(wielder) || --cutsTheAirInTicks > 0) {
            return;
        }
        if (MobSetup.stanceOf(mob) == Stance.LIFTED) {
            show(null);
            MobStrokes.cutTheAir(wielder);
            cutsTheAirInTicks = CUTS_THE_AIR_AFTER_TICKS + mob.getRandom().nextInt(CUTS_THE_AIR_SPREAD_TICKS);
        } else {
            show(Stance.LIFTED);
            cutsTheAirInTicks = LIFTED_TICKS;
        }
    }

    // -- Its legs ---------------------------------------------------------------------------------------------------------

    /** What the game multiplies this creature's own speed with, so that all of them come equally fast. */
    static double speedFor(Mob mob, double pace) {
        return pace / Math.max(mob.getAttributeBaseValue(Attributes.MOVEMENT_SPEED), LEAST_OWN_SPEED);
    }

    private void go(LivingEntity body, Gait how) {
        if (goesFor == body && gait == how && way != null && way.isLive() && look != null && look.isLive()) {
            return;
        }
        way = ask(way, MoveDirective.follow(body, speedFor(mob, PACE * how.share), how.stopsBlocks, how.startsBlocks));
        look = ask(look, LookDirective.at(body));
        goesFor = body;
        gait = how;
    }

    private static Vec3 levelWay(Entity from, Entity to) {
        return to.position().subtract(from.position()).multiply(1, 0, 1);
    }

    private boolean canDashAt(Wielder wielder, LivingEntity body) {
        Vec3 way = levelWay(mob, body);
        double blocks = way.length();
        return MobStrokes.hasMoves(wielder) && blocks >= DASHES_FROM_BLOCKS && blocks <= DASHES_WITHIN_BLOCKS
                && Math.abs(body.getY() - mob.getY()) <= DASHES_UP_OR_DOWN_BLOCKS && mob.onGround()
                && Vec3.directionFromRotation(0, mob.getYHeadRot()).dot(way.normalize()) >= FACES_COSINE;
    }

    private boolean mustLeapAt(LivingEntity body) {
        double higher = body.getY() - mob.getY();
        return higher >= LEAPS_HIGHER_THAN_BLOCKS && higher <= LEAPS_AT_MOST_BLOCKS && leapRestTicks == 0 && mob.onGround()
                && way != null && way.failedPaths() >= LEAPS_AFTER_PATHS && levelWay(mob, body).length() <= LEAPS_WITHIN_BLOCKS;
    }

    /** Straight up first: whoever stands on a column is out of reach from beside it. */
    private void leapAt(LivingEntity body) {
        mob.setDeltaMovement(0, leapBlocksPerTick(body.getY() - mob.getY() + LEAPS_ABOVE_THE_EDGE_BLOCKS), 0);
        mob.hasImpulse = true;
        leaping = true;
        leapRestTicks = LEAP_REST_TICKS;
    }

    private void glideTo(LivingEntity body) {
        if (mob.onGround() && leapRestTicks < LEAP_REST_TICKS - 1) {
            leaping = false;
        } else if (mob.getY() >= body.getY()) {
            Vec3 way = levelWay(mob, body);
            Vec3 step = way.length() > GLIDES_BLOCKS_PER_TICK ? way.normalize().scale(GLIDES_BLOCKS_PER_TICK) : way;
            mob.setDeltaMovement(step.x, mob.getDeltaMovement().y, step.z);
            mob.hasImpulse = true;
        }
    }

    /** The speed with which it has to leave the ground to get that high before it is pulled down again. */
    private double leapBlocksPerTick(double blocks) {
        double fast = LEAST_LEAP_BLOCKS_PER_TICK;
        while (risesBlocks(fast) < blocks) {
            fast += 0.02;
        }
        return fast;
    }

    private double risesBlocks(double blocksPerTick) {
        double risen = 0;
        double gravity = Math.max(mob.getGravity(), LEAST_GRAVITY_BLOCKS_PER_TICK);
        for (double speed = blocksPerTick; speed > 0; speed = (speed - gravity) * AIR_KEEPS_SHARE) {
            risen += speed;
        }
        return risen;
    }
}
