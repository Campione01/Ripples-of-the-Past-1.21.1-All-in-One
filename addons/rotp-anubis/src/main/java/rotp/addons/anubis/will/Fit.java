package rotp.addons.anubis.will;

import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.AnubisConfig;
import rotp.addons.anubis.AnubisConfig.WillOverPlayers;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.EndReason;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.Moves;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.api.WantedRule;
import rotp.addons.anubis.api.Weight;
import rotp.addons.anubis.api.WieldProfile;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.flight.FlyingBlade;
import rotp.addons.anubis.grip.Grips;
import rotp.core.api.control.PlayerSteering;
import rotp.core.api.control.PlayerSteering.Aim;
import rotp.core.api.control.PlayerSteering.Claim;
import rotp.core.api.control.PlayerSteering.Lease;
import rotp.core.api.control.PlayerSteering.Wish;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The few seconds in which the sword has its holder's body. The core's steering walks and turns it through the holder's own
 * client and counts how they fight against it; the strokes and the moves of their Stand are made here, on the server.
 */
final class Fit {
    private static final int LONGEST_TICKS = 120;
    /** Walking against it for so long frees them. */
    private static final int STRUGGLE_TICKS = 60;
    private static final int STRUGGLE_TICKS_OF_THE_STRONG = 40;
    private static final int LINGERS_ALONE_TICKS = 40;

    private static final double BEGINS_WITHIN_BLOCKS = 12;
    private static final double BEGINS_WITHIN_BLOCKS_OF_HEIGHT = 3;
    /** It lets go of a body that is about to fall. */
    private static final float LEAST_HEALTH_POINTS = 4;
    private static final float LEAST_HEALTH_SHARE = 0.2F;

    private static final float TURNS_DEGREES_PER_TICK = 12;
    private static final float STOPS_AT_BLOCKS = 1.5F;
    /** A little behind the Stand that has the blade. */
    private static final float STOPS_AT_BLOCKS_WHILE_LENT = 3;
    private static final double RUNS_FROM_BLOCKS = 4;
    private static final double LOOKS_AHEAD_BLOCKS = 0.6;
    private static final double JUMPS_BLOCKS = 1.1;

    private static final double STRIKES_WITHIN_COSINE = Math.cos(Math.toRadians(45));
    /** With only the broken-off point in hand it does not run up to them: from here on it has itself thrown. */
    private static final double THROWS_FROM_BLOCKS = 5;
    private static final float SLOWEST_STROKES_PER_SECOND = 0.5F;
    private static final int STRIKES_ALONG_WITHIN_TICKS = 5;
    private static final float SCALE_OF_A_STROKE_TOGETHER = 1.5F;
    /** It cuts whom it wants and passes everybody else. */
    private static final WantedRule WANTED = (wielder, being) -> being instanceof LivingEntity living && Prey.wants(wielder, living);

    private static final List<String> STAND_MOVES =
            List.of(StandDriver.PUNCH, StandDriver.PUNCH, StandDriver.HEAVY_PUNCH, StandDriver.BARRAGE,
                    StandDriver.LIGHT_ATTACK, StandDriver.LIGHT_ATTACK, StandDriver.SWEEPING_ATTACK, StandDriver.MELEE_BARRAGE);
    private static final int STAND_RESTS_TICKS = 10;
    private static final double STAND_FIGHTS_WITHIN_BLOCKS = 4.5;
    /** The rest of its stamina is left to the holder for the time after. */
    private static final float STAND_FIGHTS_WITH_STAMINA_SHARE = 0.3F;

    private final Lease lease;
    private final StandDriver driver;
    private int aloneTicks;
    private int strokeWaitsTicks;
    private int standWaitsTicks;
    private int nextStandMove;

    private Fit(Lease lease, StandDriver driver) {
        this.lease = lease;
        this.driver = driver;
    }

    private static Claim claim(Wielder wielder, ServerPlayer body) {
        boolean strong = AnubisServices.attunement().weigh(body).atLeast(Weight.SLOWS);
        int ticks = strong ? STRUGGLE_TICKS_OF_THE_STRONG : STRUGGLE_TICKS;
        int struggle = (int) Math.ceil(ticks * BladeBonds.willShare(body, wielder.sword()));
        return Claim.full(AnubisAddon.id("fit"), null, LONGEST_TICKS, struggle, true, true);
    }

