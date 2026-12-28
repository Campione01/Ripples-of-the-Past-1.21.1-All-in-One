package rotp.addons.twoh.overwrite.conversion.interop;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.core.impl.stands._entitybase.StandMeleeReach;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MorphStandGameTests {
    private static final double EPSILON = 1.0E-6;

    private MorphStandGameTests() {}

    @GameTest(template = "empty", batch = "twohMorphStand")
    public static void morphIdleStandClearsGhastAndKeepsBatDefault(GameTestHelper helper) {
        var user = ownerInOpenSpace(helper);
        var power = PowerClass.STAND.attachGet(user);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        power.setStand(type);
        helper.assertTrue(type.summon(user, power), "Could not summon the test Stand");
        var stand = power.getSummonedStandEntity();
        helper.assertTrue(stand != null && stand.isFollowingUser() && stand.offsetFromUser.isIdle(),
                "The summoned Stand did not start as an idle follower");

        float defaultWidth = user.getBbWidth();
        float defaultHeight = user.getBbHeight();
        Vec3 normal = stand.position().subtract(user.position());
        close(helper, stand.offsetFromUser.idleOffset, normal, "Unmorphed idle position");
        double attackReach = StandMeleeReach.maxReach(stand, user, false);
        double remoteReach = stand.getMaxRangeForMovement(user);

        helper.assertTrue(ConversionMorphs.apply(user, EntityType.BAT, false), "Could not apply the bat form");
        helper.assertTrue(user.getBbWidth() < defaultWidth, "The bat did not have a narrower collision box");
        stand.updatePosition(user);
        close(helper, normal, stand.position().subtract(user.position()), "Bat idle position");

        var punch = (EntityActionType) power.getAbility("punch");
        var action = punch.initActionOnAbilityUse(helper.getLevel(), user, stand, null);
        stand.getStandActionComponent().setAction(action, user, SyncType.NO_SYNC);
        helper.assertTrue(stand.getCurStandAction() == action && !action.isOver(), "The test punch was not active");
        // Even an active action that uses the idle relative offset keeps the core's ordinary action scaling.
        stand.offsetFromUser.setOffset(stand.offsetFromUser.idleOffset, StandOffsetFromUser.Rotations.HEAD);
        close(helper, scaled(normal, user.getBbWidth() / defaultWidth, user.getBbHeight() / defaultHeight),
                stand.offsetFromUser.getPosition(user).subtract(user.position()), "Bat action offset");
        stand.getStandActionComponent().setAction(null, user, SyncType.NO_SYNC);
        stand.stopRetraction();

        helper.assertTrue(ConversionMorphs.apply(user, EntityType.GHAST, false), "Could not apply the ghast form");
        helper.assertTrue(user.getBbWidth() == 4.0F && user.getBbHeight() == 4.0F,
                "The ghast did not have its 4 by 4 collision box");
        stand.updatePosition(user);
        double edge = (user.getBbWidth() - defaultWidth) / 2;
        Vec3 ghastIdle = new Vec3(normal.x + Math.copySign(edge, normal.x), normal.y * user.getBbHeight() / defaultHeight,
                normal.z + Math.copySign(edge, normal.z));
        close(helper, ghastIdle, stand.position().subtract(user.position()), "Ghast idle position");
        helper.assertTrue(!stand.getBoundingBox().intersects(user.getBoundingBox()),
                "The following Stand was inside the ghast's collision box");

        stand.setManuallyControlled(true);
        helper.assertTrue(stand.isManuallyControlled() && !stand.isFollowingUser(), "The morphed user lost manual control");
        helper.assertTrue(StandMeleeReach.maxReach(stand, user, false) == attackReach
                && stand.getMaxRangeForMovement(user) == remoteReach, "Morph changed melee or remote reach");
        Vec3 idlePosition = user.position().add(ghastIdle);
        Vec3 outward = ghastIdle.normalize();
        stand.setPos(idlePosition.add(outward.scale(3.0D)));
        stand.setManuallyControlled(false);
        stand.updatePosition(user);
        helper.assertTrue(stand.isBeingRetracted() && stand.getDeltaMovement().dot(outward) < 0,
                "Releasing manual control did not start a return toward the ghast idle position");
        stand.setPos(idlePosition.add(outward));
        helper.assertTrue(!stand.isCloseToUser(), "The return fixture was inside the core's normal arrival radius");
        stand.updatePosition(user);
        helper.assertTrue(!stand.isBeingRetracted() && stand.isFollowingUser(),
                "The Stand did not resume following when it reached the enlarged idle position");
        stand.updatePosition(user);
        close(helper, ghastIdle, stand.position().subtract(user.position()), "Ghast idle position after manual return");

        var cow = helper.spawn(EntityType.COW, 0, 0, 0);
        cow.setNoGravity(true);
        for (var large : new EntityType<?>[] {EntityType.GHAST, EntityType.ENDER_DRAGON}) {
            helper.assertTrue(ConversionMorphs.apply(user, large, false), "Could not apply the form of " + large);
            for (float yaw : new float[] {0, 30, 45}) {
                user.setYRot(yaw);
                stand.updatePosition(user);
                Vec3 beside = stand.position().subtract(user.position());
                helper.assertTrue(Math.max(Math.abs(beside.x), Math.abs(beside.z)) < user.getBbWidth() / 2 + 1.1
                        && !stand.getBoundingBox().intersects(user.getBoundingBox()),
                        "Beside " + large + " turned by " + yaw + " the Stand stood at " + beside);
                // two blocks clear of the edge, before him
                double way = user.getBbWidth() / 2 * Math.sqrt(2) + 2;
                cow.setPos(user.position().add(Vec3.directionFromRotation(0, yaw).scale(way)));
                var strike = punch.initActionOnAbilityUse(helper.getLevel(), user, stand, null);
                stand.getStandActionComponent().setAction(strike, user, SyncType.NO_SYNC);
                strike.setStandFrontOffsetFromTarget(stand, new ActionTarget(cow), 0, 20);
                double stood = stand.offsetFromUser.getPosition(user).subtract(user.position()).horizontalDistance();
                user.setXRot(60);
                double turnedDown = stand.offsetFromUser.getAbsoluteOffset(user, false).y;
                user.setOnGround(true);
                double fromGround = stand.offsetFromUser.getPosition(user).y - user.getY();
                user.setOnGround(false);
                double inFlight = stand.offsetFromUser.getPosition(user).y - user.getY();
                user.setXRot(0);
                helper.assertTrue(turnedDown < 0 && Math.abs(fromGround) < EPSILON
                        && Math.abs(inFlight - turnedDown * user.getBbHeight() / defaultHeight) < EPSILON,
                        "As " + large + " looking down it struck from " + fromGround + " above his feet on the ground and "
                                + inFlight + " in flight, its offset turned to " + turnedDown);
                stand.getStandActionComponent().setAction(null, user, SyncType.NO_SYNC);
                stand.stopRetraction();
                helper.assertTrue(Math.abs(stood - (way - 1 - cow.getBbWidth() / 2)) < 0.01,
                        "As " + large + " turned by " + yaw + " it struck from " + stood + " at what is " + way + " away");
            }
        }
        cow.discard();
        user.setYRot(0);

        helper.assertTrue(ConversionMorphs.clear(user), "Could not clear the form");
        stand.updatePosition(user);
        close(helper, normal, stand.position().subtract(user.position()), "Restored idle position");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohMorphStand")
    public static void morphShortRangeStandReturnsFromDragonMovementLimit(GameTestHelper helper) {
        var user = ownerInOpenSpace(helper);
        user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standMovesBeyondEffectiveRange = false;
        var power = PowerClass.STAND.attachGet(user);
        var type = ModStands.STAR_PLATINUM.get();
        power.setStand(type);
        helper.assertTrue(type.summon(user, power), "Could not summon the short-range Stand");
        var stand = power.getSummonedStandEntity();
        helper.assertTrue(stand != null, "The short-range Stand was missing");
        double range = stand.getMaxRangeForMovement(user);
        helper.assertTrue(ConversionMorphs.apply(user, EntityType.ENDER_DRAGON, false), "Could not apply the dragon form");
        Vec3 idlePosition = stand.offsetFromUser.getPosition(user);
        helper.assertTrue(idlePosition.distanceTo(user.position()) > range + 2.0D,
                "The native movement limit did not keep this Stand outside the enlarged arrival radius");

        stand.setManuallyControlled(true);
        stand.move(MoverType.SELF, idlePosition.subtract(stand.position()));
        helper.assertTrue(Math.abs(stand.position().distanceTo(user.position()) - range) < EPSILON
                && !stand.isCloseToUser(), "The Stand did not stop at its ordinary movement range");
        stand.setManuallyControlled(false);
        stand.updatePosition(user);
        helper.assertTrue(stand.isFollowingUser(), "The short-range Stand could not finish returning at its movement limit");
        helper.succeed();
    }

    private static TwohMockPlayer ownerInOpenSpace(GameTestHelper helper) {
        var user = new TwohMockPlayer(helper);
        var origin = helper.absolutePos(BlockPos.ZERO);
        // Keep the large idle offset within the owner's chunk so the core's ticking-chunk fallback cannot mask it.
        user.setPos((origin.getX() & ~15) + 8.5, origin.getY() + 6, (origin.getZ() & ~15) + 8.5);
        user.setYRot(0);
        user.setXRot(0);
        return user;
    }

    private static Vec3 scaled(Vec3 relative, float widthRatio, float heightRatio) {
        return relative.multiply(widthRatio, heightRatio, widthRatio);
    }

    private static void close(GameTestHelper helper, Vec3 expected, Vec3 actual, String subject) {
        helper.assertTrue(expected.distanceTo(actual) < EPSILON, subject + " expected " + expected + " but was " + actual);
    }
}
