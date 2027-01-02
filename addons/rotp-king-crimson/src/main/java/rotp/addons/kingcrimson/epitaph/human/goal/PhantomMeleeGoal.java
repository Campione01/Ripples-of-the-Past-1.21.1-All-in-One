package rotp.addons.kingcrimson.epitaph.human.goal;

import java.util.EnumSet;

import javax.annotation.Nullable;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.Vec3;
import rotp.addons.kingcrimson.epitaph.human.EpitaphPlayerPhantom;
import rotp.addons.kingcrimson.epitaph.human.HumanAwareness;
import rotp.addons.kingcrimson.epitaph.human.PhantomBrain;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxRoom;

/**
 * A human phantom fights as a player without a bow does: it goes up to its foe, running while that is far, and
 * strikes with what it holds when the foe is in reach and its arm is ready again. The blow is the player's own
 * attack, with the weapon, the critical hit, the sweep and the enchantments of the body.
 *
 * <p>A mind of the manga form (revision 3, H3 and H4) does it as a person: it swings at where it saw its foe a
 * reaction ago, so a foe who stepped out of reach since is swung at and not struck (noted as an attack that did not
 * land); it strikes when its arm is nearly ready, not on the exact tick; a quarter of its blows are jump crits; against
 * a foe with a bow it steps aside between blows.</p>
 */
public final class PhantomMeleeGoal extends Goal {
    /** It stops this close to its foe: nearer, the two only push each other. */
    private static final double STAND_OFF = 2.0D;
    private static final double RUN_BEYOND = 6.0D;
    private static final float CRIT_SHARE = 0.25F;
    private static final double STRAFE = 1.5D;

    private final PhantomBrain mind;
    @Nullable
    private final SandboxRoom room;
    @Nullable
    private final HumanAwareness awareness;
    /** Whether the foe was in reach, a tick at a time, for the last reaction's worth of ticks. */
    private final boolean[] reached = new boolean[8];
    private int repath;
    private float readyAt = 1.0F;
    private boolean crit;
    private int strafeWait;

    public PhantomMeleeGoal(PhantomBrain mind) {
        this(mind, null, null);
    }

    public PhantomMeleeGoal(PhantomBrain mind, @Nullable SandboxRoom room, @Nullable HumanAwareness awareness) {
        this.mind = mind;
        this.room = room;
        this.awareness = awareness;
        setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = mind.getTarget();
        return target != null && target.isAlive();
    }

    @Override
    public void start() {
        repath = 0;
        java.util.Arrays.fill(reached, false);
    }

    @Override
    public void stop() {
        mind.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        LivingEntity target = mind.getTarget();
        EpitaphPlayerPhantom body = mind.body();
        if (target == null || body == null) {
            return;
        }
        // a manga mind that lost sight of its foe goes to where it last saw him, and turns to that place (EP3-13)
        HumanAwareness.Seen last = awareness != null && !awareness.seesNow(target) ? awareness.lastSeen(target) : null;
        if (last != null) {
            mind.getLookControl().setLookAt(last.position().x, last.position().y + target.getEyeHeight(), last.position().z);
            if (--repath <= 0) {
                repath = 4 + mind.getRandom().nextInt(7);
                if (body.position().distanceToSqr(last.position()) > 1.0D) {
                    mind.getNavigation().moveTo(last.position().x, last.position().y, last.position().z, PhantomBrain.WALK);
                } else {
                    mind.getNavigation().stop();
                }
            }
            java.util.Arrays.fill(reached, false);
            return;
        }
        mind.getLookControl().setLookAt(target, 30.0F, 30.0F);
        double distance = body.distanceTo(target);
        if (--repath <= 0) {
            repath = 4 + mind.getRandom().nextInt(7);
            if (distance > STAND_OFF) {
                mind.getNavigation().moveTo(target, distance > RUN_BEYOND ? PhantomBrain.RUN : PhantomBrain.WALK);
            } else {
                mind.getNavigation().stop();
            }
        }
        boolean inReach = body.canInteractWithEntity(target, 0.0D) && mind.getSensing().hasLineOfSight(target);
        if (awareness == null) {
            if (inReach && body.getAttackStrengthScale(0.5F) >= 1.0F) {
                body.swing(InteractionHand.MAIN_HAND, true);
                body.attack(target);
            }
            return;
        }
        strafe(body, target, distance);
        int reaction = Math.min(reached.length - 1, awareness.reactionTicks());
        System.arraycopy(reached, 0, reached, 1, reached.length - 1);
        reached[0] = inReach;
        // what the person sees now he acts on a reaction later: he swings at the foe as it stood then
        boolean sawInReach = reached[reaction];
        float arm = body.getAttackStrengthScale(0.5F);
        if (!sawInReach || arm < readyAt) {
            return;
        }
        if (crit && body.onGround() && inReach) {
            mind.getJumpControl().jump();
            return;
        }
        if (crit && !body.onGround() && body.getDeltaMovement().y >= 0.0D) {
            // on the way up: the crit comes on the way down
            return;
        }
        if (body.isUsingItem()) {
            body.stopUsingItem();
        }
        body.swing(InteractionHand.MAIN_HAND, true);
        if (inReach) {
            body.attack(target);
        } else {
            // the foe left his reach since he saw it there: the blow finds nothing
            body.resetAttackStrengthTicker();
            room.attack(body, null, target, RecordedOp.AttackKind.MELEE);
        }
        readyAt = 0.9F + mind.getRandom().nextFloat() * 0.1F;
        // nobody leaps for a blow out of a saddle: he would wait for the way down for ever
        crit = mind.getRandom().nextFloat() < CRIT_SHARE && !body.isPassenger();
    }

    // Against a foe that shoots, a step aside between blows.
    private void strafe(EpitaphPlayerPhantom body, LivingEntity target, double distance) {
        if (--strafeWait > 0 || distance <= STAND_OFF + 1.0D || !shoots(target)) {
            return;
        }
        strafeWait = 20 + mind.getRandom().nextInt(11);
        Vec3 toward = target.position().subtract(body.position()).multiply(1.0D, 0.0D, 1.0D);
        if (toward.lengthSqr() < 1.0E-4D) {
            return;
        }
        Vec3 aside = new Vec3(-toward.z, 0.0D, toward.x).normalize().scale(mind.getRandom().nextBoolean() ? STRAFE : -STRAFE);
        Vec3 to = body.position().add(toward.normalize().scale(1.0D)).add(aside);
        mind.getNavigation().moveTo(to.x, to.y, to.z, PhantomBrain.RUN);
        repath = 10;
    }

    private static boolean shoots(LivingEntity target) {
        return target.getMainHandItem().getItem() instanceof ProjectileWeaponItem
                || target.getMainHandItem().getItem() instanceof TridentItem;
    }
}