    /** Whether it could take them now to strike at this being. Changes nothing. */
    static boolean couldBegin(Wielder wielder, ServerPlayer body, LivingEntity prey) {
        return hindrance(body) == null && body.containerMenu == body.inventoryMenu
                && body.position().subtract(prey.position()).horizontalDistance() <= BEGINS_WITHIN_BLOCKS
                && Math.abs(body.getY() - prey.getY()) <= BEGINS_WITHIN_BLOCKS_OF_HEIGHT
                && PlayerSteering.ask(body, claim(wielder, body)) == null;
    }

    /** Takes their body, and with it everything they are doing; null when it cannot be had after all, then nothing has changed. */
    @Nullable
    static Fit begin(Wielder wielder, ServerPlayer body, StandDriver driver) {
        Lease lease = PlayerSteering.take(body, claim(wielder, body)).lease();
        if (lease == null) {
            return null;
        }
        StandDriver.takeOver(body);
        AnubisServices.moves().stop(wielder);
        body.stopUsingItem();
        AnubisServices.loans().lendWhile(wielder, () -> !lease.isOver() && hasStrengthToFight(StandPower.get(body)));
        return new Fit(lease, driver);
    }

    /** What keeps it from having this body, or null. */
    @Nullable
    private static EndReason hindrance(ServerPlayer body) {
        if (AnubisConfig.settings().willOverPlayers() != WillOverPlayers.FULL) {
            return EndReason.NOT_ALLOWED;
        }
        if (ModStatusEffects.isStunned(body)) {
            return EndReason.STUNNED;
        }
        if (body.isInWaterOrBubble()) {
            return EndReason.IN_WATER;
        }
        return body.getHealth() <= Math.max(LEAST_HEALTH_POINTS, body.getMaxHealth() * LEAST_HEALTH_SHARE) ? EndReason.LOW_HEALTH : null;
    }

    /**
     * One tick with their body.
     *
     * @param prey null when there is nobody for the moment
     * @return why it is over now, or null; {@link #stop} still has to be called then
     */
    @Nullable
    EndReason tick(Wielder wielder, ServerPlayer body, @Nullable LivingEntity prey) {
        if (lease.body() != body) {
            // Time has been turned back, and somebody else stands in their place.
            return EndReason.NOT_ALLOWED;
        }
        if (lease.isOver()) {
            return switch (Objects.requireNonNull(lease.endReason())) {
                case TIME -> EndReason.TIME_UP;
                case STRUGGLE -> EndReason.STRUGGLED_FREE;
                case LET_GO, DISPLACED, GONE, NOT_ALLOWED -> EndReason.NOT_ALLOWED;
            };
        }
        EndReason hindrance = hindrance(body);
        if (hindrance != null) {
            return hindrance;
        }
        driver.tick(body);
        if (prey == null) {
            driver.letGo(body);
            return ++aloneTicks > LINGERS_ALONE_TICKS ? EndReason.TARGET_GONE : null;
        }
        aloneTicks = 0;
        lease.steer(new Wish(Aim.at(body, prey, Pull.CHEST), TURNS_DEGREES_PER_TICK, 1, 1, 0, 1,
                wielder.lent() ? STOPS_AT_BLOCKS_WHILE_LENT : STOPS_AT_BLOCKS, hasToJump(body, prey), false,
                body.distanceToSqr(prey) > RUNS_FROM_BLOCKS * RUNS_FROM_BLOCKS));
        if (throwItself(wielder, body, prey)) {
            // With the blade gone everything is over already, this fit too.
            return null;
        }
        strike(wielder, body, prey);
        sendStand(body, prey);
        return null;
    }

    private static boolean throwItself(Wielder wielder, ServerPlayer body, LivingEntity prey) {
        if (wielder.grip().part() != SwordPart.POINT || body.closerThan(prey, THROWS_FROM_BLOCKS) || !isLookedAt(body, prey)
                || !body.hasLineOfSight(prey)) {
            return false;
        }
        if (!Grips.throwPoint(body, wielder.hand(), FlyingBlade.wayTo(body, prey), prey)) {
            return false;
        }
        body.swing(wielder.hand(), true);
        return true;
    }

    /** Whether a step in front of them is too high to walk up and low enough to jump onto. */
    private static boolean hasToJump(ServerPlayer body, LivingEntity prey) {
        Vec3 way = prey.position().subtract(body.position()).multiply(1, 0, 1).normalize();
        if (!body.onGround() || way.equals(Vec3.ZERO)) {
            return false;
        }
        Level level = body.level();
        AABB here = body.getBoundingBox();
        AABB ahead = here.move(way.scale(LOOKS_AHEAD_BLOCKS));
        return !level.noCollision(body, ahead.move(0, body.maxUpStep(), 0)) && level.noCollision(body, here.move(0, JUMPS_BLOCKS, 0))
                && level.noCollision(body, ahead.move(0, JUMPS_BLOCKS, 0));
    }

    private void strike(Wielder wielder, ServerPlayer body, LivingEntity prey) {
        Moves moves = AnubisServices.moves();
        if (--strokeWaitsTicks > 0 || wielder.lent() || moves.running(wielder) != null) {
            return;
        }
        WieldProfile profile = AnubisServices.strikes().profile(wielder);
        if (!isBefore(body, prey, profile.reachBlocks())) {
            return;
        }
        boolean seen = body.hasLineOfSight(prey);
        // Through the wall, or through the shield they hide behind.
        boolean passes = (!seen || prey.isBlocking()) && moves.check(body, HolderAct.PHASING).done();
        if ((seen || passes) && moves.start(wielder, passes ? HolderAct.PHASING : HolderAct.SLASH, WANTED).done()) {
            strokeWaitsTicks = Math.round(20 / Math.max(SLOWEST_STROKES_PER_SECOND, profile.strokesPerSecond()));
        }
    }

    private static boolean isBefore(ServerPlayer body, LivingEntity prey, double reachBlocks) {
        return prey.getBoundingBox().distanceToSqr(body.getBoundingBox().getCenter()) <= reachBlocks * reachBlocks && isLookedAt(body, prey);
    }

    private static boolean isLookedAt(ServerPlayer body, LivingEntity prey) {
        Vec3 way = prey.getBoundingBox().getCenter().subtract(body.getEyePosition());
        return body.getLookAngle().dot(way.normalize()) >= STRIKES_WITHIN_COSINE;
    }

    private void sendStand(ServerPlayer body, LivingEntity prey) {
        StandPower power = StandPower.get(body);
        StandEntity stand = power == null ? null : power.getSummonedStandEntity();
        if (stand == null) {
            return;
        }
        StandDriver.aim(body, stand, prey);
        if (driver.busy() || --standWaitsTicks > 0 || !hasStrengthToFight(power) || StandDriver.isCalledBack(stand)
                || body.distanceToSqr(prey) > STAND_FIGHTS_WITHIN_BLOCKS * STAND_FIGHTS_WITHIN_BLOCKS || !body.hasLineOfSight(prey)) {
            return;
        }
        standWaitsTicks = STAND_RESTS_TICKS;
        // Not every Stand has every move, and some are not ready yet: the next one then.
        for (int tried = 0; tried < STAND_MOVES.size(); tried++) {
            String move = STAND_MOVES.get(nextStandMove);
            nextStandMove = (nextStandMove + 1) % STAND_MOVES.size();
            if (driver.press(power, move, prey)) {
                return;
            }
        }
    }

    private static boolean hasStrengthToFight(StandPower power) {
        return power.getStamina() >= power.getMaxStamina() * STAND_FIGHTS_WITH_STAMINA_SHARE;
    }

    /** Whether the holder has pressed their own attack button just now. */
    boolean theyStrikeAlong() {
        return lease.ownKeys().ticksSinceAttackPress() <= STRIKES_ALONG_WITHIN_TICKS;
    }

    float strokeScale() {
        return theyStrikeAlong() ? SCALE_OF_A_STROKE_TOGETHER : 1;
    }

    /** Gives them their body back; nothing when they have it already. */
    void stop(LivingEntity body) {
        lease.end();
        driver.stop(body);
    }
}
